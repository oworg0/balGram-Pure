package com.balgram.pure.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PorterDuff
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemeManager
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.MediaController
import org.telegram.messenger.MessageObject
import org.telegram.messenger.NotificationCenter
import org.telegram.ui.ActionBar.BottomSheet
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import kotlin.math.abs

/**
 * Fetches, parses (LRC synced + plain), caches (memory LRU + local disk), and presents lyrics
 * for AudioPlayerAlert using the free keyless LRCLIB API (https://lrclib.net).
 */
object LyricsRepository {

    data class LyricLine(val timeMs: Long, val text: String)

    data class LyricsResult(
        val trackName: String,
        val artistName: String,
        val plainLyrics: String?,
        val syncedLyrics: String?,
        val parsedLines: List<LyricLine>,
        val notFound: Boolean = false,
        val errorMessage: String? = null
    ) {
        val hasSynced: Boolean get() = parsedLines.isNotEmpty()
        val hasPlain: Boolean get() = !plainLyrics.isNullOrBlank()
        val hasLyrics: Boolean get() = hasSynced || hasPlain
    }

    private const val API_GET = "https://lrclib.net/api/get"
    private const val API_SEARCH = "https://lrclib.net/api/search"
    private const val CACHE_DIR_NAME = "lyrics_cache"
    private const val MAX_DISK_FILES = 120
    private const val HIT_TTL_MS = 14L * 24 * 60 * 60 * 1000
    private const val MISS_TTL_MS = 6L * 60 * 60 * 1000

    private val LRC_TAG_PATTERN = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val LRC_OFFSET_PATTERN = Pattern.compile("\\[offset:([+-]?\\d+)]", Pattern.CASE_INSENSITIVE)
    private val NOISE_PATTERN = Pattern.compile(
        "\\s*[\\(\\[]\\s*(?:official\\s*(?:music\\s*)?(?:video|audio|lyric(?:s)?)|hd|hq|4k|lyrics?|audio|video|remaster(?:ed)?(?:\\s*\\d{4})?|feat\\.?[^\\)\\]]*|ft\\.?[^\\)\\]]*)\\s*[\\)\\]]",
        Pattern.CASE_INSENSITIVE
    )

    private val memoryCache = LruCache<String, LyricsResult>(48)
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-lyrics-fetch").apply { isDaemon = true }
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    @JvmStatic
    fun fetchLyrics(
        context: Context,
        artist: String?,
        title: String?,
        durationSec: Int,
        forceRefresh: Boolean = false,
        callback: (LyricsResult) -> Unit
    ) {
        val cleanTitle = title.orEmpty().trim()
        val cleanArtist = artist.orEmpty().trim()
        if (cleanTitle.isEmpty()) {
            AndroidUtilities.runOnUIThread {
                callback(
                    LyricsResult(
                        trackName = "",
                        artistName = cleanArtist,
                        plainLyrics = null,
                        syncedLyrics = null,
                        parsedLines = emptyList(),
                        notFound = true
                    )
                )
            }
            return
        }

        val cacheKey = buildCacheKey(cleanArtist, cleanTitle, durationSec)
        if (!forceRefresh) {
            memoryCache.get(cacheKey)?.let { cached ->
                AndroidUtilities.runOnUIThread { callback(cached) }
                return
            }
        }

        val appCtx = context.applicationContext
        executor.execute {
            if (!forceRefresh) {
                readDiskCache(appCtx, cacheKey)?.let { disk ->
                    memoryCache.put(cacheKey, disk)
                    AndroidUtilities.runOnUIThread { callback(disk) }
                    return@execute
                }
            }

            val fetched = tryFetchFromNetwork(cleanArtist, cleanTitle, durationSec)
            if (fetched.errorMessage == null) {
                memoryCache.put(cacheKey, fetched)
                writeDiskCache(appCtx, cacheKey, fetched)
            }
            AndroidUtilities.runOnUIThread { callback(fetched) }
        }
    }

