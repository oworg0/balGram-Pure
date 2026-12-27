package com.balgram.pure.premium

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.badges.BalgramBadgeManager
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.data.gid.GidScamBaseManager
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.speech.BalgramSttSheetHelper
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.MessageObject
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.UserConfig
import org.telegram.messenger.UserObject
import org.telegram.tgnet.TLRPC
import org.telegram.ui.Components.AnimatedEmojiDrawable
import org.telegram.ui.Components.ChatAvatarContainer
import org.telegram.ui.Components.ColoredImageSpan
import org.telegram.ui.Components.Premium.LimitReachedBottomSheet
import org.telegram.ui.Components.Premium.PremiumGradient
import org.telegram.ui.LaunchActivity

/**
 * Strictly client-side Local Telegram Premium module.
 * Never spoofs UserConfig.isPremium() globally so Telegram server API requests stay intact.
 */
object BalgramLocalPremium {

    private var lastPinHintTimeMs = 0L

    @JvmStatic
    fun isEnabled(): Boolean =
        BalgramConfig.isInitialized() && BalgramConfig.isLocalPremiumEnabled()

    @JvmStatic
    fun shouldHideChannelAds(): Boolean =
        isEnabled() && BalgramConfig.isLocalPremiumHideAds()

    @JvmStatic
    fun canUnlockAppIcons(): Boolean =
        isEnabled() && BalgramConfig.isLocalPremiumUnlockIcons()

    @JvmStatic
    fun canUseLocalEmojiStatusAndPreview(): Boolean =
        isEnabled() && BalgramConfig.isLocalPremiumEmojiStatus()

    @JvmStatic
    fun canUseLocalCustomEmoji(): Boolean =
        isEnabled() && BalgramConfig.isLocalPremiumEmoji()

    @JvmStatic
    fun canUseLocalCustomEmoji(account: Int): Boolean =
        canUseLocalCustomEmoji() && !UserConfig.getInstance(account).isPremium

    @JvmStatic
    fun canTranslateEntireChats(): Boolean =
        isEnabled() && BalgramConfig.isLocalPremiumRemoveUiLimits()

    @JvmStatic
    fun getLocalNameColorId(): Int =
        if (BalgramConfig.isInitialized()) BalgramConfig.getLocalPremiumNameColorId() else -1

    @JvmStatic
    fun getLocalNameEmojiId(): Long =
        if (BalgramConfig.isInitialized()) BalgramConfig.getLocalPremiumNameEmojiId() else 0L

    @JvmStatic
    fun getLocalProfileColorId(): Int =
        if (BalgramConfig.isInitialized()) BalgramConfig.getLocalPremiumProfileColorId() else -1

    @JvmStatic
    fun getLocalProfileEmojiId(): Long =
        if (BalgramConfig.isInitialized()) BalgramConfig.getLocalPremiumProfileEmojiId() else 0L

    @JvmStatic
    fun hasAnyLocalColor(): Boolean =
        getLocalNameColorId() >= 0 ||
            getLocalNameEmojiId() != 0L ||
            getLocalProfileColorId() >= 0 ||
            getLocalProfileEmojiId() != 0L

    @JvmStatic
    fun hasLocalNameColorForUser(user: TLRPC.User?): Boolean {
        if (!canUseLocalEmojiStatusAndPreview() || user == null) return false
        if (!user.self && !UserObject.isUserSelf(user)) return false
        return getLocalNameColorId() >= 0
    }

    @JvmStatic
    fun hasLocalNameEmojiForUser(user: TLRPC.User?): Boolean {
        if (!canUseLocalEmojiStatusAndPreview() || user == null) return false
        if (!user.self && !UserObject.isUserSelf(user)) return false
        return getLocalNameEmojiId() != 0L
    }

    @JvmStatic
    fun hasLocalProfileColorForUser(user: TLRPC.User?): Boolean {
        if (!canUseLocalEmojiStatusAndPreview() || user == null) return false
        if (!user.self && !UserObject.isUserSelf(user)) return false
        return getLocalProfileColorId() >= 0
    }

    @JvmStatic
    fun hasLocalProfileEmojiForUser(user: TLRPC.User?): Boolean {
        if (!canUseLocalEmojiStatusAndPreview() || user == null) return false
        if (!user.self && !UserObject.isUserSelf(user)) return false
        return getLocalProfileEmojiId() != 0L
    }

    @JvmStatic
    fun saveLocalColors(
        nameColorId: Int,
        nameEmojiId: Long,
        profileColorId: Int,
        profileEmojiId: Long
    ) {
        if (!BalgramConfig.isInitialized()) return
        BalgramConfig.setLocalPremiumNameColorId(nameColorId)
        BalgramConfig.setLocalPremiumNameEmojiId(nameEmojiId)
        BalgramConfig.setLocalPremiumProfileColorId(profileColorId)
        BalgramConfig.setLocalPremiumProfileEmojiId(profileEmojiId)
        notifyLocalUiChanged()
    }

