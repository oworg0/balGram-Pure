package com.balgram.pure.data.filters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for [MessageFilterRule] compilation, safety, and defaults.
 *
 * NOTE: Full `MessageFiltersManager.matchMessage(...)` evaluation against Android/TLRPC
 * `MessageObject` instances and `org.json` serialization requires Robolectric or an
 * Android device (needs-device-verify).
 */
class MessageFiltersManagerTest {

    @Test
    fun keywordRuleDoesNotCompileAsRegex() {
        val rule = MessageFilterRule(
            id = "kw-1",
            type = MessageFilterRule.RuleType.KEYWORD,
            pattern = "promo",
            enabled = true
        )
        assertNull(rule.getCompiledPattern())
        assertTrue(rule.enabled)
    }

    @Test
    fun regexRuleCompilesCaseInsensitiveAndMatchesUnicode() {
        val rule = MessageFilterRule(
            id = "re-1",
            type = MessageFilterRule.RuleType.REGEX,
            pattern = "(реклама|promo|discount\\s+\\d+%)",
            enabled = true
        )
        val compiled = rule.getCompiledPattern()
        assertNotNull(compiled)
        assertTrue(compiled!!.matcher("РЕКЛАМА канала").find())
        assertTrue(compiled.matcher("Mega Discount 50% today").find())
        assertFalse(compiled.matcher("Ordinary friendly message").find())
    }

    @Test
    fun invalidRegexPatternReturnsNullSafely() {
        val rule = MessageFilterRule(
            id = "bad-re",
            type = MessageFilterRule.RuleType.REGEX,
            pattern = "[unclosed(group",
            enabled = true
        )
        assertNull(rule.getCompiledPattern())
        // Subsequent calls must return cached null without throwing.
        assertNull(rule.getCompiledPattern())
    }

    @Test
    fun blankPatternReturnsNullAndDefaultsAreSensible() {
        val rule = MessageFilterRule(
            id = "blank",
            type = MessageFilterRule.RuleType.REGEX,
            pattern = "   "
        )
        assertNull(rule.getCompiledPattern())
        assertTrue(rule.enabled)
        assertEquals("blank", rule.id)
    }

    @Test
    fun disabledRuleCopyPreservesPatternAndType() {
        val original = MessageFilterRule(
            id = "r-42",
            type = MessageFilterRule.RuleType.KEYWORD,
            pattern = "airdrop",
            enabled = true
        )
        val disabled = original.copy(enabled = false)
        assertFalse(disabled.enabled)
        assertEquals(original.id, disabled.id)
        assertEquals(original.pattern, disabled.pattern)
        assertEquals(original.type, disabled.type)
    }
}