    @JvmStatic
    fun parseLrc(raw: String?): List<LyricLine> {
        if (raw.isNullOrBlank()) return emptyList()
        var offsetMs = 0L
        val offMatcher = LRC_OFFSET_PATTERN.matcher(raw)
        if (offMatcher.find()) {
            offsetMs = offMatcher.group(1)?.toLongOrNull() ?: 0L
        }

        val lines = ArrayList<LyricLine>()
        for (rawLine in raw.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val matcher = LRC_TAG_PATTERN.matcher(line)
            val timestamps = ArrayList<Long>(2)
            var lastEnd = 0
            while (matcher.find()) {
                val min = matcher.group(1)?.toLongOrNull() ?: continue
                val sec = matcher.group(2)?.toLongOrNull() ?: continue
                val fracRaw = matcher.group(3).orEmpty()
                val msPart = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.substring(0, 3).toLongOrNull() ?: 0L
                }
                val ts = (min * 60_000L + sec * 1_000L + msPart - offsetMs).coerceAtLeast(0L)
                timestamps.add(ts)
                lastEnd = matcher.end()
            }
            if (timestamps.isEmpty()) continue
            val text = line.substring(lastEnd).trim()
            for (ts in timestamps) {
                lines.add(LyricLine(ts, text))
            }
        }
        if (lines.isEmpty()) return emptyList()
        lines.sortBy { it.timeMs }
        // Remove consecutive duplicate empty markers while preserving instrumental pauses
        val cleaned = ArrayList<LyricLine>(lines.size)
        for (item in lines) {
            if (item.text.isEmpty() && (cleaned.isEmpty() || cleaned.last().text.isEmpty())) continue
            cleaned.add(item)
        }
        return cleaned
    }

    private fun tryFetchFromNetwork(artist: String, title: String, durationSec: Int): LyricsResult {
        var lastError: String? = null
        val sanitizedTitle = stripNoise(title)
        val sanitizedArtist = stripNoise(artist)

        // 1. Exact lookup via /api/get
        try {
            val urlBuilder = API_GET.toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("track_name", sanitizedTitle.ifEmpty { title })
            if (sanitizedArtist.isNotEmpty() || artist.isNotEmpty()) {
                urlBuilder?.addQueryParameter("artist_name", sanitizedArtist.ifEmpty { artist })
            }
            if (durationSec > 0) {
                urlBuilder?.addQueryParameter("duration", durationSec.toString())
            }
            val url = urlBuilder?.build()
            if (url != null) {
                val req = buildRequest(url.toString())
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        if (body.isNotBlank()) {
                            val parsed = parseItemJson(JSONObject(body), title, artist)
                            if (parsed.hasLyrics) return parsed
                        }
                    } else if (resp.code != 404 && resp.code != 400) {
                        lastError = "HTTP ${resp.code}"
                    }
                }
            }
        } catch (t: Throwable) {
            lastError = t.message ?: t.javaClass.simpleName
        }

        // 2. Fallback via /api/search?q=artist title
        val queries = LinkedHashSet<String>()
        if (sanitizedArtist.isNotEmpty() && sanitizedTitle.isNotEmpty()) {
            queries.add("$sanitizedArtist $sanitizedTitle")
        }
        if (artist.isNotEmpty() && title.isNotEmpty()) {
            queries.add("$artist $title")
        }
        if (sanitizedTitle.isNotEmpty()) {
            queries.add(sanitizedTitle)
        } else if (title.isNotEmpty()) {
            queries.add(title)
        }

        for (q in queries) {
            try {
                val url = API_SEARCH.toHttpUrlOrNull()?.newBuilder()
                    ?.addQueryParameter("q", q)
                    ?.build() ?: continue
                val req = buildRequest(url.toString())
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        if (body.isNotBlank()) {
                            val arr = JSONArray(body)
                            val best = pickBestSearchMatch(arr, durationSec, title, artist)
                            if (best != null && best.hasLyrics) return best
                        }
                        lastError = null
                    } else if (resp.code != 404) {
                        lastError = "HTTP ${resp.code}"
                    }
                }
            } catch (t: Throwable) {
                lastError = t.message ?: t.javaClass.simpleName
            }
        }

        return if (lastError != null) {
            LyricsResult(
                trackName = title,
                artistName = artist,
                plainLyrics = null,
                syncedLyrics = null,
                parsedLines = emptyList(),
                notFound = false,
                errorMessage = lastError
            )
        } else {
            LyricsResult(
                trackName = title,
                artistName = artist,
                plainLyrics = null,
                syncedLyrics = null,
                parsedLines = emptyList(),
                notFound = true
            )
        }
    }

    private fun buildRequest(url: String): Request =
        Request.Builder()
            .url(url)
            .header("User-Agent", "balGramPure/1.0 (Android; LRCLIB client)")
            .header("Accept", "application/json")
            .build()

    private fun pickBestSearchMatch(
        arr: JSONArray,
        targetDurationSec: Int,
        fallbackTitle: String,
        fallbackArtist: String
    ): LyricsResult? {
        var bestScore = Int.MIN_VALUE
        var bestResult: LyricsResult? = null
        val normTitle = stripNoise(fallbackTitle).lowercase(Locale.ROOT)
        val normArtist = stripNoise(fallbackArtist).lowercase(Locale.ROOT)

        for (i in 0 until arr.length().coerceAtMost(20)) {
            val obj = arr.optJSONObject(i) ?: continue
            val parsed = parseItemJson(obj, fallbackTitle, fallbackArtist)
            if (!parsed.hasLyrics) continue

            var score = 0
            if (parsed.hasSynced) score += 100
            if (parsed.hasPlain) score += 20

            val itemDur = obj.optDouble("duration", -1.0)
            if (targetDurationSec > 0 && itemDur > 0) {
                val diff = abs(itemDur - targetDurationSec)
                score += when {
                    diff <= 2.0 -> 45
                    diff <= 5.0 -> 30
                    diff <= 10.0 -> 15
                    diff <= 25.0 -> 0
                    else -> -25
                }
            }

            val candTitle = stripNoise(obj.optString("trackName", obj.optString("name", ""))).lowercase(Locale.ROOT)
            val candArtist = stripNoise(obj.optString("artistName", "")).lowercase(Locale.ROOT)
            if (normTitle.isNotEmpty() && candTitle == normTitle) score += 25
            else if (normTitle.isNotEmpty() && (candTitle.contains(normTitle) || normTitle.contains(candTitle))) score += 10
            if (normArtist.isNotEmpty() && candArtist == normArtist) score += 20
            else if (normArtist.isNotEmpty() && (candArtist.contains(normArtist) || normArtist.contains(candArtist))) score += 8

            if (score > bestScore) {
                bestScore = score
                bestResult = parsed
            }
        }
        return bestResult
    }

    private fun parseItemJson(obj: JSONObject, fallbackTitle: String, fallbackArtist: String): LyricsResult {
        val track = obj.optString("trackName").ifBlank { obj.optString("name").ifBlank { fallbackTitle } }
        val artist = obj.optString("artistName").ifBlank { fallbackArtist }
        val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        val parsed = parseLrc(synced)
        return LyricsResult(
            trackName = track,
            artistName = artist,
            plainLyrics = plain,
            syncedLyrics = synced,
            parsedLines = parsed,
            notFound = parsed.isEmpty() && plain.isNullOrBlank()
        )
    }

    private fun stripNoise(input: String): String {
        val cleaned = NOISE_PATTERN.matcher(input).replaceAll(" ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.ifEmpty { input.trim() }
    }

    private fun buildCacheKey(artist: String, title: String, durationSec: Int): String {
        val bucket = if (durationSec > 0) (durationSec / 5).toString() else "0"
        val raw = "${artist.lowercase(Locale.ROOT)}|${title.lowercase(Locale.ROOT)}|$bucket"
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            md.digest(raw.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(32)
        } catch (_: Throwable) {
            raw.hashCode().toUInt().toString(16)
        }
    }

    private fun cacheDir(context: Context): File = File(context.filesDir, CACHE_DIR_NAME).apply {
        if (!exists()) mkdirs()
    }

    private fun readDiskCache(context: Context, key: String): LyricsResult? {
        return try {
            val file = File(cacheDir(context), "$key.json")
            if (!file.exists()) return null
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val savedAt = obj.optLong("savedAt", 0L)
            val notFound = obj.optBoolean("notFound", false)
            val ttl = if (notFound) MISS_TTL_MS else HIT_TTL_MS
            if (System.currentTimeMillis() - savedAt > ttl) {
                file.delete()
                return null
            }
            val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() }
            val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() }
            val parsed = parseLrc(synced)
            LyricsResult(
                trackName = obj.optString("trackName", ""),
                artistName = obj.optString("artistName", ""),
                plainLyrics = plain,
                syncedLyrics = synced,
                parsedLines = parsed,
                notFound = notFound || (parsed.isEmpty() && plain.isNullOrBlank())
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeDiskCache(context: Context, key: String, result: LyricsResult) {
        try {
            val dir = cacheDir(context)
            val file = File(dir, "$key.json")
            val json = JSONObject().apply {
                put("savedAt", System.currentTimeMillis())
                put("trackName", result.trackName)
                put("artistName", result.artistName)
                put("plainLyrics", result.plainLyrics ?: "")
                put("syncedLyrics", result.syncedLyrics ?: "")
                put("notFound", result.notFound)
            }
            file.writeText(json.toString(), Charsets.UTF_8)

            // Bound disk cache size
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return
            if (files.size > MAX_DISK_FILES) {
                files.sortBy { it.lastModified() }
                for (i in 0 until files.size - MAX_DISK_FILES) {
                    files[i].delete()
                }
            }
        } catch (_: Throwable) {
        }
    }

    @JvmStatic
    fun showLyricsSheet(context: Context, initialCoverBitmap: Bitmap? = null) {
        val initialMsg = MediaController.getInstance().playingMessageObject
        if (initialMsg == null || !initialMsg.isMusic) {
            Toast.makeText(
                context,
                BalgramLocale.tr("Сейчас не играет трек", "No music track is playing"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val isDark = BalgramSettingsUi.isDark()
        val baseColor = PureThemeManager.getActivePalette()?.surface
            ?: Theme.getColor(Theme.key_player_background)
        val textPrimary = if (isDark) Color.WHITE else 0xFF141418.toInt()
        val textSecondary = ColorUtils.setAlphaComponent(textPrimary, if (isDark) 0xAA else 0x99)
        val textInactive = ColorUtils.setAlphaComponent(textPrimary, if (isDark) 0x6E else 0x66)
        val accent = BalgramSettingsUi.accentColor()

        val root = FrameLayout(context).apply {
            clipToOutline = true
            background = PureDrawableFactory.createRoundedRect(baseColor, 20f, 20f, 0f, 0f)
        }

        val backdrop = DynamicPlayerBackdropView(context)
        backdrop.setFeatureEnabled(true)
        backdrop.updateTrack(initialCoverBitmap, isDark, baseColor)
        root.addView(backdrop, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))

        val contentCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(contentCol, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))

        // Grab handle
        contentCol.addView(
            View(context).apply {
                background = PureDrawableFactory.createPill(ColorUtils.setAlphaComponent(textPrimary, 0x3D), 2f)
            },
            LinearLayout.LayoutParams(AndroidUtilities.dp(36f), AndroidUtilities.dp(4f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = AndroidUtilities.dp(10f)
                bottomMargin = AndroidUtilities.dp(8f)
            }
        )

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(AndroidUtilities.dp(18f), AndroidUtilities.dp(4f), AndroidUtilities.dp(14f), AndroidUtilities.dp(10f))
        }
        val titleCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val titleTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17f)
            typeface = AndroidUtilities.bold()
            setTextColor(textPrimary)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val artistTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(textSecondary)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        titleCol.addView(titleTv)
        titleCol.addView(artistTv)
        header.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val badgeTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11f)
            typeface = AndroidUtilities.bold()
            setTextColor(textSecondary)
            setPadding(AndroidUtilities.dp(8f), AndroidUtilities.dp(4f), AndroidUtilities.dp(8f), AndroidUtilities.dp(4f))
            background = PureDrawableFactory.createPill(ColorUtils.setAlphaComponent(textPrimary, if (isDark) 0x1E else 0x12), 10f)
            visibility = View.GONE
        }
        header.addView(badgeTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        contentCol.addView(header)

        // Body area — fills full remaining height edge-to-edge down to the bottom edge
        val bodyFrame = FrameLayout(context)
        val minBodyHeight = (context.resources.displayMetrics.heightPixels * 0.72f).toInt()
            .coerceAtLeast(AndroidUtilities.dp(360f))
        contentCol.addView(
            bodyFrame,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                // Guarantee tall full-screen feel inside BottomSheet measurement
            }
        )
        root.minimumHeight = (context.resources.displayMetrics.heightPixels - AndroidUtilities.statusBarHeight).coerceAtLeast(minBodyHeight)

        val progressBar = ProgressBar(context).apply {
            indeterminateDrawable?.setColorFilter(accent, PorterDuff.Mode.SRC_IN)
        }
        bodyFrame.addView(
            progressBar,
            LayoutHelper.createFrame(34, 34f, Gravity.CENTER, 0f, 0f, 0f, 0f)
        )

        val stateBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(AndroidUtilities.dp(24f), AndroidUtilities.dp(24f), AndroidUtilities.dp(24f), AndroidUtilities.dp(24f))
            visibility = View.GONE
        }
        val stateTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f)
            setTextColor(textSecondary)
            gravity = Gravity.CENTER
            setLineSpacing(AndroidUtilities.dpf2(2f), 1f)
        }
        stateBox.addView(stateTv)
        val retryBtn = BalgramSettingsUi.createSecondaryButton(
            context,
            BalgramLocale.tr("Повторить", "Retry"),
            accent
        ) {}
        stateBox.addView(
            retryBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(14f)
            }
        )
        bodyFrame.addView(stateBox, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))

        var userScrollingUntilMs = 0L
        val scrollView = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(AndroidUtilities.dp(40f))
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            visibility = View.GONE
            setOnTouchListener { _, ev ->
                if (ev.actionMasked == MotionEvent.ACTION_MOVE || ev.actionMasked == MotionEvent.ACTION_DOWN) {
                    userScrollingUntilMs = System.currentTimeMillis() + 3_500L
                }
                false
            }
        }
        val initialBottomInset = AndroidUtilities.navigationBarHeight
        val linesContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                AndroidUtilities.dp(20f),
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(20f),
                initialBottomInset + AndroidUtilities.dp(28f)
            )
        }
        contentCol.setPadding(0, AndroidUtilities.statusBarHeight, 0, 0)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val topInset = maxOf(bars.top, AndroidUtilities.statusBarHeight)
            val bottomInset = maxOf(bars.bottom, AndroidUtilities.navigationBarHeight)
            contentCol.setPadding(0, topInset, 0, 0)
            linesContainer.setPadding(
                AndroidUtilities.dp(20f),
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(20f),
                bottomInset + AndroidUtilities.dp(28f)
            )
            insets
        }
        scrollView.addView(linesContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))
        bodyFrame.addView(scrollView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))

        var currentAccount = initialMsg.currentAccount
        var currentTrackKey = ""
        var activeSyncedLines: List<LyricLine> = emptyList()
        var lineViews: List<TextView> = emptyList()
        var activeIndex = -1
        var requestSeq = 0
        var dismissed = false

        fun updateActiveLine(forceScroll: Boolean = false) {
            if (activeSyncedLines.isEmpty() || lineViews.isEmpty()) return
            val playing = MediaController.getInstance().playingMessageObject ?: return
            val durationSec = playing.duration
            val posMs = if (durationSec > 0 && playing.audioProgress > 0f) {
                (playing.audioProgress * durationSec * 1000.0).toLong()
            } else {
                playing.audioProgressSec * 1000L
            }

            var idx = -1
            for (i in activeSyncedLines.indices) {
                if (posMs + 180L >= activeSyncedLines[i].timeMs) {
                    idx = i
                } else {
                    break
                }
            }
            if (idx == activeIndex && !forceScroll) return
            val prev = activeIndex
            activeIndex = idx
            if (prev in lineViews.indices) {
                lineViews[prev].apply {
                    setTextColor(textInactive)
                    animate().scaleX(1f).scaleY(1f).setDuration(180).start()
                }
            }
            if (idx in lineViews.indices) {
                val targetView = lineViews[idx]
                targetView.setTextColor(textPrimary)
                targetView.animate().scaleX(1.03f).scaleY(1.03f).setDuration(180).start()
                if (forceScroll || System.currentTimeMillis() > userScrollingUntilMs) {
                    scrollView.post {
                        val targetY = (targetView.top - scrollView.height / 3).coerceAtLeast(0)
                        scrollView.smoothScrollTo(0, targetY)
                    }
                }
            }
        }

        fun loadForCurrentTrack(forceRefresh: Boolean = false) {
            val playing = MediaController.getInstance().playingMessageObject ?: return
            val title = playing.musicTitle.orEmpty().trim()
            val artist = playing.musicAuthor.orEmpty().trim()
            val durationSec = playing.duration.toInt()
            val trackKey = "${playing.dialogId}_${playing.id}_${artist}_${title}"
            if (!forceRefresh && trackKey == currentTrackKey) return
            currentTrackKey = trackKey

            titleTv.text = title.ifEmpty { BalgramLocale.tr("Без названия", "Untitled") }
            artistTv.text = artist.ifEmpty { BalgramLocale.tr("Неизвестный исполнитель", "Unknown artist") }
            MediaController.getInstance().audioInfo?.cover?.let {
                backdrop.updateTrack(it, isDark, baseColor)
            }

            progressBar.visibility = View.VISIBLE
            stateBox.visibility = View.GONE
            scrollView.visibility = View.GONE
            badgeTv.visibility = View.GONE
            activeSyncedLines = emptyList()
            lineViews = emptyList()
            activeIndex = -1
            linesContainer.removeAllViews()

            val seq = ++requestSeq
            fetchLyrics(context, artist, title, durationSec, forceRefresh) { res ->
                if (dismissed || seq != requestSeq) return@fetchLyrics
                progressBar.visibility = View.GONE

                if (!res.errorMessage.isNullOrBlank()) {
                    stateTv.text = BalgramLocale.tr(
                        "Не удалось загрузить текст\n(${res.errorMessage})",
                        "Failed to load lyrics\n(${res.errorMessage})"
                    )
                    retryBtn.setOnClickListener { loadForCurrentTrack(forceRefresh = true) }
                    stateBox.visibility = View.VISIBLE
                    return@fetchLyrics
                }

                if (!res.hasLyrics) {
                    stateTv.text = BalgramLocale.tr(
                        "Текст для этого трека не найден",
                        "Lyrics not found for this track"
                    )
                    retryBtn.setOnClickListener { loadForCurrentTrack(forceRefresh = true) }
                    stateBox.visibility = View.VISIBLE
                    return@fetchLyrics
                }

                scrollView.visibility = View.VISIBLE
                scrollView.scrollTo(0, 0)
                badgeTv.visibility = View.VISIBLE
                badgeTv.text = if (res.hasSynced) "LRCLIB · LRC" else "LRCLIB"

                if (res.hasSynced) {
                    activeSyncedLines = res.parsedLines
                    val created = ArrayList<TextView>(res.parsedLines.size)
                    res.parsedLines.forEach { line ->
                        val tv = TextView(context).apply {
                            text = if (line.text.isEmpty()) "♪" else line.text
                            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19f)
                            typeface = AndroidUtilities.bold()
                            setTextColor(textInactive)
                            pivotX = 0f
                            setLineSpacing(AndroidUtilities.dpf2(2f), 1.05f)
                            setPadding(0, AndroidUtilities.dp(9f), 0, AndroidUtilities.dp(9f))
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                val msg = MediaController.getInstance().playingMessageObject ?: return@setOnClickListener
                                val durSec = msg.duration
                                if (durSec > 0) {
                                    val progress = (line.timeMs / 1000.0 / durSec).toFloat().coerceIn(0f, 1f)
                                    MediaController.getInstance().seekToProgress(msg, progress)
                                    userScrollingUntilMs = 0L
                                    updateActiveLine(forceScroll = true)
                                }
                            }
                            setOnLongClickListener {
                                val plainAll = res.parsedLines.joinToString("\n") { it.text }.trim()
                                AndroidUtilities.addToClipboard(plainAll)
                                Toast.makeText(
                                    context,
                                    BalgramLocale.tr("Текст скопирован", "Lyrics copied"),
                                    Toast.LENGTH_SHORT
                                ).show()
                                true
                            }
                        }
                        linesContainer.addView(
                            tv,
                            LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            )
                        )
                        created.add(tv)
                    }
                    lineViews = created
                    updateActiveLine(forceScroll = true)
                } else {
                    val plainText = res.plainLyrics.orEmpty().trim()
                    val tv = TextView(context).apply {
                        text = plainText
                        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16.5f)
                        setTextColor(textPrimary)
                        setLineSpacing(AndroidUtilities.dpf2(4f), 1.15f)
                        setTextIsSelectable(true)
                        setOnLongClickListener {
                            AndroidUtilities.addToClipboard(plainText)
                            Toast.makeText(
                                context,
                                BalgramLocale.tr("Текст скопирован", "Lyrics copied"),
                                Toast.LENGTH_SHORT
                            ).show()
                            true
                        }
                    }
                    linesContainer.addView(
                        tv,
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                }
            }
        }

        val observer = NotificationCenter.NotificationCenterDelegate { id, _, _ ->
            if (dismissed) return@NotificationCenterDelegate
            when (id) {
                NotificationCenter.messagePlayingProgressDidChanged -> updateActiveLine(false)
                NotificationCenter.messagePlayingDidStart -> loadForCurrentTrack(false)
            }
        }

        val tickRunnable = object : Runnable {
            override fun run() {
                if (dismissed) return
                if (!MediaController.getInstance().isMessagePaused) {
                    updateActiveLine(false)
                }
                AndroidUtilities.runOnUIThread(this, 250L)
            }
        }

        val sheet = object : BottomSheet(context, false) {
            override fun canDismissWithSwipe(): Boolean = true

            override fun dismiss() {
                if (!dismissed) {
                    dismissed = true
                    AndroidUtilities.cancelRunOnUIThread(tickRunnable)
                    NotificationCenter.getInstance(currentAccount).removeObserver(observer, NotificationCenter.messagePlayingProgressDidChanged)
                    NotificationCenter.getInstance(currentAccount).removeObserver(observer, NotificationCenter.messagePlayingDidStart)
                }
                super.dismiss()
            }
        }
        sheet.apply {
            setApplyBottomPadding(false)
            useBackgroundTopPadding = false
            fixNavigationBar(Color.TRANSPARENT)
            setCustomView(root)
        }
        NotificationCenter.getInstance(currentAccount).addObserver(observer, NotificationCenter.messagePlayingProgressDidChanged)
        NotificationCenter.getInstance(currentAccount).addObserver(observer, NotificationCenter.messagePlayingDidStart)
        loadForCurrentTrack(false)
        AndroidUtilities.runOnUIThread(tickRunnable, 250L)
        sheet.show()
    }
}
