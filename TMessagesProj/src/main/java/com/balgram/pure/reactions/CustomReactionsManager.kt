package com.balgram.pure.reactions

import com.balgram.pure.config.BalgramConfig
import org.telegram.messenger.MediaDataController
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import org.telegram.ui.Components.ReactionsContainerLayout
import org.telegram.ui.Components.Reactions.ReactionsLayoutInBubble.VisibleReaction

/**
 * Manages user-defined custom quick reactions ordering, selection, and 2-row panel expansion.
 * Serialization format in [BalgramConfig.KEY_CUSTOM_REACTIONS_LIST]:
 * - standard emoji: raw emoticon string (e.g. `👍`)
 * - custom emoji: `doc:<documentId>`
 * Tokens are comma-separated (with escaping guard for empty tokens).
 */
object CustomReactionsManager {

    const val SINGLE_ROW_MAX = 7
    const val TWO_ROWS_MAX = 14
    private const val DOC_PREFIX = "doc:"
    private const val TOKEN_SEP = "\u001F"

    @JvmStatic
    fun isTwoRowsEnabled(): Boolean =
        BalgramConfig.isInitialized() && BalgramConfig.isCustomReactionsTwoRows()

    @JvmStatic
    fun isAppendDefaultsEnabled(): Boolean =
        !BalgramConfig.isInitialized() || BalgramConfig.isCustomReactionsAppendDefaults()

    @JvmStatic
    fun getMaxVisibleReactions(type: Int): Int {
        if (type != ReactionsContainerLayout.TYPE_DEFAULT) return SINGLE_ROW_MAX
        return if (isTwoRowsEnabled()) TWO_ROWS_MAX else SINGLE_ROW_MAX
    }

    @JvmStatic
    fun shouldUseTwoRowsLayout(type: Int, itemCount: Int): Boolean {
        return type == ReactionsContainerLayout.TYPE_DEFAULT &&
            isTwoRowsEnabled() &&
            itemCount > SINGLE_ROW_MAX
    }

    @JvmStatic
    fun computePopupReactionsHeightDp(baseHeightDp: Int): Int {
        return if (isTwoRowsEnabled()) baseHeightDp + 38 else baseHeightDp
    }

    @JvmStatic
    fun serializeReaction(reaction: VisibleReaction): String {
        return if (reaction.documentId != 0L) {
            "$DOC_PREFIX${reaction.documentId}"
        } else {
            reaction.emojicon.orEmpty()
        }
    }

    @JvmStatic
    fun deserializeReaction(token: String): VisibleReaction? {
        val t = token.trim()
        if (t.isEmpty()) return null
        return if (t.startsWith(DOC_PREFIX)) {
            val id = t.substring(DOC_PREFIX.length).toLongOrNull() ?: return null
            if (id <= 0L) null else VisibleReaction.fromCustomEmoji(id)
        } else {
            VisibleReaction.fromEmojicon(t)
        }
    }

    @JvmStatic
    fun getSavedTokens(): List<String> {
        if (!BalgramConfig.isInitialized()) return emptyList()
        val raw = BalgramConfig.getCustomReactionsCsv()
        if (raw.isBlank()) return emptyList()
        val sep = if (raw.contains(TOKEN_SEP)) TOKEN_SEP else ","
        val seen = HashSet<String>()
        val result = ArrayList<String>()
        for (part in raw.split(sep)) {
            val token = part.trim()
            if (token.isNotEmpty() && seen.add(token)) {
                result.add(token)
            }
        }
        return result
    }

    @JvmStatic
    fun setSavedTokens(tokens: List<String>) {
        val seen = HashSet<String>()
        val cleaned = ArrayList<String>(tokens.size)
        for (t in tokens) {
            val norm = t.trim()
            if (norm.isNotEmpty() && seen.add(norm)) {
                cleaned.add(norm)
            }
        }
        BalgramConfig.setCustomReactionsCsv(cleaned.joinToString(TOKEN_SEP))
    }

