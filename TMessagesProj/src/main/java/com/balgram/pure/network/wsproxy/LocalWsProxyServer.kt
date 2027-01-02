package com.balgram.pure.network.wsproxy

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.network.TgWsProxyLogger
import com.balgram.pure.network.TgWsProxyManager
import com.balgram.pure.network.TgWsProxyNetworkMonitor
import com.balgram.pure.network.TgWsProxyRoutes
import com.balgram.pure.network.WebSocketPacketFramer
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.ConnectionsManager
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Autonomous client-side SOCKS5-to-WebSocket proxy bridge bound to 127.0.0.1:<ephemeral_port>.
 *
 * Modes:
 * - AUTO: Official Telegram WebSocket gateways (wss://kws{dc}.web.telegram.org/apiws, DC 1–5).
 * - CUSTOM: User-provided wss://... WebSocket relay URL (Cloudflare Worker / VPS / custom bridge).
 *
 * Guarantees:
 * - Sends Sec-WebSocket-Protocol: binary and Origin: https://web.telegram.org on every upgrade.
 * - Zero CPU usage while idle (blocking accept loop, no polling timers).
 * - Complete teardown when disabled so stock SOCKS5/MTProto proxies and TgWsProxyEngine stay unaffected.
 * - Auto-reconnects on network switches while enabled.
 */
object LocalWsProxyServer {

    enum class State {
        STOPPED,
        STARTING,
        RUNNING,
        ERROR
    }

    data class Snapshot(
        val state: State,
        val boundPort: Int,
        val activeSessions: Int,
        val mode: String,
        val lastLatencyMs: Long,
        val lastHost: String,
        val lastError: String
    )

    fun interface StatusListener {
        fun onWsProxyStatusChanged()
    }

    private const val TAG = "WsProxy"
    private const val BIND_HOST = "127.0.0.1"
    private const val ORIGIN_HEADER = "https://web.telegram.org"
    private const val SUBPROTOCOL_HEADER = "binary"
    private const val MAX_SESSIONS = 48
    private const val HANDSHAKE_TIMEOUT_MS = 7_500L

    // Explicit Telegram DC 1–5 IPv4 table (primary + secondary ranges)
    private val DC_IPV4_MAP = mapOf(
        "149.154.175.50" to 1,
        "149.154.175.51" to 1,
        "149.154.175.52" to 1,
        "149.154.175.53" to 1,
        "149.154.175.54" to 1,
        "149.154.175.55" to 1,
        "149.154.175.40" to 1,
        "149.154.167.50" to 2,
        "149.154.167.51" to 2,
        "149.154.167.40" to 2,
        "149.154.167.41" to 2,
        "149.154.175.100" to 3,
        "149.154.175.117" to 3,
        "149.154.167.91" to 4,
        "149.154.167.92" to 4,
        "149.154.167.151" to 4,
        "149.154.165.120" to 4,
        "91.108.4.1" to 4,
        "91.108.4.2" to 4,
        "91.108.4.3" to 4,
        "91.108.4.200" to 4,
        "91.108.56.100" to 5,
        "91.108.56.130" to 5,
        "91.108.56.131" to 5,
        "91.108.56.149" to 5,
        "91.108.56.151" to 5,
        "91.108.56.165" to 5,
        "91.108.56.180" to 5,
        "91.108.56.190" to 5,
        "149.154.171.5" to 5
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lifecycleExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-wsproxy-mgr").apply { isDaemon = true }
    }
    private val ioExecutor = Executors.newCachedThreadPool { r ->
        Thread(r, "balgram-wsproxy-io").apply { isDaemon = true }
    }
    private val probeExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-wsproxy-probe").apply { isDaemon = true }
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val lifecycleLock = Any()
    private val slots = Semaphore(MAX_SESSIONS)
    private val sessions = ConcurrentHashMap.newKeySet<BridgeSession>()
    private val listeners = CopyOnWriteArraySet<StatusListener>()
    private val reconcileSeq = AtomicInteger(0)

    @Volatile
    private var state: State = State.STOPPED

    @Volatile
    private var boundPort: Int = 0

    @Volatile
    private var lastLatencyMs: Long = -1L

    @Volatile
    private var lastHost: String = ""

    @Volatile
    private var lastError: String = ""

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var networkListenerRegistered: Boolean = false

    @Volatile
    private var routingActive: Boolean = false

    private val networkListener = TgWsProxyNetworkMonitor.Listener { snapshot ->
        if (BalgramConfig.isWsProxyEnabled()) {
            TgWsProxyLogger.i(TAG, "Network changed (online=${snapshot.isOnline}) -> refreshing WebSocket bridge sockets")
            if (snapshot.isOnline) {
                scheduleRestart(forceRebind = false)
            } else {
                lifecycleExecutor.execute {
                    closeSessionsAndHttpPool()
                }
            }
        }
    }

    @JvmStatic
    fun addListener(listener: StatusListener) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: StatusListener) {
        listeners.remove(listener)
    }

    @JvmStatic
    fun getSnapshot(): Snapshot = Snapshot(
        state = state,
        boundPort = if (isRunning()) boundPort else 0,
        activeSessions = sessions.size,
        mode = BalgramConfig.getWsProxyMode(),
        lastLatencyMs = lastLatencyMs,
        lastHost = lastHost,
        lastError = lastError
    )

    @JvmStatic
    fun isRunning(): Boolean {
        val ss = serverSocket
        return state == State.RUNNING && ss != null && !ss.isClosed && boundPort > 0
    }

    @JvmStatic
    fun isActivelyRouting(): Boolean =
        BalgramConfig.isWsProxyEnabled() && routingActive && isRunning()

    @JvmStatic
    fun applyProxyIfActive(currentAccount: Int): Boolean {
        if (!isActivelyRouting()) return false
        val port = boundPort
        if (port <= 0) return false
        ConnectionsManager.native_setProxySettings(currentAccount, BIND_HOST, port, "", "", "")
        return true
    }

    @JvmStatic
    fun onAppStart() {
        val ctx = ApplicationLoader.applicationContext ?: return
        if (!BalgramConfig.isInitialized()) BalgramConfig.init(ctx)
        if (BalgramConfig.isWsProxyEnabled()) {
            TgWsProxyNetworkMonitor.init(ctx)
            scheduleRestart(forceRebind = false)
        }
    }

    @JvmStatic
    fun setEnabled(enabled: Boolean) {
        val ctx = ApplicationLoader.applicationContext
        if (ctx != null && !BalgramConfig.isInitialized()) {
            BalgramConfig.init(ctx)
        }
        if (enabled && BalgramConfig.getWsProxyMode() == BalgramConfig.WSPROXY_MODE_CUSTOM) {
            val err = validateCustomUrl(BalgramConfig.getWsProxyCustomUrl())
            if (err != null) {
                lastError = err
                if (isRunning() || routingActive) {
                    scheduleStop(restoreStockProxy = true)
                }
                state = State.ERROR
                notifyListeners()
                return
            }
        }
        BalgramConfig.setWsProxyEnabled(enabled)
        if (enabled) {
            // Mutually exclusive with legacy TgWsProxyEngine so only one local proxy routes traffic
            if (BalgramConfig.isTgWsEnabled()) {
                BalgramConfig.setTgWsEnabled(false)
                TgWsProxyManager.onSettingsChanged(restartEngine = false)
            }
            ctx?.let { TgWsProxyNetworkMonitor.init(it) }
            scheduleRestart(forceRebind = true)
        } else {
            scheduleStop(restoreStockProxy = true)
        }
    }

    @JvmStatic
    fun onConfigChanged(restartIfRunning: Boolean = true) {
        if (!BalgramConfig.isWsProxyEnabled()) {
            scheduleStop(restoreStockProxy = false)
            return
        }
        if (restartIfRunning) {
            scheduleRestart(forceRebind = false)
        } else {
            notifyListeners()
        }
    }

    @JvmStatic
    fun stopQuietlyForOtherProxy() {
        if (BalgramConfig.isWsProxyEnabled() || isRunning()) {
            BalgramConfig.setWsProxyEnabled(false)
            scheduleStop(restoreStockProxy = false)
        }
    }

    @JvmStatic
    fun validateCustomUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return BalgramLocale.tr("Укажите wss:// адрес ретранслятора", "Enter a wss:// relay URL")
        }
        if (!trimmed.startsWith("wss://", ignoreCase = true)) {
            return BalgramLocale.tr(
                "Адрес должен начинаться с wss://",
                "URL must start with wss://"
            )
        }
        val parsed = try {
            Uri.parse(trimmed.replace("{dc}", "2"))
        } catch (_: Throwable) {
            null
        }
        if (parsed == null || parsed.host.isNullOrBlank()) {
            return BalgramLocale.tr("Некорректный URL ретранслятора", "Invalid relay URL")
        }
        return null
    }

    @JvmStatic
    fun resolveDcFromIp(address: String?): Int {
        if (address.isNullOrBlank()) return 0
        val clean = address.trim().lowercase(Locale.US)
        DC_IPV4_MAP[clean]?.let { return it }
        return TgWsProxyRoutes.resolveDcFromAddress(clean)
    }

    @JvmStatic
    fun getStatusSummary(): String {
        if (!BalgramConfig.isWsProxyEnabled()) {
            return BalgramLocale.tr("Отключён", "Disabled")
        }
        return when (state) {
            State.RUNNING -> {
                val msPart = if (lastLatencyMs > 0L) " · $lastLatencyMs ${BalgramLocale.tr("мс", "ms")}" else ""
                val modePart = if (BalgramConfig.getWsProxyMode() == BalgramConfig.WSPROXY_MODE_CUSTOM) {
                    BalgramLocale.tr("Свой", "Custom")
                } else {
                    BalgramLocale.tr("Авто", "Auto")
                }
                "$modePart · $BIND_HOST:$boundPort$msPart"
            }
            State.STARTING -> BalgramLocale.tr("Запуск…", "Starting…")
            State.ERROR -> lastError.ifEmpty { BalgramLocale.tr("Ошибка подключения", "Connection error") }
            State.STOPPED -> BalgramLocale.tr("Остановлен", "Stopped")
        }
    }

    @JvmStatic
    fun testConnection(callback: (ok: Boolean, latencyMs: Long, detail: String) -> Unit) {
        val mode = BalgramConfig.getWsProxyMode()
        val customUrl = BalgramConfig.getWsProxyCustomUrl()
        if (mode == BalgramConfig.WSPROXY_MODE_CUSTOM) {
            val err = validateCustomUrl(customUrl)
            if (err != null) {
                AndroidUtilities.runOnUIThread { callback(false, -1L, err) }
                return
            }
        }
        val candidates = buildCandidateUrls(dc = 2, media = false, test = false, mode = mode, customUrl = customUrl)
        if (candidates.isEmpty()) {
            AndroidUtilities.runOnUIThread {
                callback(false, -1L, BalgramLocale.tr("Нет доступных шлюзов", "No gateways configured"))
            }
            return
        }
        probeExecutor.execute {
            var lastDetail = ""
            for (url in candidates) {
                val host = safeHost(url)
                val startMs = SystemClock.elapsedRealtime()
                val latch = CountDownLatch(1)
                var ok = false
                var failDetail = ""
                var wsRef: WebSocket? = null
                try {
                    val req = buildWsRequest(url)
                    wsRef = client.newWebSocket(req, object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            ok = true
                            latch.countDown()
                            webSocket.close(1000, "probe")
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                            failDetail = TgWsProxyRoutes.classifyFailure(t, response?.code)
                            latch.countDown()
                        }
                    })
                    val finished = latch.await(HANDSHAKE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    val elapsed = SystemClock.elapsedRealtime() - startMs
                    if (ok) {
                        lastLatencyMs = elapsed
                        lastHost = host
                        lastError = ""
                        val detail = "$host · $elapsed ${BalgramLocale.tr("мс", "ms")}"
                        AndroidUtilities.runOnUIThread {
                            notifyListeners()
                            callback(true, elapsed, detail)
                        }
                        return@execute
                    }
                    lastDetail = if (!finished) {
                        BalgramLocale.tr("Тайм-аут ($host)", "Timeout ($host)")
                    } else {
                        failDetail.ifEmpty { BalgramLocale.tr("Ошибка ($host)", "Error ($host)") }
                    }
                } catch (t: Throwable) {
                    lastDetail = TgWsProxyRoutes.classifyFailure(t, null)
                } finally {
                    wsRef?.cancel()
                }
            }
            lastError = lastDetail
            AndroidUtilities.runOnUIThread {
                notifyListeners()
                callback(false, -1L, lastDetail)
            }
        }
    }

    private fun scheduleRestart(forceRebind: Boolean) {
        val seq = reconcileSeq.incrementAndGet()
        state = State.STARTING
        notifyListeners()
        lifecycleExecutor.execute {
            if (seq != reconcileSeq.get()) return@execute
            if (!BalgramConfig.isWsProxyEnabled()) {
                stopLocked()
                notifyListeners()
                return@execute
            }
            registerNetworkListenerIfNeeded()
            val started = synchronized(lifecycleLock) {
                if (forceRebind || !isRunning()) {
                    closeSessionsAndHttpPool()
                    startLocked()
                } else {
                    closeSessionsAndHttpPool()
                    true
                }
            }
            if (started && isRunning()) {
                routingActive = true
                applyToAllAccounts(BIND_HOST, boundPort, nudge = true)
                ApplicationLoader.applicationContext?.let { ctx ->
                    com.balgram.pure.network.BalgramProxyService.startOrUpdate(
                        ctx,
                        BalgramLocale.tr("Автономный WS-прокси активен", "Autonomous WS proxy active")
                    )
                }
            } else {
                routingActive = false
                if (!BalgramConfig.isTgWsEnabled()) {
                    ApplicationLoader.applicationContext?.let { ctx ->
                        com.balgram.pure.network.BalgramProxyService.stop(ctx)
                    }
                }
            }
            notifyListeners()
        }
    }

    private fun scheduleStop(restoreStockProxy: Boolean) {
        val seq = reconcileSeq.incrementAndGet()
        lifecycleExecutor.execute {
            if (seq != reconcileSeq.get()) return@execute
            val wasRouting = routingActive || isRunning()
            routingActive = false
            unregisterNetworkListenerIfNeeded()
            synchronized(lifecycleLock) {
                stopLocked()
            }
            if (!BalgramConfig.isTgWsEnabled()) {
                ApplicationLoader.applicationContext?.let { ctx ->
                    com.balgram.pure.network.BalgramProxyService.stop(ctx)
                }
            }
            if (wasRouting && restoreStockProxy) {
                TgWsProxyManager.restoreStockProxyIfIdle()
            }
            notifyListeners()
        }
    }

    private fun registerNetworkListenerIfNeeded() {
        if (networkListenerRegistered) return
        networkListenerRegistered = true
        TgWsProxyNetworkMonitor.addListener(networkListener)
    }

    private fun unregisterNetworkListenerIfNeeded() {
        if (!networkListenerRegistered) return
        networkListenerRegistered = false
        TgWsProxyNetworkMonitor.removeListener(networkListener)
    }

    private fun startLocked(): Boolean {
        stopLocked()
        state = State.STARTING
        lastError = ""
        return try {
            val addr = InetAddress.getByName(BIND_HOST)
            val ss = ServerSocket()
            ss.reuseAddress = true
            ss.bind(InetSocketAddress(addr, 0), MAX_SESSIONS)
            serverSocket = ss
            boundPort = ss.localPort
            state = State.RUNNING
            val t = Thread({ acceptLoop(ss) }, "balgram-wsproxy-accept").apply { isDaemon = true }
            acceptThread = t
            t.start()
            TgWsProxyLogger.i(TAG, "Autonomous WS proxy listening on $BIND_HOST:$boundPort")
            true
        } catch (t: Throwable) {
            state = State.ERROR
            boundPort = 0
            lastError = t.message ?: t.javaClass.simpleName
            TgWsProxyLogger.e(TAG, "Failed to start local WS proxy", t)
            false
        }
    }

    private fun closeSessionsAndHttpPool() {
        for (s in sessions) {
            s.close()
        }
        try {
            client.connectionPool.evictAll()
        } catch (_: Throwable) {
        }
    }

    private fun stopLocked() {
        val ss = serverSocket
        serverSocket = null
        if (ss != null) {
            try {
                ss.close()
            } catch (_: IOException) {
            }
        }
        acceptThread?.interrupt()
        acceptThread = null
        closeSessionsAndHttpPool()
        boundPort = 0
        if (state != State.STOPPED) {
            state = State.STOPPED
            TgWsProxyLogger.i(TAG, "Autonomous WS proxy stopped")
        }
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (!ss.isClosed) {
            try {
                val clientSocket = ss.accept()
                if (!slots.tryAcquire()) {
                    closeQuietly(clientSocket)
                    continue
                }
                clientSocket.tcpNoDelay = true
                clientSocket.soTimeout = 10_000
                val session = BridgeSession(clientSocket)
                sessions.add(session)
                ioExecutor.execute { session.run() }
            } catch (e: IOException) {
                if (!ss.isClosed) {
                    TgWsProxyLogger.w(TAG, "Accept error: ${e.message}")
                }
                break
            }
        }
    }

    private fun buildCandidateUrls(
        dc: Int,
        media: Boolean,
        test: Boolean,
        mode: String = BalgramConfig.getWsProxyMode(),
        customUrl: String = BalgramConfig.getWsProxyCustomUrl()
    ): List<String> {
        val safeDc = if (dc in 1..5) dc else 2
        if (mode == BalgramConfig.WSPROXY_MODE_CUSTOM) {
            val built = buildCustomRelayUrl(customUrl, safeDc, media, test)
            return if (built != null) listOf(built) else emptyList()
        }
        val apiPath = if (test) "/apiws_test" else "/apiws"
        return if (media) {
            listOf(
                "wss://kws$safeDc-1.web.telegram.org$apiPath",
                "wss://kws$safeDc.web.telegram.org$apiPath"
            )
        } else {
            listOf(
                "wss://kws$safeDc.web.telegram.org$apiPath",
                "wss://kws$safeDc-1.web.telegram.org$apiPath"
            )
        }
    }

    private fun buildCustomRelayUrl(rawUrl: String, dc: Int, media: Boolean, test: Boolean): String? {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("wss://", ignoreCase = true)) return null
        val hasPlaceholder = trimmed.contains("{dc}")
        val replaced = trimmed.replace("{dc}", dc.toString())
        val parsed = try {
            Uri.parse(replaced)
        } catch (_: Throwable) {
            return null
        }
        if (parsed.host.isNullOrBlank()) return null
        if (hasPlaceholder) return replaced
        val b = parsed.buildUpon()
        if (parsed.getQueryParameter("dc") == null) b.appendQueryParameter("dc", dc.toString())
        if (media && parsed.getQueryParameter("media") == null) b.appendQueryParameter("media", "1")
        if (test && parsed.getQueryParameter("test") == null) b.appendQueryParameter("test", "1")
        return b.build().toString()
    }

    private fun buildWsRequest(wssUrl: String): Request {
        val httpUrl = when {
            wssUrl.startsWith("wss://", ignoreCase = true) -> "https://" + wssUrl.substring(6)
            wssUrl.startsWith("https://", ignoreCase = true) -> wssUrl
            else -> throw IllegalArgumentException("Only wss:// / https:// WebSocket URLs are permitted")
        }
        return Request.Builder()
            .url(httpUrl)
            .header("Sec-WebSocket-Protocol", SUBPROTOCOL_HEADER)
            .header("Origin", ORIGIN_HEADER)
            .build()
    }

    private fun dialWebSocket(
        urls: List<String>,
        cancelled: () -> Boolean,
        session: BridgeSession
    ): WebSocket? {
        for (url in urls) {
            if (cancelled()) return null
            val host = safeHost(url)
            val startMs = SystemClock.elapsedRealtime()
            val latch = CountDownLatch(1)
            val opened = AtomicBoolean(false)
            val failed = AtomicBoolean(false)
            var failureMsg = ""

            val listener = object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (cancelled() || session.closed.get()) {
                        webSocket.cancel()
                        latch.countDown()
                        return
                    }
                    opened.set(true)
                    lastLatencyMs = SystemClock.elapsedRealtime() - startMs
                    lastHost = host
                    lastError = ""
                    latch.countDown()
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    if (session.closed.get() || bytes.size > WebSocketPacketFramer.MAX_PACKET + 4) {
                        session.close()
                        return
                    }
                    try {
                        val out = session.output ?: run {
                            session.close()
                            return
                        }
                        bytes.write(out)
                        out.flush()
                    } catch (_: Throwable) {
                        session.close()
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    session.close()
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    session.close()
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    session.close()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    failed.set(true)
                    failureMsg = TgWsProxyRoutes.classifyFailure(t, response?.code)
                    latch.countDown()
                    if (opened.get()) {
                        session.close()
                    }
                }
            }

            val ws = try {
                client.newWebSocket(buildWsRequest(url), listener)
            } catch (t: Throwable) {
                lastError = TgWsProxyRoutes.classifyFailure(t, null)
                continue
            }
            if (!session.setActiveSocket(ws)) {
                ws.cancel()
                return null
            }

            val done = try {
                latch.await(HANDSHAKE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                session.clearActiveSocket(ws)
                ws.cancel()
                return null
            }

            if (done && opened.get() && !failed.get() && !cancelled()) {
                return ws
            }
            session.clearActiveSocket(ws)
            ws.cancel()
            lastError = if (!done) {
                BalgramLocale.tr("Тайм-аут WS ($host)", "WS timeout ($host)")
            } else {
                failureMsg.ifEmpty { BalgramLocale.tr("Ошибка WS ($host)", "WS error ($host)") }
            }
        }
        return null
    }

    private fun applyToAllAccounts(ip: String, port: Int, nudge: Boolean) {
        try {
            org.telegram.utils.proxy.WebProxyTransport.stop()
        } catch (_: Throwable) {
        }
        for (a in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
            try {
                ConnectionsManager.native_setProxySettings(a, ip, port, "", "", "")
                if (nudge && UserConfig.getInstance(a).isClientActivated) {
                    ConnectionsManager.native_resumeNetwork(a, false)
                    ConnectionsManager.getInstance(a).checkConnection()
                }
            } catch (_: Throwable) {
            }
        }
        AndroidUtilities.runOnUIThread {
            try {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged)
            } catch (_: Throwable) {
            }
        }
    }

    private fun safeHost(url: String): String {
        return try {
            Uri.parse(url).host ?: "unknown"
        } catch (_: Throwable) {
            "unknown"
        }
    }

    private fun notifyListeners() {
        mainHandler.post {
            listeners.forEach { it.onWsProxyStatusChanged() }
        }
    }

    private fun closeQuietly(socket: Socket?) {
        try {
            socket?.close()
        } catch (_: IOException) {
        }
    }

    private class BridgeSession(private val clientSocket: Socket) {
        val closed = AtomicBoolean(false)

        @Volatile
        var output: OutputStream? = null

        @Volatile
        private var ws: WebSocket? = null

        fun setActiveSocket(socket: WebSocket): Boolean {
            if (closed.get()) return false
            ws = socket
            if (closed.get()) {
                ws = null
                return false
            }
            return true
        }

        fun clearActiveSocket(socket: WebSocket) {
            if (ws === socket) {
                ws = null
            }
        }

        fun run() {
            try {
                val input = clientSocket.getInputStream()
                val out = clientSocket.getOutputStream()
                output = out

                val targetHost = negotiateSocks5(input, out) ?: return
                clientSocket.soTimeout = 0

                val initHeader = WebSocketPacketFramer.readInitHeader(input)
                val info = WebSocketPacketFramer.inspectInitHeader(initHeader, false)
                val dc = if (info.dc != 0) info.dc else TgWsProxyRoutes.resolveDcFromAddress(targetHost)
                val isTestDc = info.test || TgWsProxyRoutes.isTestDcAddress(targetHost)
                if (!info.abridged || dc !in 1..5) {
                    TgWsProxyLogger.w(TAG, "Dropped non-abridged or unknown DC connection ($targetHost)")
                    return
                }

                val urls = buildCandidateUrls(dc = dc, media = info.media, test = isTestDc)
                val connected = dialWebSocket(urls, { closed.get() }, this) ?: return
                if (!setActiveSocket(connected)) {
                    connected.cancel()
                    return
                }

                val framer = WebSocketPacketFramer(input)
                if (!sendFrame(connected, framer.initFromHeader(initHeader))) return
                while (!closed.get()) {
                    val pkt = framer.packet()
                    if (!sendFrame(connected, pkt)) return
                }
            } catch (_: EOFException) {
                // Normal peer close
            } catch (_: Throwable) {
                // Closed / reset
            } finally {
                close()
                slots.release()
            }
        }

        private fun sendFrame(socket: WebSocket, bytes: ByteArray): Boolean {
            return socket.send(bytes.toByteString(0, bytes.size))
        }

        fun close() {
            if (!closed.compareAndSet(false, true)) return
            val w = ws
            ws = null
            if (w != null) {
                try {
                    w.close(1000, null)
                } catch (_: Throwable) {
                    w.cancel()
                }
            }
            closeQuietly(clientSocket)
            sessions.remove(this)
        }
    }

    private fun negotiateSocks5(input: InputStream, output: OutputStream): String? {
        val ver = input.read()
        val nMethods = input.read()
        if (ver != 0x05 || nMethods <= 0) return null
        val methods = ByteArray(nMethods)
        readFully(input, methods, 0, nMethods)
        // Accept NO AUTHENTICATION REQUIRED (0x00)
        output.write(byteArrayOf(0x05, 0x00))
        output.flush()

        val reqHead = ByteArray(4)
        readFully(input, reqHead, 0, 4)
        if (reqHead[0].toInt() != 0x05 || reqHead[1].toInt() != 0x01) {
            // Only CONNECT supported
            output.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            output.flush()
            return null
        }

        val host = when (reqHead[3].toInt() and 0xFF) {
            0x01 -> {
                val ip = ByteArray(4)
                readFully(input, ip, 0, 4)
                InetAddress.getByAddress(ip).hostAddress
            }
            0x03 -> {
                val len = input.read()
                if (len <= 0) return null
                val dom = ByteArray(len)
                readFully(input, dom, 0, len)
                String(dom, Charsets.UTF_8)
            }
            0x04 -> {
                val ip6 = ByteArray(16)
                readFully(input, ip6, 0, 16)
                InetAddress.getByAddress(ip6).hostAddress
            }
            else -> return null
        }
        // Consume 2-byte big-endian port
        val portBytes = ByteArray(2)
        readFully(input, portBytes, 0, 2)

        // Reply success
        output.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
        output.flush()
        return host
    }

    private fun readFully(input: InputStream, buf: ByteArray, off: Int, len: Int) {
        var read = 0
        while (read < len) {
            val n = input.read(buf, off + read, len - read)
            if (n < 0) throw EOFException()
            read += n
        }
    }
}
