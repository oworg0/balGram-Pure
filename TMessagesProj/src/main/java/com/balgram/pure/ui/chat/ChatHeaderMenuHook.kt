package com.balgram.pure.ui.chat

import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.utils.BalgramChatUtils
import com.balgram.pure.utils.BalgramTweaksHelper
import org.telegram.messenger.R
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.ActionBarMenuItem

/**
 * Single-line hook target for adding custom balGram header menu sub-items in ChatActivity.
 */
object ChatHeaderMenuHook {

    @JvmStatic
    fun setupCustomItems(
        headerItem: ActionBarMenuItem?,
        aiSummaryId: Int,
        scrollToFirstId: Int,
        deleteAllMyMessagesId: Int,
        currentAccount: Int,
        dialogId: Long,
        currentChat: TLRPC.Chat?,
        currentUser: TLRPC.User?,
        isEncrypted: Boolean
    ) {
        if (headerItem == null) return
        headerItem.lazilyAddSubItem(aiSummaryId, R.drawable.input_ai_star, BalgramLocale.tr("ИИ-сводка", "AI summary"))
        headerItem.setSubItemShown(aiSummaryId, BalgramConfig.isAiEnabled())
        headerItem.lazilyAddSubItem(scrollToFirstId, R.drawable.msg_go_up, BalgramLocale.tr("К первому сообщению", "To first message"))
        headerItem.setSubItemShown(scrollToFirstId, BalgramTweaksHelper.shouldShowScrollToFirstButton())
        headerItem.lazilyAddSubItem(deleteAllMyMessagesId, R.drawable.msg_delete, BalgramLocale.tr("Удалить все мои сообщения", "Delete all my messages"))
        headerItem.setSubItemShown(deleteAllMyMessagesId, BalgramChatUtils.canDeleteAllMyMessages(currentAccount, dialogId, currentChat, currentUser, isEncrypted))
    }
}