    @JvmStatic
    fun clearLocalColors() {
        saveLocalColors(-1, 0L, -1, 0L)
    }

    @JvmStatic
    fun shouldHidePromoBanners(): Boolean =
        isEnabled() && BalgramConfig.isLocalPremiumHidePromo()

    @JvmStatic
    fun shouldRemoveLocalUiLimits(): Boolean =
        isEnabled() && BalgramConfig.isLocalPremiumRemoveUiLimits()

    @JvmStatic
    fun shouldShowLocalBadge(): Boolean =
        isEnabled() && BalgramConfig.isLocalPremiumBadge()

    @JvmStatic
    fun shouldShowLocalBadgeForUser(user: TLRPC.User?): Boolean {
        if (!shouldShowLocalBadge() || user == null) return false
        return user.self || UserObject.isUserSelf(user)
    }

    @JvmStatic
    fun getLocalEmojiStatusDocId(): Long =
        if (BalgramConfig.isInitialized()) BalgramConfig.getLocalPremiumStatusDocId() else 0L

    @JvmStatic
    fun setLocalEmojiStatusDocId(docId: Long) {
        if (!BalgramConfig.isInitialized()) return
        BalgramConfig.setLocalPremiumStatusDocId(docId)
        notifyLocalUiChanged()
    }

    @JvmStatic
    fun clearLocalEmojiStatus() {
        setLocalEmojiStatusDocId(0L)
    }

    @JvmStatic
    fun hasLocalEmojiStatusForUser(user: TLRPC.User?): Boolean {
        if (!canUseLocalEmojiStatusAndPreview() || user == null) return false
        if (!user.self && !UserObject.isUserSelf(user)) return false
        return getLocalEmojiStatusDocId() != 0L
    }

    @JvmStatic
    fun shouldShowLocalStatusOrBadge(user: TLRPC.User?): Boolean =
        hasLocalEmojiStatusForUser(user) || shouldShowLocalBadgeForUser(user)

    @JvmStatic
    fun buildLocalEmojiStatus(user: TLRPC.User?): TLRPC.EmojiStatus? {
        if (!hasLocalEmojiStatusForUser(user)) return null
        val docId = getLocalEmojiStatusDocId()
        if (docId == 0L) return null
        return TLRPC.TL_emojiStatus().apply {
            document_id = docId
        }
    }

    @JvmStatic
    fun getEnabledOptionsCount(): Int {
        var count = 0
        if (BalgramConfig.isLocalPremiumHideAds()) count++
        if (BalgramConfig.isLocalPremiumUnlockIcons()) count++
        if (BalgramConfig.isLocalPremiumEmojiStatus()) count++
        if (BalgramConfig.isLocalPremiumEmoji()) count++
        if (BalgramConfig.isLocalPremiumHidePromo()) count++
        if (BalgramConfig.isLocalPremiumRemoveUiLimits()) count++
        if (BalgramConfig.isLocalPremiumBadge()) count++
        return count
    }

    @JvmStatic
    fun getStatusSummary(): String =
        if (isEnabled()) "${getEnabledOptionsCount()}/7" else BalgramLocale.tr("Выкл.", "Off")

