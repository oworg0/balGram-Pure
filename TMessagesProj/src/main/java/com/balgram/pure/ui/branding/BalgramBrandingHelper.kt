package com.balgram.pure.ui.branding

import android.content.Context
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.balgram.pure.about.BalgramSupportConfig
import com.balgram.pure.about.BalgramUpdateChecker
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.AboutBalgramActivity
import com.balgram.pure.ui.theme.PureDrawableFactory
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.messenger.browser.Browser
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.LaunchActivity

/**
 * Branded titles, descriptions, and icons for IntroActivity and LoginActivity.
 * Keeps auth/SMS/2FA logic in LoginActivity completely untouched.
 */
object BalgramBrandingHelper {

    @JvmStatic
    fun getIntroTitles(): Array<CharSequence> = arrayOf(
        "balGram Pure",
        BalgramLocale.tr("Встроенный обход", "Built-in bypass"),
        BalgramLocale.tr("Режим призрака", "Ghost mode"),
        BalgramLocale.tr("Гибкий интерфейс", "Flexible design"),
        BalgramLocale.tr("AI и речь", "AI & speech"),
        BalgramLocale.tr("Открытый код", "Open source")
    )

    @JvmStatic
    fun getIntroMessages(): Array<String> = arrayOf(
        BalgramLocale.tr(
            "Чистый и быстрый клиент Telegram с контролем над интерфейсом, приватностью и сетью.",
            "Clean, fast Telegram client with control over design, privacy, and network."
        ),
        BalgramLocale.tr(
            "Встроенный обход блокировок работает без сторонних VPN и сам подбирает маршрут.",
            "Built-in connection bypass works without extra VPNs and switches routes automatically."
        ),
        BalgramLocale.tr(
            "Скрывайте прочтение, онлайн и набор текста. Сохраняйте удалённые сообщения и правки.",
            "Hide read receipts, online status, and typing. Keep deleted messages and edit history."
        ),
        BalgramLocale.tr(
            "Три стиля оформления, четыре темы, свои шрифты, 13 иконок и виджеты в поиске.",
            "Three styles, four themes, custom fonts, 13 app icons, and search-bar widgets."
        ),
        BalgramLocale.tr(
            "Пересказ и ответы по API, расшифровка голосовых и озвучка текста прямо в чате.",
            "API summaries and replies, voice transcription, and text-to-speech right in chat."
        ),
        BalgramLocale.tr(
            "Чистая база Telegram FOSS. Локальные данные хранятся только на вашем устройстве.",
            "Clean Telegram FOSS base. Local data stays strictly on your device."
        )
    )

    @JvmStatic
    fun getStartButtonText(): String =
        BalgramLocale.tr("Начать общение", "Start Messaging")

    @JvmStatic
    fun createIntroLogoOverlay(context: Context): FrameLayout {
        return FrameLayout(context).apply {
            clipToOutline = true
            background = PureDrawableFactory.createRoundedRect(0xFF0E7C5B.toInt(), 28f)
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.ic_launcher_balgram_pure)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                },
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat())
            )
        }
    }

    @JvmStatic
    fun createLoginLogoView(context: Context): FrameLayout {
        return FrameLayout(context).apply {
            clipToOutline = true
            background = PureDrawableFactory.createRoundedRect(0xFF0E7C5B.toInt(), 18f)
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.ic_launcher_balgram_pure)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                },
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat())
            )
            layoutParams = LinearLayout.LayoutParams(AndroidUtilities.dp(64f), AndroidUtilities.dp(64f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = AndroidUtilities.dp(16f)
            }
        }
    }

    @JvmStatic
    fun getLoginPhoneTitle(): String =
        BalgramLocale.tr("Вход в balGram Pure", "Sign in to balGram Pure")

    @JvmStatic
    fun getLoginPhoneSubtitle(): String =
        BalgramLocale.tr(
            "Введите номер телефона — код подтверждения придёт от Telegram.",
            "Enter your phone number to receive a Telegram login code."
        )

    @JvmStatic
    fun getRegisterTitle(): String =
        BalgramLocale.tr("Ваш профиль", "Your profile")

    @JvmStatic
    fun getRegisterSubtitle(): String =
        BalgramLocale.tr(
            "Укажите имя и при желании добавьте фото.",
            "Enter your name and add a photo if you like."
        )

    /**
     * Opens balGram Pure's own update screen and starts a release check instead of
     * redirecting users to Google Play or stock Telegram download links.
     */
    @JvmStatic
    fun openPureUpdateScreen(context: Context?, fragment: BaseFragment?) {
        val targetFragment = fragment ?: LaunchActivity.getLastFragment()
        if (targetFragment != null) {
            try {
                targetFragment.presentFragment(AboutBalgramActivity())
                BalgramUpdateChecker.checkNow(force = true, onComplete = null)
                return
            } catch (_: Throwable) {
            }
        }
        val ctx = context ?: targetFragment?.parentActivity ?: return
        try {
            Browser.openUrl(ctx, BalgramSupportConfig.GITHUB_RELEASES_URL)
        } catch (_: Throwable) {
            try {
                Browser.openUrl(ctx, BalgramSupportConfig.OFFICIAL_CHANNEL_URL)
            } catch (_: Throwable) {
            }
        }
    }
}
