package com.leavesmoke.app.coach

import com.leavesmoke.app.coach.agent.ToolCallParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolCallParserTest {
    @Test fun parsesPlainJson() {
        val c = ToolCallParser.parse("""{"tool":"get_stats","args":{}}""")!!
        assertEquals("get_stats", c.name)
        assertEquals(0, c.args.size)
    }

    @Test fun parsesInsideCodeFenceWithText() {
        val c = ToolCallParser.parse("Sure! Let me check.\n```json\n{\"tool\": \"search_journal\", \"args\": {\"query\": \"work {stress}\"}}\n```")!!
        assertEquals("search_journal", c.name)
        assertEquals("work {stress}", c.string("query"))
    }

    @Test fun nestedArgsAndNumbersAsStrings() {
        val c = ToolCallParser.parse("""{"tool":"schedule_checkin","args":{"minutes":"45 minutes"}}""")!!
        assertEquals(45, c.int("minutes"))
        val d = ToolCallParser.parse("""{"tool":"log_craving","args":{"intensity":4.0,"trigger":"coffee"}}""")!!
        assertEquals(4, d.int("intensity"))
        assertEquals("coffee", d.string("trigger"))
    }

    @Test fun acceptsAlternateKeysAndCase() {
        val c = ToolCallParser.parse("""{"name":"Get-Stats","arguments":"{\"x\":1}"}""")!!
        assertEquals("get_stats", c.name)
        assertEquals(1, c.int("x"))
    }

    @Test fun singleQuotesAreTolerated() {
        val c = ToolCallParser.parse("{'tool':'get_reason','args':{}}")!!
        assertEquals("get_reason", c.name)
    }

    @Test fun skipsNonToolObjectsAndFindsLaterOne() {
        val c = ToolCallParser.parse("""Here {"note":"x"} then {"tool":"open_journal"}""")!!
        assertEquals("open_journal", c.name)
    }

    @Test fun plainTextIsNotAToolCall() {
        assertNull(ToolCallParser.parse("You're doing great! Keep going."))
        assertNull(ToolCallParser.parse("Use {braces} carefully"))
        assertNull(ToolCallParser.parse("""{"tool": "get_stats" """))
    }

    @Test fun extractFirstObjectHandlesBracesInStrings() {
        assertEquals("""{"a":"}{"}""", ToolCallParser.extractFirstJsonObject("""x {"a":"}{"} y"""))
    }
}
