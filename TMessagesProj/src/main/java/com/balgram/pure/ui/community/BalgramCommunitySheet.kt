package com.balgram.pure.ui.community

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.balgram.pure.about.BalgramSupportConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.MessagesController
import org.telegram.messenger.R
import org.telegram.messenger.browser.Browser
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.BottomSheet
import org.telegram.ui.Components.LayoutHelper

/**
 * Fallback Pure-styled community bottom sheet shown when the official channel
 * has no linked native Telegram Community yet or the device is offline.
 */
object BalgramCommunitySheet {

    @JvmStatic
    fun show(fragment: BaseFragment, account: Int) {
        val context = fragment.parentActivity ?: return
        val cardBg = BalgramSettingsUi.cardBackgroundColor()
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()
        val accent = BalgramSettingsUi.accentColor()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cardBg)
            setPadding(
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(20f),
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(18f)
            )
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(AndroidUtilities.dp(2f), 0, AndroidUtilities.dp(2f), AndroidUtilities.dp(14f))
        }
        val iconFrame = FrameLayout(context).apply {
            clipToOutline = true
            background = PureDrawableFactory.createRoundedRect(0xFF0E7C5B.toInt(), 14f)
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.ic_launcher_balgram_pure)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                },
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat())
            )
        }
        header.addView(iconFrame, LinearLayout.LayoutParams(AndroidUtilities.dp(46f), AndroidUtilities.dp(46f)).apply {
            rightMargin = AndroidUtilities.dp(12f)
        })
        val titleCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(context).apply {
            text = BalgramLocale.tr("Сообщество balGram Pure", "balGram Pure Community")
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
            typeface = AndroidUtilities.bold()
            setTextColor(textPrimary)
        })
        titleCol.addView(TextView(context).apply {
            text = BalgramLocale.tr("Канал, релизы, форум и боты", "Channel, releases, forum & bots")
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(textSecondary)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(2f)
        })
        header.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(header)

        val linksCard = BalgramSettingsUi.createCard(context)
        val sheetRef = arrayOfNulls<BottomSheet>(1)

        linksCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Официальный канал", "Official Channel"),
                value = "@${BalgramSupportConfig.OFFICIAL_CHANNEL_USERNAME}",
                valueColor = accent,
                iconRes = R.drawable.msg_channel,
                iconTint = accent,
                showDivider = true
            ) {
                sheetRef[0]?.dismiss()
                openTelegramUsername(
                    fragment,
                    account,
                    BalgramSupportConfig.OFFICIAL_CHANNEL_USERNAME,
                    BalgramSupportConfig.OFFICIAL_CHANNEL_URL
                )
            }
        )
        linksCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Релизы", "Releases"),
                value = "@${BalgramSupportConfig.RELEASES_CHANNEL_USERNAME}",
                valueColor = accent,
                iconRes = R.drawable.msg_download,
                iconTint = accent,
                showDivider = true
            ) {
                sheetRef[0]?.dismiss()
                openTelegramUsername(
                    fragment,
                    account,
                    BalgramSupportConfig.RELEASES_CHANNEL_USERNAME,
                    BalgramSupportConfig.RELEASES_CHANNEL_URL
                )
            }
        )
        linksCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Форум", "Forum"),
                value = "@${BalgramSupportConfig.OFFICIAL_COMMUNITY_CHAT_USERNAME}",
                valueColor = accent,
                iconRes = R.drawable.msg_discussion,
                iconTint = accent,
                showDivider = true
            ) {
                sheetRef[0]?.dismiss()
                openTelegramUsername(
                    fragment,
                    account,
                    BalgramSupportConfig.OFFICIAL_COMMUNITY_CHAT_USERNAME,
                    BalgramSupportConfig.OFFICIAL_COMMUNITY_CHAT_URL
                )
            }
        )
        linksCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Поддержка", "Support"),
                value = "@${BalgramSupportConfig.BADGE_BOT_USERNAME}",
                valueColor = accent,
                iconRes = R.drawable.msg_message,
                iconTint = accent,
                showDivider = true
            ) {
                sheetRef[0]?.dismiss()
                openTelegramUsername(
                    fragment,
                    account,
                    BalgramSupportConfig.BADGE_BOT_USERNAME,
                    BalgramSupportConfig.BADGE_BOT_URL
                )
            }
        )
        linksCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Профиль клиента", "Client Profile"),
                value = "@${BalgramSupportConfig.CLIENT_PROFILE_BOT_USERNAME}",
                valueColor = accent,
                iconRes = R.drawable.msg_bot,
                iconTint = accent,
                showDivider = false
            ) {
                sheetRef[0]?.dismiss()
                openTelegramUsername(
                    fragment,
                    account,
                    BalgramSupportConfig.CLIENT_PROFILE_BOT_USERNAME,
                    BalgramSupportConfig.CLIENT_PROFILE_BOT_URL
                )
            }
        )
        root.addView(linksCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        val closeBtn = BalgramSettingsUi.createPrimaryButton(
            context = context,
            label = BalgramLocale.tr("Закрыть", "Close"),
            bgColor = accent,
            fgColor = BalgramSettingsUi.onAccentColor(accent)
        ) { sheetRef[0]?.dismiss() }
        root.addView(closeBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(14f)
        })

        val sheet = BottomSheet.Builder(context).setCustomView(root).create()
        sheetRef[0] = sheet
        fragment.showDialog(sheet)
    }

    private fun openTelegramUsername(
        fragment: BaseFragment,
        account: Int,
        username: String,
        fallbackUrl: String
    ) {
        try {
            MessagesController.getInstance(account).openByUserName(username, fragment, 1)
        } catch (_: Throwable) {
            fragment.parentActivity?.let { Browser.openUrl(it, fallbackUrl) }
        }
    }

    private fun openExternalUrl(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: Throwable) {
            Browser.openUrl(context, url)
        }
    }
}
