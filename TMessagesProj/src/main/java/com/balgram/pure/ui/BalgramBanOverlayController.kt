package com.balgram.pure.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.balgram.pure.about.BalgramSupportConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.relay.BalgramBanManager
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.MessagesController
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.ui.Components.LayoutHelper
import java.lang.ref.WeakReference

/**
 * Non-dismissable full-screen blocking overlay displayed above LaunchActivity when the
 * current Telegram account or device is banned in balgram-relay.
 */
object BalgramBanOverlayController {

    private var hostRef: WeakReference<FrameLayout>? = null
    private var activityRef: WeakReference<Activity>? = null
    private var overlayView: FrameLayout? = null
    private var currentlyShowing = false

    private val listener = BalgramBanManager.Listener { state ->
        AndroidUtilities.runOnUIThread {
            if (state != null && state.banned) {
                show(state)
            } else {
                hide()
            }
        }
    }

    @JvmStatic
    fun attach(activity: Activity, rootFrame: FrameLayout) {
        activityRef = WeakReference(activity)
        hostRef = WeakReference(rootFrame)
        BalgramBanManager.addListener(listener)
        val initial = BalgramBanManager.getActiveBanState(activity)
        if (initial != null && initial.banned) {
            show(initial)
        } else {
            hide()
        }
    }

    @JvmStatic
    fun detach() {
        BalgramBanManager.removeListener(listener)
        overlayView = null
        currentlyShowing = false
        hostRef = null
        activityRef = null
    }

    @JvmStatic
    fun isShowing(): Boolean = currentlyShowing

    @JvmStatic
    fun refresh() {
        val state = BalgramBanManager.getActiveBanState(activityRef?.get())
        if (state != null && state.banned) {
            show(state)
        } else {
            hide()
        }
    }

    private fun hide() {
        currentlyShowing = false
        val ov = overlayView ?: return
        (ov.parent as? ViewGroup)?.removeView(ov)
        overlayView = null
    }

    private fun show(state: BalgramBanManager.BanState) {
        val activity = activityRef?.get() ?: return
        val host = hostRef?.get() ?: return
        currentlyShowing = true

        // Rebuild view so text/theme/scope always match current state
        overlayView?.let { (it.parent as? ViewGroup)?.removeView(it) }

        val bg = BalgramSettingsUi.screenBackgroundColor()
        val cardBg = BalgramSettingsUi.cardBackgroundColor()
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()
        val danger = BalgramSettingsUi.dangerColor()
        val accent = BalgramSettingsUi.accentColor()
        val isDark = BalgramSettingsUi.isDark()

        val root = FrameLayout(activity).apply {
            setBackgroundColor(bg)
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true
            elevation = AndroidUtilities.dpf2(200f)
            setOnTouchListener { _, _ -> true }
        }

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = PureDrawableFactory.createRoundedRect(cardBg, 22f)
            setPadding(
                AndroidUtilities.dp(24f),
                AndroidUtilities.dp(28f),
                AndroidUtilities.dp(24f),
                AndroidUtilities.dp(24f)
            )
        }

        val iconCircle = FrameLayout(activity).apply {
            background = PureDrawableFactory.createCircle(
                PureThemePalette.withAlpha(danger, if (isDark) 0x2A else 0x16)
            )
            addView(
                ImageView(activity).apply {
                    setImageResource(R.drawable.msg_warning)
                    setColorFilter(danger)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                },
                FrameLayout.LayoutParams(AndroidUtilities.dp(32f), AndroidUtilities.dp(32f), Gravity.CENTER)
            )
        }
        card.addView(iconCircle, LinearLayout.LayoutParams(AndroidUtilities.dp(64f), AndroidUtilities.dp(64f)))

        card.addView(
            TextView(activity).apply {
                text = BalgramLocale.tr("Доступ к balGram Pure ограничен", "Access to balGram Pure is restricted")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19f)
                typeface = AndroidUtilities.bold()
                setTextColor(textPrimary)
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(16f)
            }
        )

        val scopeText = if (state.isDeviceScope) {
            BalgramLocale.tr(
                "Заблокированы этот аккаунт и устройство. Смена аккаунта не снимет ограничение.",
                "Both this account and device are banned. Switching accounts will not remove this restriction."
            )
        } else {
            BalgramLocale.tr(
                "Этот аккаунт заблокирован в balGram Pure. Вы можете выйти из него и переключиться на другой аккаунт.",
                "This account is banned in balGram Pure. You can sign out and switch to another account."
            )
        }
        card.addView(
            TextView(activity).apply {
                text = scopeText
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
                setTextColor(textSecondary)
                gravity = Gravity.CENTER
                setLineSpacing(AndroidUtilities.dpf2(2f), 1.0f)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(8f)
            }
        )

        if (state.reason.isNotBlank()) {
            val reasonBox = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = PureDrawableFactory.createRoundedRect(
                    PureThemePalette.withAlpha(danger, if (isDark) 0x1E else 0x10),
                    14f
                )
                setPadding(
                    AndroidUtilities.dp(14f),
                    AndroidUtilities.dp(10f),
                    AndroidUtilities.dp(14f),
                    AndroidUtilities.dp(10f)
                )
            }
            reasonBox.addView(TextView(activity).apply {
                text = BalgramLocale.tr("Причина", "Reason")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f)
                typeface = AndroidUtilities.bold()
                setTextColor(danger)
            })
            reasonBox.addView(TextView(activity).apply {
                text = state.reason
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
                setTextColor(textPrimary)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(3f)
            })
            card.addView(reasonBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(16f)
            })
        }

        val supportBtn = BalgramSettingsUi.createPrimaryButton(
            context = activity,
            label = BalgramLocale.tr(
                "Написать в поддержку (@${BalgramSupportConfig.BADGE_BOT_USERNAME})",
                "Contact support (@${BalgramSupportConfig.BADGE_BOT_USERNAME})"
            ),
            bgColor = accent,
            fgColor = BalgramSettingsUi.onAccentColor(accent)
        ) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/${BalgramSupportConfig.BADGE_BOT_USERNAME}")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                activity.startActivity(intent)
            } catch (_: Throwable) {
            }
        }
        card.addView(supportBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(20f)
        })

        if (!state.isDeviceScope) {
            val logoutBtn = BalgramSettingsUi.createSecondaryButton(
                context = activity,
                label = BalgramLocale.tr("Выйти из аккаунта", "Log out"),
                tintColor = danger
            ) {
                try {
                    val account = UserConfig.selectedAccount
                    MessagesController.getInstance(account).performLogout(1)
                    BalgramBanManager.checkCurrentAccountAsync(activity, force = true)
                } catch (_: Throwable) {
                }
            }
            card.addView(logoutBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(10f)
            })
        }

        root.addView(
            card,
            LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT.toFloat(),
                Gravity.CENTER,
                22f,
                24f,
                22f,
                24f
            )
        )

        overlayView = root
        host.addView(root, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))
        root.requestFocus()
    }
}
