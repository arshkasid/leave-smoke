package com.leavesmoke.app.coach

import com.leavesmoke.app.coach.engine.CoachEngineSelector
import com.leavesmoke.app.coach.engine.EngineKind
import com.leavesmoke.app.coach.engine.EnginePreference
import com.leavesmoke.app.coach.engine.ModelFamily
import com.leavesmoke.app.coach.model.ModelFiles
import com.leavesmoke.app.coach.agent.CoachAction
import com.leavesmoke.app.coach.ui.CoachViewModel
import com.leavesmoke.app.data.db.CoachMessage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class EngineSelectionTest {
    @Test fun autoOrder() {
        assertEquals(EngineKind.GEMINI_NANO, CoachEngineSelector.choose(EnginePreference.AUTO, true, true))
        assertEquals(EngineKind.LOCAL_MODEL, CoachEngineSelector.choose(EnginePreference.AUTO, false, true))
        assertEquals(EngineKind.RULES, CoachEngineSelector.choose(EnginePreference.AUTO, false, false))
    }

    @Test fun explicitPreferencesFallBackToRules() {
        assertEquals(EngineKind.RULES, CoachEngineSelector.choose(EnginePreference.GEMINI_NANO, false, true))
        assertEquals(EngineKind.LOCAL_MODEL, CoachEngineSelector.choose(EnginePreference.LOCAL_MODEL, true, true))
        assertEquals(EngineKind.RULES, CoachEngineSelector.choose(EnginePreference.RULES, true, true))
        assertEquals(EnginePreference.AUTO, EnginePreference.from("bogus"))
    }

    @Test fun selectorUsesEngines() = runTest {
        val nano = ScriptedEngine(kind = EngineKind.GEMINI_NANO)
        val local = ScriptedEngine(kind = EngineKind.LOCAL_MODEL)
        val sel = CoachEngineSelector(nano, local).select("AUTO")
        assertEquals(EngineKind.GEMINI_NANO, sel.kind)
        assertNull(sel.note)
        val rules = CoachEngineSelector(nano, local).select("RULES")
        assertNull(rules.engine)
    }

    @Test fun modelFamilies() {
        assertEquals(ModelFamily.QWEN, ModelFamily.fromFileName("/x/Qwen2.5-0.5B-Instruct_q8.task"))
        assertEquals(ModelFamily.GEMMA, ModelFamily.fromFileName("gemma3-1b-it-int4.task"))
        assertEquals(ModelFamily.OTHER, ModelFamily.fromFileName("phi.task"))
        assertEquals("Hi", ModelFamily.QWEN.clean("Hi<|im_end|>"))
    }

    @Test fun fileNames() {
        assertEquals(
            "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            ModelFiles.fileNameFromUrl("https://huggingface.co/a/b/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task?download=true"),
        )
        assertEquals("my_model.task", ModelFiles.sanitizeFileName("my model"))
        assertEquals("model.task", ModelFiles.sanitizeFileName(null))
    }

    @Test fun chatItemsGroupActions() {
        val rows = listOf(
            CoachMessage(1, 1, "user", "hi"),
            CoachMessage(2, 2, "assistant", "hello"),
            CoachMessage(3, 2, "tool", CoachAction.SOS.encode(), CoachAction.TOOL_NAME),
            CoachMessage(4, 2, "tool", "garbage", CoachAction.TOOL_NAME),
            CoachMessage(5, 3, "user", "thanks"),
        )
        val items = CoachViewModel.toItems(rows)
        assertEquals(3, items.size)
        assertEquals(listOf(CoachAction.SOS), items[1].actions)
        assertNotNull(CoachAction.decode(CoachAction.JOURNAL.encode()))
    }
}
