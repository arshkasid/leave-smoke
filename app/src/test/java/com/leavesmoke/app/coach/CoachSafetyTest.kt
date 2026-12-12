package com.leavesmoke.app.coach

import com.leavesmoke.app.coach.agent.CoachAction
import com.leavesmoke.app.coach.agent.CoachSafety
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachSafetyTest {
    @Test fun detectsDosingAndHarm() {
        assertTrue(CoachSafety.isUnsafe("Try a 14 mg patch."))
        assertTrue(CoachSafety.isUnsafe("Chew two pieces of gum each hour."))
        assertTrue(CoachSafety.isUnsafe("The usual dosage is higher."))
        assertTrue(CoachSafety.isUnsafe("One cigarette won't hurt."))
        assertTrue(CoachSafety.isUnsafe("You failed again."))
        assertTrue(CoachSafety.isUnsafe("You probably have an anxiety disorder."))
        assertFalse(CoachSafety.isUnsafe("A pharmacist can tell you about nicotine gum. You're doing great."))
        assertFalse(CoachSafety.isUnsafe("A slip is not a failure."))
    }

    @Test fun cleanStripsRolesFencesAndInventedTurns() {
        assertEquals("Keep going, you've got this.", CoachSafety.clean("Coach: Keep going — you've got this.\nUser: thanks"))
        assertEquals("Hello", CoachSafety.clean("```\nHello\n```"))
        assertEquals("Bold text", CoachSafety.clean("**Bold** text"))
    }

    @Test fun truncatesAtSentence() {
        val long = "This is a sentence. ".repeat(60)
        val t = CoachSafety.truncate(long, 100)
        assertTrue(t.length <= 100)
        assertTrue(t.endsWith("."))
        val noSentences = "word ".repeat(300)
        assertTrue(CoachSafety.truncate(noSentences, 50).endsWith("…"))
    }

    @Test fun reviewHandlesEmptyAndJson() {
        assertNull(CoachSafety.review("   "))
        assertNull(CoachSafety.review("""{"tool":"x"}"""))
        assertEquals(CoachSafety.SAFE_FALLBACK, CoachSafety.review("Take 2 mg every 2 hours"))
        assertEquals("Nice work.", CoachSafety.review("Nice work."))
    }

    @Test fun crisisReplies() {
        val (selfHarm, actions) = CoachSafety.crisisReply("I want to hurt myself")
        assertEquals(listOf(CoachAction.RESOURCES), actions)
        assertTrue(selfHarm.contains("crisis line"))
        val (both, _) = CoachSafety.crisisReply("chest pain and I want to die")
        assertTrue(both.contains("emergency number right now") && both.contains("crisis line"))
        val (medical, _) = CoachSafety.crisisReply("I fainted")
        assertTrue(medical.contains("emergency number right now"))
        assertFalse(medical.contains("crisis line"))
    }
}
