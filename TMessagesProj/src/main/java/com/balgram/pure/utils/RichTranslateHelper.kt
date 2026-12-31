package com.balgram.pure.utils

import com.balgram.pure.config.BalgramConfig
import org.telegram.messenger.Utilities
import org.telegram.tgnet.TLRPC
import org.telegram.ui.Components.TranslateAlert2
import java.util.regex.Pattern

/**
 * Translates [TLRPC.TL_textWithEntities] via plain-text providers (e.g. Google Translate fallback)
 * while preserving [TLRPC.MessageEntity] formatting spans:
 * - Atomic non-translatable entities (`code`, `pre`, `url`, `email`, `mention`, `hashtag`, `cashtag`,
 *   `bot_command`, `phone`, `bank_card`, `ton_address`) stay verbatim.
 * - Wrapping entities (`bold`, `italic`, `underline`, `strike`, `spoiler`, `blockquote`, `text_url`,
 *   `mention_name`, `custom_emoji`) stay attached to the translated segment ranges.
 */
object RichTranslateHelper {

    private val TOKEN_PATTERN = Pattern.compile(
        "\\[\\s*\\[\\s*(?:(@)\\s*(\\d+)|(/)\\s*(\\d+)|(\\d+))\\s*\\]\\s*\\]"
    )

    private data class AtomicSlot(
        val originalText: String,
        val entity: TLRPC.MessageEntity,
        val nestedFormatting: List<NestedEntity>
    )

    private data class NestedEntity(
        val relOffset: Int,
        val length: Int,
        val entity: TLRPC.MessageEntity
    )

    private data class Marker(
        val pos: Int,
        val isClose: Boolean,
        val id: Int,
        val priority: Int
    )

