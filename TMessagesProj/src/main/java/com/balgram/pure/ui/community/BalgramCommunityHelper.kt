package com.balgram.pure.ui.community

import com.balgram.pure.about.BalgramSupportConfig
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ChatObject
import org.telegram.messenger.MessagesController
import org.telegram.tgnet.ConnectionsManager
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.community.CommunitySheet

/**
 * Resolves @balGramPure, loads its ChatFull, and opens the native Telegram Communities sheet
 * if a system community is linked to the channel. Falls back cleanly to [BalgramCommunitySheet].
 */
object BalgramCommunityHelper {

    @JvmStatic
    fun openCommunity(fragment: BaseFragment?, account: Int) {
        if (fragment == null) return
        val context = fragment.parentActivity ?: return
        val mc = MessagesController.getInstance(account)
        val username = BalgramSupportConfig.OFFICIAL_CHANNEL_USERNAME

        // Fast path: cached channel already has a known linked community chat
        val cachedObj = mc.getUserOrChat(username)
        if (cachedObj is TLRPC.Chat && cachedObj.linked_community_id != 0L) {
            val cachedCommunity = mc.getChat(cachedObj.linked_community_id)
            if (cachedCommunity != null) {
                mc.loadFullChat(cachedObj.linked_community_id, 0, false)
                showNativeCommunitySheet(fragment, cachedObj.linked_community_id)
                return
            }
        }

        val progress = AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER)
        val cancelled = booleanArrayOf(false)
        progress.setCanCancel(true)
        progress.setOnCancelListener { cancelled[0] = true }
        progress.showDelayed(250)

        fun dismissAndFallback() {
            AndroidUtilities.runOnUIThread {
                try {
                    progress.dismiss()
                } catch (_: Throwable) {
                }
                if (cancelled[0] || fragment.parentActivity == null) return@runOnUIThread
                BalgramCommunitySheet.show(fragment, account)
            }
        }

        fun fetchFullAndOpen(channel: TLRPC.Chat) {
            val req = TLRPC.TL_channels_getFullChannel().apply {
                this.channel = MessagesController.getInputChannel(channel)
            }
            ConnectionsManager.getInstance(account).sendRequest(req) { response, error ->
                AndroidUtilities.runOnUIThread {
                    if (cancelled[0] || fragment.parentActivity == null) {
                        try {
                            progress.dismiss()
                        } catch (_: Throwable) {
                        }
                        return@runOnUIThread
                    }
                    var communityId = channel.linked_community_id
                    if (error == null && response is TLRPC.TL_messages_chatFull) {
                        mc.putUsers(response.users, false)
                        mc.putChats(response.chats, false)
                        mc.getChat(channel.id)?.let { updated ->
                            if (updated.linked_community_id != 0L) {
                                communityId = updated.linked_community_id
                            }
                        }
                        if (communityId == 0L) {
                            response.chats.firstOrNull { ChatObject.isCommunity(it) }?.let {
                                communityId = it.id
                            }
                        }
                    }
                    try {
                        progress.dismiss()
                    } catch (_: Throwable) {
                    }
                    if (communityId != 0L && mc.getChat(communityId) != null) {
                        mc.loadFullChat(communityId, 0, false)
                        showNativeCommunitySheet(fragment, communityId)
                    } else {
                        BalgramCommunitySheet.show(fragment, account)
                    }
                }
            }
        }

        if (cachedObj is TLRPC.Chat && ChatObject.isChannel(cachedObj)) {
            fetchFullAndOpen(cachedObj)
            return
        }

        val resolveReq = TLRPC.TL_contacts_resolveUsername().apply {
            this.username = username
        }
        ConnectionsManager.getInstance(account).sendRequest(resolveReq) { response, error ->
            if (error != null || response !is TLRPC.TL_contacts_resolvedPeer) {
                dismissAndFallback()
                return@sendRequest
            }
            AndroidUtilities.runOnUIThread {
                if (cancelled[0] || fragment.parentActivity == null) {
                    try {
                        progress.dismiss()
                    } catch (_: Throwable) {
                    }
                    return@runOnUIThread
                }
                mc.putUsers(response.users, false)
                mc.putChats(response.chats, false)
                val channel = response.chats.firstOrNull {
                    it.id == response.peer?.channel_id
                } ?: response.chats.firstOrNull()
                if (channel == null || !ChatObject.isChannel(channel)) {
                    dismissAndFallback()
                    return@runOnUIThread
                }
                if (channel.linked_community_id != 0L && mc.getChat(channel.linked_community_id) != null) {
                    try {
                        progress.dismiss()
                    } catch (_: Throwable) {
                    }
                    mc.loadFullChat(channel.linked_community_id, 0, false)
                    showNativeCommunitySheet(fragment, channel.linked_community_id)
                } else {
                    fetchFullAndOpen(channel)
                }
            }
        }
    }

    private fun showNativeCommunitySheet(fragment: BaseFragment, communityId: Long) {
        try {
            fragment.showDialog(CommunitySheet(fragment, communityId))
        } catch (_: Throwable) {
            BalgramCommunitySheet.show(fragment, fragment.currentAccount)
        }
    }
}