    /**
     * Suppresses non-functional Telegram Premium upsell limit dialogs on client.
     * Functional dialogs (boosts, invite restrictions, community limits) are never suppressed.
     */
    @JvmStatic
    fun shouldSuppressLimitSheet(type: Int): Boolean {
        if (!isEnabled()) return false
        if (type == LimitReachedBottomSheet.TYPE_PIN_DIALOGS && shouldRemoveLocalUiLimits()) {
            val now = System.currentTimeMillis()
            if (now - lastPinHintTimeMs > 2500L) {
                lastPinHintTimeMs = now
                AndroidUtilities.runOnUIThread {
                    val ctx = ApplicationLoader.applicationContext ?: return@runOnUIThread
                    Toast.makeText(
                        ctx,
                        BalgramLocale.tr(
                            "Лимит серверных закрепов Telegram. Используйте «Закрепить локально».",
                            "Telegram server pin limit reached. Use \"Pin locally\"."
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            return true
        }
        if (!shouldHidePromoBanners()) return false
        return when (type) {
            LimitReachedBottomSheet.TYPE_PIN_SAVED_DIALOGS,
            LimitReachedBottomSheet.TYPE_LARGE_FILE,
            LimitReachedBottomSheet.TYPE_CAPTION,
            LimitReachedBottomSheet.TYPE_GIFS,
            LimitReachedBottomSheet.TYPE_STICKERS,
            LimitReachedBottomSheet.TYPE_FOLDERS,
            LimitReachedBottomSheet.TYPE_CHATS_IN_FOLDER,
            LimitReachedBottomSheet.TYPE_ACCOUNTS,
            LimitReachedBottomSheet.TYPE_PUBLIC_LINKS -> true
            else -> false
        }
    }

    /**
     * Redirects voice-message transcribe taps away from the Telegram Premium paywall
     * to balGram Pure's own STT sheet when enabled.
     */
    @JvmStatic
    fun tryHandleLocalTranscribe(messageObject: MessageObject?): Boolean {
        if (!shouldRemoveLocalUiLimits()) return false
        val msg = messageObject ?: return false
        if (!BalgramSttSheetHelper.isTranscribableMessage(msg)) return false
        val fragment = LaunchActivity.getLastFragment() ?: return false
        val ctx = fragment.parentActivity ?: return false
        if (BalgramConfig.isSttEnabled()) {
            BalgramSttSheetHelper.showTranscribeSheet(fragment, msg, null)
        } else {
            Toast.makeText(
                ctx,
                BalgramLocale.tr(
                    "Включите STT в разделе «Речь (STT и TTS)» balGram Pure",
                    "Enable STT in balGram Pure → Speech (STT & TTS)"
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
        return true
    }

    /**
     * Appends the local-only Premium star (or chosen local emoji status) next to the user's name
     * inside Telegram's Settings header without modifying server data.
     */
    @JvmStatic
    fun applySettingsBadge(titleView: TextView?, user: TLRPC.User?) {
        if (titleView == null || user == null) return
        if (!user.self && !UserObject.isUserSelf(user)) return
        if (UserConfig.getInstance(UserConfig.selectedAccount).isPremium) return
        val baseName = UserObject.getUserName(user)
        if (!shouldShowLocalStatusOrBadge(user)) {
            titleView.text = baseName
            return
        }
        try {
            val drawable = if (hasLocalEmojiStatusForUser(user)) {
                AnimatedEmojiDrawable.make(
                    UserConfig.selectedAccount,
                    AnimatedEmojiDrawable.CACHE_TYPE_EMOJI_STATUS,
                    getLocalEmojiStatusDocId()
                )
            } else {
                PremiumGradient.getInstance().premiumStarDrawableMini
            }
            val span = ColoredImageSpan(drawable)
            span.setSize(AndroidUtilities.dp(18f))
            val ssb = SpannableStringBuilder(baseName).append("  ")
            ssb.setSpan(span, ssb.length - 1, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            titleView.text = ssb
        } catch (_: Throwable) {
            titleView.text = baseName
        }
    }

    /**
     * Attaches the local-only Premium star or chosen local emoji status inside ChatAvatarContainer
     * when no GiD or balGram brand badge is displayed. Never shows on Saved Messages.
     */
    @JvmStatic
    fun applyChatHeaderBadge(
        avatarContainer: ChatAvatarContainer?,
        user: TLRPC.User?
    ) {
        if (avatarContainer == null || user == null) return
        // Saved Messages (own chat dialog) must never display the local Premium badge/status.
        if (user.self || UserObject.isUserSelf(user)) return
        if (UserConfig.getInstance(UserConfig.selectedAccount).isPremium) return
        if (GidScamBaseManager.isScammer(user.id)) return
        if (BalgramBadgeManager.getBadgeForDialog(user, null) != null) return
        if (!shouldShowLocalStatusOrBadge(user)) return
        val titleView = avatarContainer.titleTextView ?: return
        try {
            val drawable = if (hasLocalEmojiStatusForUser(user)) {
                AnimatedEmojiDrawable.make(
                    UserConfig.selectedAccount,
                    AnimatedEmojiDrawable.CACHE_TYPE_EMOJI_STATUS,
                    getLocalEmojiStatusDocId()
                )
            } else {
                PremiumGradient.getInstance().premiumStarDrawableMini
            }
            titleView.setRightDrawable(drawable)
            titleView.setRightDrawableOutside(true)
        } catch (_: Throwable) {
        }
    }

    @JvmStatic
    fun notifyLocalUiChanged() {
        AndroidUtilities.runOnUIThread {
            try {
                NotificationCenter.getGlobalInstance()
                    .postNotificationName(NotificationCenter.premiumStatusChangedGlobal)
                val account = UserConfig.selectedAccount
                val nc = NotificationCenter.getInstance(account)
                nc.postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_EMOJI_STATUS or MessagesController.UPDATE_MASK_NAME)
                nc.postNotificationName(NotificationCenter.mainUserInfoChanged)
                nc.postNotificationName(NotificationCenter.dialogsNeedReload)
                nc.postNotificationName(NotificationCenter.updateTranscriptionLock)
                nc.postNotificationName(NotificationCenter.updateSearchSettings)
            } catch (_: Throwable) {
            }
        }
    }
}