    @JvmStatic
    fun translateWithEntities(
        source: TLRPC.TL_textWithEntities?,
        fromLng: String?,
        toLng: String,
        done: Utilities.Callback2<TLRPC.TL_textWithEntities?, Boolean>
    ) {
        if (source == null || source.text.isNullOrEmpty()) {
            done.run(null, false)
            return
        }
        val keepFormatting = !BalgramConfig.isInitialized() || BalgramConfig.isTranslateKeepFormatting()
        val entities = source.entities
        if (!keepFormatting || entities.isNullOrEmpty()) {
            TranslateAlert2.alternativeTranslate(source.text, fromLng, toLng) { res, rateLimit ->
                if (res != null) {
                    val out = TLRPC.TL_textWithEntities().apply { text = res }
                    done.run(out, false)
                } else {
                    done.run(null, rateLimit)
                }
            }
            return
        }

        val text = source.text
        val len = text.length

        // Filter & clamp valid entities
        val valid = entities.mapNotNull { e ->
            if (e == null || e.length <= 0 || e.offset < 0 || e.offset >= len) null
            else {
                val end = (e.offset + e.length).coerceAtMost(len)
                if (end <= e.offset) null else cloneEntity(e, e.offset, end - e.offset)
            }
        }
        if (valid.isEmpty()) {
            TranslateAlert2.alternativeTranslate(text, fromLng, toLng) { res, rateLimit ->
                done.run(if (res != null) TLRPC.TL_textWithEntities().apply { this.text = res } else null, rateLimit)
            }
            return
        }

        // Split into non-overlapping atomic spans and wrapping formatting spans
        val rawAtomics = valid.filter { isAtomicEntity(it) }
            .sortedWith(compareBy<TLRPC.MessageEntity> { it.offset }.thenByDescending { it.length })
        val atomics = ArrayList<TLRPC.MessageEntity>()
        var lastAtomicEnd = -1
        for (a in rawAtomics) {
            if (a.offset >= lastAtomicEnd) {
                atomics.add(a)
                lastAtomicEnd = a.offset + a.length
            }
        }

        val formattings = valid.filter { isFormattingEntity(it) }

        val atomicSlots = ArrayList<AtomicSlot>(atomics.size)
        val atomicCovered = BooleanArray(formattings.size)
        for (a in atomics) {
            val aStart = a.offset
            val aEnd = a.offset + a.length
            val nested = ArrayList<NestedEntity>()
            formattings.forEachIndexed { idx, f ->
                val fStart = f.offset
                val fEnd = f.offset + f.length
                if (fStart >= aStart && fEnd <= aEnd) {
                    atomicCovered[idx] = true
                    nested.add(NestedEntity(fStart - aStart, f.length, f))
                }
            }
            atomicSlots.add(
                AtomicSlot(
                    originalText = text.substring(aStart, aEnd),
                    entity = a,
                    nestedFormatting = nested
                )
            )
        }

        val outerFormattings = ArrayList<TLRPC.MessageEntity>()
        formattings.forEachIndexed { idx, f ->
            if (!atomicCovered[idx]) outerFormattings.add(f)
        }

        // Build markers strictly outside atomic intervals
        val markers = ArrayList<Marker>(outerFormattings.size * 2)
        outerFormattings.forEachIndexed { id, f ->
            val start = snapOutsideAtomics(f.offset, atomics, snapToStart = true)
            val end = snapOutsideAtomics(f.offset + f.length, atomics, snapToStart = false)
            if (end > start) {
                markers.add(Marker(start, false, id, f.length))
                markers.add(Marker(end, true, id, -f.length))
            }
        }
        markers.sortWith(
            compareBy<Marker> { it.pos }
                .thenBy { if (it.isClose) 0 else 1 }
                .thenByDescending { it.priority }
        )

        val encoded = StringBuilder(text.length + (atomics.size + outerFormattings.size) * 8)
        var cursor = 0
        var atomicIdx = 0
        var markerIdx = 0

        fun emitMarkersAt(position: Int) {
            while (markerIdx < markers.size && markers[markerIdx].pos == position) {
                val m = markers[markerIdx++]
                if (m.isClose) {
                    encoded.append("[[/").append(m.id).append("]]")
                } else {
                    encoded.append("[[").append(m.id).append("]]")
                }
            }
        }

        while (cursor <= len) {
            emitMarkersAt(cursor)
            if (cursor == len) break
            if (atomicIdx < atomics.size && atomics[atomicIdx].offset == cursor) {
                val a = atomics[atomicIdx]
                encoded.append("[[@").append(atomicIdx).append("]]")
                cursor = a.offset + a.length
                atomicIdx++
            } else {
                val nextAtomic = if (atomicIdx < atomics.size) atomics[atomicIdx].offset else len
                val nextMarker = if (markerIdx < markers.size) markers[markerIdx].pos else len
                val nextStop = minOf(nextAtomic, nextMarker, len)
                if (nextStop > cursor) {
                    encoded.append(text, cursor, nextStop)
                    cursor = nextStop
                } else {
                    encoded.append(text[cursor])
                    cursor++
                }
            }
        }

        // Send single context-preserving request with tags
        TranslateAlert2.alternativeTranslate(encoded.toString(), fromLng, toLng) { translatedRaw, rateLimit ->
            if (translatedRaw == null) {
                done.run(null, rateLimit)
                return@alternativeTranslate
            }

            val decoded = decode(translatedRaw, atomicSlots, outerFormattings)
            if (decoded == null) {
                // Translator dropped too many atomic tokens -> safe plain fallback so nothing is lost
                TranslateAlert2.alternativeTranslate(text, fromLng, toLng) { plain, rl2 ->
                    done.run(if (plain != null) TLRPC.TL_textWithEntities().apply { this.text = plain } else null, rl2)
                }
            } else {
                done.run(decoded, false)
            }
        }
    }

