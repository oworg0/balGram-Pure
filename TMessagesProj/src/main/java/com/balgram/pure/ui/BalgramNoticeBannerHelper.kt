package com.balgram.pure.ui

import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.balgram.pure.about.BalgramUpdateChecker
import com.balgram.pure.badges.BalgramBadgeManager
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.relay.BalgramRelayConfig
import com.balgram.pure.relay.DeviceSecureStorage
import com.balgram.pure.relay.DonorAuthManager
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.messenger.browser.Browser
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.LayoutHelper
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Compact bottom notification pill for:
 * 1. New stable update (all users)
 * 2. New private beta (strictly supporter+ with beta updates enabled)
 * 3. New active poll without user's vote (strictly supporter+)
 *
 * Matches active PureTheme (dense matte surface, no blur, no 1dp border in Minimal Pill).
 * Dismissed IDs are persisted in BalgramConfig so closed banners do not reappear.
 */
object BalgramNoticeBannerHelper {

    private const val POLL_CHECK_COOLDOWN_MS = 10L * 60L * 1000L

    data class Notice(
        val id: String,
        val title: String,
        val actionLabel: String,
        val iconRes: Int,
        val onAction: (BaseFragment) -> Unit
    )

    fun interface Listener {
        fun onNoticeChanged()
    }

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-notice-poll").apply { isDaemon = true }
    }

    @Volatile
    private var latestUnvotedPollId: String = ""

    @Volatile
    private var lastPollCheckMs: Long = 0L

    @Volatile
    private var pollCheckInFlight: Boolean = false

    @JvmStatic
    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        AndroidUtilities.runOnUIThread {
            for (l in listeners) l.onNoticeChanged()
        }
    }

    @JvmStatic
    fun formatTag(rawTag: String): String {
        val t = rawTag.trim()
        return if (t.startsWith("v", ignoreCase = true)) t else "v$t"
    }

    @JvmStatic
    @JvmOverloads
    fun refreshActivePollIfNeeded(context: Context?, force: Boolean = false) {
        if (context == null || !BalgramConfig.isInitialized()) return
        if (!BalgramBadgeManager.isCurrentUserSupporterOrHigher()) {
            if (latestUnvotedPollId.isNotEmpty()) {
                latestUnvotedPollId = ""
                notifyListeners()
            }
            return
        }
        val now = System.currentTimeMillis()
        if (!force && lastPollCheckMs > 0L && now - lastPollCheckMs < POLL_CHECK_COOLDOWN_MS) return
        if (pollCheckInFlight) return
        pollCheckInFlight = true
        lastPollCheckMs = now
        val appCtx = context.applicationContext
        val token = DonorAuthManager.getToken(appCtx)
        val deviceId = DeviceSecureStorage.getOrCreateDeviceId(appCtx)
        val headers = if (deviceId.isNotEmpty()) mapOf("X-Device-Id" to deviceId) else emptyMap()
        executor.execute {
            try {
                val resp = BalgramRelayConfig.get(
                    "/api/votes",
                    bearerToken = token.ifEmpty { null },
                    extraHeaders = headers,
                    timeoutMs = 10_000
                )
                if (resp.ok && resp.json != null) {
                    val arr = resp.json.optJSONArray("polls")
                    var foundId = ""
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val closed = o.optBoolean("closed", false) || o.optString("status") == "closed"
                            if (closed) continue
                            val myVote = if (o.has("my_vote") && !o.isNull("my_vote")) {
                                o.optString("my_vote", "").trim()
                            } else ""
                            if (myVote.isNotEmpty()) continue
                            val id = o.optString("id", "").trim()
                            if (id.isNotEmpty() && !BalgramConfig.isNoticeDismissed("poll:$id")) {
                                foundId = id
                                break
                            }
                        }
                    }
                    if (foundId != latestUnvotedPollId) {
                        latestUnvotedPollId = foundId
                        notifyListeners()
                    }
                }
            } catch (_: Throwable) {
            } finally {
                pollCheckInFlight = false
            }
        }
    }

    @JvmStatic
    fun resolveCurrentNotice(): Notice? {
        if (!BalgramConfig.isInitialized()) return null

        // Priority 1: Update (all users)
        val update = BalgramUpdateChecker.getAvailableUpdate(includeDismissed = true)
        if (update != null && update.isNewer) {
            val id = "update:${update.tag}"
            if (!BalgramConfig.isNoticeDismissed(id)) {
                val tag = formatTag(update.tag)
                return Notice(
                    id = id,
                    title = BalgramLocale.trFmt("Доступно обновление %s", "Update %s available", tag),
                    actionLabel = BalgramLocale.tr("Открыть", "Open"),
                    iconRes = R.drawable.msg_download,
                    onAction = { fragment ->
                        fragment.parentActivity?.let { act ->
                            Browser.openUrl(act, update.apkDownloadUrl)
                        }
                    }
                )
            }
        }

        // Priority 2: Private beta (strictly supporter+ with beta updates enabled)
        if (BalgramBadgeManager.isCurrentUserSupporterOrHigher() && BalgramUpdateChecker.isBetaChannelEnabled()) {
            val beta = BalgramUpdateChecker.getAvailableBetaUpdate()
            if (beta != null && beta.isNewer) {
                val id = "beta:${beta.tag}"
                if (!BalgramConfig.isNoticeDismissed(id)) {
                    val tag = formatTag(beta.tag)
                    return Notice(
                        id = id,
                        title = BalgramLocale.trFmt("Новая бета %s", "New beta %s", tag),
                        actionLabel = BalgramLocale.tr("Открыть", "Open"),
                        iconRes = R.drawable.msg_speed,
                        onAction = { fragment ->
                            fragment.parentActivity?.let { act ->
                                Browser.openUrl(act, beta.apkDownloadUrl)
                            }
                        }
                    )
                }
            }
        }

        // Priority 3: New active unvoted poll (strictly supporter+)
        if (BalgramBadgeManager.isCurrentUserSupporterOrHigher()) {
            val pid = latestUnvotedPollId
            if (pid.isNotEmpty() && !BalgramConfig.isNoticeDismissed("poll:$pid")) {
                return Notice(
                    id = "poll:$pid",
                    title = BalgramLocale.tr("Новое голосование", "New poll"),
                    actionLabel = BalgramLocale.tr("Открыть", "Open"),
                    iconRes = R.drawable.msg_stats,
                    onAction = { fragment ->
                        fragment.presentFragment(FeatureVotingActivity())
                    }
                )
            }
        }

        return null
    }

    @JvmStatic
    fun buildPillView(
        fragment: BaseFragment,
        notice: Notice,
        onDismissed: (() -> Unit)? = null
    ): View? {
        val context = fragment.parentActivity ?: return null
        val accent = BalgramSettingsUi.accentColor()
        val onAccent = BalgramSettingsUi.onAccentColor(accent)
        val surface = BalgramSettingsUi.cardBackgroundColor()
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()
        val isDark = BalgramSettingsUi.isDark()
        val pillRadius = 22f

        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = PureDrawableFactory.createRoundedRect(surface, pillRadius)
            setPadding(
                AndroidUtilities.dp(10f),
                AndroidUtilities.dp(7f),
                AndroidUtilities.dp(6f),
                AndroidUtilities.dp(7f)
            )
            elevation = AndroidUtilities.dpf2(4f)
            isClickable = true
            isFocusable = true
            setOnClickListener { notice.onAction(fragment) }
        }

        val iconWrap = FrameLayout(context).apply {
            background = PureDrawableFactory.createCircle(
                PureThemePalette.withAlpha(accent, if (isDark) 0x26 else 0x16)
            )
            addView(
                ImageView(context).apply {
                    setImageResource(notice.iconRes)
                    setColorFilter(accent)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                },
                FrameLayout.LayoutParams(AndroidUtilities.dp(16f), AndroidUtilities.dp(16f), Gravity.CENTER)
            )
        }
        pill.addView(
            iconWrap,
            LinearLayout.LayoutParams(AndroidUtilities.dp(28f), AndroidUtilities.dp(28f)).apply {
                rightMargin = AndroidUtilities.dp(9f)
            }
        )

        pill.addView(
            TextView(context).apply {
                text = notice.title
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
                typeface = AndroidUtilities.bold()
                setTextColor(textPrimary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        pill.addView(
            TextView(context).apply {
                text = notice.actionLabel
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
                typeface = AndroidUtilities.bold()
                setTextColor(onAccent)
                background = PureDrawableFactory.createRoundedRipple(
                    accent,
                    PureThemePalette.withAlpha(onAccent, 0x24),
                    14f
                )
                setPadding(
                    AndroidUtilities.dp(10f),
                    AndroidUtilities.dp(5f),
                    AndroidUtilities.dp(10f),
                    AndroidUtilities.dp(5f)
                )
                setOnClickListener { notice.onAction(fragment) }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = AndroidUtilities.dp(8f)
            }
        )

        val closeBtn = ImageView(context).apply {
            setImageResource(R.drawable.msg_close)
            setColorFilter(textSecondary)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(AndroidUtilities.dp(6f), AndroidUtilities.dp(6f), AndroidUtilities.dp(6f), AndroidUtilities.dp(6f))
            contentDescription = BalgramLocale.tr("Закрыть", "Dismiss")
            setOnClickListener {
                BalgramConfig.dismissNoticeId(notice.id)
                if (notice.id.startsWith("poll:")) {
                    latestUnvotedPollId = ""
                }
                notifyListeners()
                onDismissed?.invoke()
            }
        }
        pill.addView(
            closeBtn,
            LinearLayout.LayoutParams(AndroidUtilities.dp(28f), AndroidUtilities.dp(28f)).apply {
                leftMargin = AndroidUtilities.dp(4f)
            }
        )

        return pill
    }

    /**
     * Lightweight floating host that stays cleanly anchored above the bottom dock & nav bar
     * inside DialogsActivity without overlapping the FABs or search input.
     */
    class DialogsNoticeController(
        fragment: BaseFragment,
        private val container: FrameLayout
    ) {
        private val fragmentRef = WeakReference(fragment)
        private val slot = FrameLayout(container.context).apply {
            visibility = View.GONE
            clipChildren = false
            clipToPadding = false
        }
        private var currentNoticeId: String = ""
        private var lastBottomPx: Int = -1

        private val noticeListener = Listener { render() }
        private val updateListener = BalgramUpdateChecker.Listener { render() }
        private val badgeListener = BalgramBadgeManager.Listener {
            fragmentRef.get()?.parentActivity?.let { refreshActivePollIfNeeded(it) }
            render()
        }

        init {
            container.addView(
                slot,
                LayoutHelper.createFrame(
                    LayoutHelper.MATCH_PARENT,
                    LayoutHelper.WRAP_CONTENT.toFloat(),
                    Gravity.BOTTOM or Gravity.START,
                    12f,
                    0f,
                    82f,
                    14f
                )
            )
            addListener(noticeListener)
            BalgramUpdateChecker.addListener(updateListener)
            BalgramBadgeManager.addListener(badgeListener)
            fragment.parentActivity?.let { refreshActivePollIfNeeded(it) }
            render()
        }

        fun updateBottomOffset(bottomPx: Int) {
            if (bottomPx == lastBottomPx) return
            lastBottomPx = bottomPx
            val lp = slot.layoutParams as? FrameLayout.LayoutParams ?: return
            lp.bottomMargin = bottomPx
            slot.layoutParams = lp
        }

        fun render() {
            val fragment = fragmentRef.get() ?: return
            val notice = resolveCurrentNotice()
            if (notice == null) {
                currentNoticeId = ""
                slot.removeAllViews()
                slot.visibility = View.GONE
                return
            }
            if (notice.id == currentNoticeId && slot.childCount > 0) {
                slot.visibility = View.VISIBLE
                return
            }
            val view = buildPillView(fragment, notice) { render() } ?: return
            currentNoticeId = notice.id
            slot.removeAllViews()
            slot.addView(view, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))
            slot.visibility = View.VISIBLE
            slot.bringToFront()
        }

        fun destroy() {
            removeListener(noticeListener)
            BalgramUpdateChecker.removeListener(updateListener)
            BalgramBadgeManager.removeListener(badgeListener)
            (slot.parent as? ViewGroup)?.removeView(slot)
        }
    }
}