    @JvmStatic
    fun hasCustomSet(): Boolean = getSavedTokens().isNotEmpty()

    @JvmStatic
    fun getSavedReactions(): List<VisibleReaction> {
        val out = ArrayList<VisibleReaction>()
        for (token in getSavedTokens()) {
            val r = deserializeReaction(token)
            if (r != null) out.add(r)
        }
        return out
    }

    /**
     * Collects standard and custom reactions available to pick in [CustomReactionsSettingsActivity].
     */
    @JvmStatic
    fun getAvailableReactionsForPicker(currentAccount: Int): List<VisibleReaction> {
        val out = ArrayList<VisibleReaction>()
        val seen = HashSet<Long>()
        val mdc = MediaDataController.getInstance(currentAccount)

        val enabled = mdc.enabledReactionsList
        for (i in 0 until enabled.size) {
            val vr = VisibleReaction.fromEmojicon(enabled[i])
            if (vr != null && seen.add(vr.hash)) {
                out.add(vr)
            }
        }

        val isPremium = UserConfig.getInstance(currentAccount).isPremium
        if (isPremium) {
            val recent = mdc.recentReactions
            for (i in 0 until recent.size) {
                val r = recent[i]
                if (r is TLRPC.TL_reactionCustomEmoji) {
                    val vr = VisibleReaction.fromTL(r)
                    if (vr != null && seen.add(vr.hash)) {
                        out.add(vr)
                    }
                }
            }
            val top = mdc.topReactions
            for (i in 0 until top.size) {
                val r = top[i]
                if (r is TLRPC.TL_reactionCustomEmoji) {
                    val vr = VisibleReaction.fromTL(r)
                    if (vr != null && seen.add(vr.hash)) {
                        out.add(vr)
                    }
                }
            }
        }
        return out
    }

    /**
     * Applies user's custom reaction ordering/set to [visibleReactions] in-place for `TYPE_DEFAULT` panels.
     */
    @JvmStatic
    fun applyToVisibleReactions(
        currentAccount: Int,
        type: Int,
        visibleReactions: MutableList<VisibleReaction>,
        allReactionsAvailable: Boolean
    ) {
        if (type != ReactionsContainerLayout.TYPE_DEFAULT) return
        if (!BalgramConfig.isInitialized()) return
        val custom = getSavedReactions()
        if (custom.isEmpty()) return

        // Preserve any paid star reaction at the head if Telegram added it
        val starReactions = ArrayList<VisibleReaction>()
        val allowedSet = HashSet<Long>()
        val stockCopy = ArrayList<VisibleReaction>(visibleReactions.size)
        for (r in visibleReactions) {
            if (r.isStar) {
                starReactions.add(r)
            } else {
                stockCopy.add(r)
                allowedSet.add(r.hash)
            }
        }

        val isPremium = UserConfig.getInstance(currentAccount).isPremium
        val result = ArrayList<VisibleReaction>(custom.size + stockCopy.size + starReactions.size)
        val addedHashes = HashSet<Long>()

        for (s in starReactions) {
            if (addedHashes.add(s.hash)) result.add(s)
        }

        for (r in custom) {
            if (r.documentId != 0L && !isPremium && !allReactionsAvailable) continue
            if (!allReactionsAvailable && !allowedSet.contains(r.hash)) continue
            if (addedHashes.add(r.hash)) {
                result.add(r)
            }
        }

        // If append defaults is enabled OR filtering left nothing (e.g. restricted channel), append stock reactions
        val hasAnyNonStarCustom = result.any { !it.isStar }
        if (isAppendDefaultsEnabled() || !hasAnyNonStarCustom) {
            for (r in stockCopy) {
                if (addedHashes.add(r.hash)) {
                    result.add(r)
                }
            }
        }

        visibleReactions.clear()
        visibleReactions.addAll(result)
    }
}