    private fun decode(
        translated: String,
        atomicSlots: List<AtomicSlot>,
        outerFormattings: List<TLRPC.MessageEntity>
    ): TLRPC.TL_textWithEntities? {
        val sb = StringBuilder(translated.length)
        val outEntities = ArrayList<TLRPC.MessageEntity>()
        val openStarts = HashMap<Int, Int>()
        val restoredAtomics = BooleanArray(atomicSlots.size)

        val matcher = TOKEN_PATTERN.matcher(translated)
        var lastEnd = 0
        while (matcher.find()) {
            if (matcher.start() > lastEnd) {
                sb.append(translated, lastEnd, matcher.start())
            }
            lastEnd = matcher.end()

            val isAtomic = matcher.group(1) != null
            val isClose = matcher.group(3) != null
            val id = (matcher.group(2) ?: matcher.group(4) ?: matcher.group(5))?.toIntOrNull() ?: continue

            when {
                isAtomic -> {
                    if (id in atomicSlots.indices && !restoredAtomics[id]) {
                        restoredAtomics[id] = true
                        val slot = atomicSlots[id]
                        val start = sb.length
                        sb.append(slot.originalText)
                        val entityLen = slot.originalText.length
                        if (entityLen > 0) {
                            outEntities.add(cloneEntity(slot.entity, start, entityLen))
                            for (n in slot.nestedFormatting) {
                                outEntities.add(cloneEntity(n.entity, start + n.relOffset, n.length))
                            }
                        }
                    }
                }
                isClose -> {
                    val start = openStarts.remove(id)
                    if (start != null && id in outerFormattings.indices && sb.length > start) {
                        outEntities.add(cloneEntity(outerFormattings[id], start, sb.length - start))
                    }
                }
                else -> {
                    if (id in outerFormattings.indices && !openStarts.containsKey(id)) {
                        openStarts[id] = sb.length
                    }
                }
            }
        }
        if (lastEnd < translated.length) {
            sb.append(translated, lastEnd, translated.length)
        }

        // Close any formatting tag whose closer was dropped by the translator
        for ((id, start) in openStarts) {
            if (id in outerFormattings.indices && sb.length > start) {
                outEntities.add(cloneEntity(outerFormattings[id], start, sb.length - start))
            }
        }

        // If any atomic placeholder (code / URL / mention) was completely dropped, fail back cleanly
        if (atomicSlots.isNotEmpty() && restoredAtomics.count { !it } > 0) {
            return null
        }

        // Trim whitespace safely while adjusting entity offsets
        val rawStr = sb.toString()
        val trimStart = rawStr.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
        val trimEnd = (rawStr.indexOfLast { !it.isWhitespace() } + 1).coerceAtLeast(trimStart)
        val finalStr = if (rawStr.isBlank()) "" else rawStr.substring(trimStart, trimEnd)

        val adjusted = ArrayList<TLRPC.MessageEntity>(outEntities.size)
        for (e in outEntities) {
            val s = (e.offset - trimStart).coerceAtLeast(0)
            val end = (e.offset + e.length - trimStart).coerceAtMost(finalStr.length)
            if (end > s) {
                e.offset = s
                e.length = end - s
                adjusted.add(e)
            }
        }
        adjusted.sortWith(compareBy<TLRPC.MessageEntity> { it.offset }.thenByDescending { it.length })

        return TLRPC.TL_textWithEntities().apply {
            text = finalStr
            entities = adjusted
        }
    }

    private fun snapOutsideAtomics(pos: Int, atomics: List<TLRPC.MessageEntity>, snapToStart: Boolean): Int {
        for (a in atomics) {
            val aStart = a.offset
            val aEnd = a.offset + a.length
            if (pos > aStart && pos < aEnd) {
                return if (snapToStart) aStart else aEnd
            }
        }
        return pos
    }

    private fun isAtomicEntity(e: TLRPC.MessageEntity): Boolean =
        e is TLRPC.TL_messageEntityCode ||
            e is TLRPC.TL_messageEntityPre ||
            e is TLRPC.TL_messageEntityUrl ||
            e is TLRPC.TL_messageEntityEmail ||
            e is TLRPC.TL_messageEntityMention ||
            e is TLRPC.TL_messageEntityHashtag ||
            e is TLRPC.TL_messageEntityCashtag ||
            e is TLRPC.TL_messageEntityBotCommand ||
            e is TLRPC.TL_messageEntityPhone ||
            e is TLRPC.TL_messageEntityBankCard ||
            e is TLRPC.TL_messageEntityTonAddress

    private fun isFormattingEntity(e: TLRPC.MessageEntity): Boolean =
        e is TLRPC.TL_messageEntityBold ||
            e is TLRPC.TL_messageEntityItalic ||
            e is TLRPC.TL_messageEntityUnderline ||
            e is TLRPC.TL_messageEntityStrike ||
            e is TLRPC.TL_messageEntitySpoiler ||
            e is TLRPC.TL_messageEntityBlockquote ||
            e is TLRPC.TL_messageEntityTextUrl ||
            e is TLRPC.TL_messageEntityMentionName ||
            e is TLRPC.TL_inputMessageEntityMentionName ||
            e is TLRPC.TL_messageEntityCustomEmoji

    private fun cloneEntity(src: TLRPC.MessageEntity, newOffset: Int, newLength: Int): TLRPC.MessageEntity {
        val copy: TLRPC.MessageEntity = when (src) {
            is TLRPC.TL_messageEntityBold -> TLRPC.TL_messageEntityBold()
            is TLRPC.TL_messageEntityItalic -> TLRPC.TL_messageEntityItalic()
            is TLRPC.TL_messageEntityUnderline -> TLRPC.TL_messageEntityUnderline()
            is TLRPC.TL_messageEntityStrike -> TLRPC.TL_messageEntityStrike()
            is TLRPC.TL_messageEntitySpoiler -> TLRPC.TL_messageEntitySpoiler()
            is TLRPC.TL_messageEntityCode -> TLRPC.TL_messageEntityCode()
            is TLRPC.TL_messageEntityPre -> TLRPC.TL_messageEntityPre().also { it.language = src.language }
            is TLRPC.TL_messageEntityBlockquote -> TLRPC.TL_messageEntityBlockquote().also { it.collapsed = src.collapsed }
            is TLRPC.TL_messageEntityTextUrl -> TLRPC.TL_messageEntityTextUrl().also { it.url = src.url }
            is TLRPC.TL_messageEntityUrl -> TLRPC.TL_messageEntityUrl()
            is TLRPC.TL_messageEntityEmail -> TLRPC.TL_messageEntityEmail()
            is TLRPC.TL_messageEntityMention -> TLRPC.TL_messageEntityMention()
            is TLRPC.TL_messageEntityMentionName -> TLRPC.TL_messageEntityMentionName().also { it.user_id = src.user_id }
            is TLRPC.TL_inputMessageEntityMentionName -> TLRPC.TL_inputMessageEntityMentionName().also { it.user_id = src.user_id }
            is TLRPC.TL_messageEntityHashtag -> TLRPC.TL_messageEntityHashtag()
            is TLRPC.TL_messageEntityCashtag -> TLRPC.TL_messageEntityCashtag()
            is TLRPC.TL_messageEntityBotCommand -> TLRPC.TL_messageEntityBotCommand()
            is TLRPC.TL_messageEntityPhone -> TLRPC.TL_messageEntityPhone()
            is TLRPC.TL_messageEntityBankCard -> TLRPC.TL_messageEntityBankCard()
            is TLRPC.TL_messageEntityTonAddress -> TLRPC.TL_messageEntityTonAddress()
            is TLRPC.TL_messageEntityCustomEmoji -> TLRPC.TL_messageEntityCustomEmoji().also { it.document_id = src.document_id }
            else -> src
        }
        copy.offset = newOffset
        copy.length = newLength
        return copy
    }
}
