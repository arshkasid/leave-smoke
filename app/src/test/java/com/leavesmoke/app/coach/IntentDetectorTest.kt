package com.leavesmoke.app.coach

import com.leavesmoke.app.coach.rules.CoachIntent
import com.leavesmoke.app.coach.rules.IntentDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentDetectorTest {
    private fun intent(s: String) = IntentDetector.detect(s).primary

    @Test fun suggestionChips() {
        assertEquals(CoachIntent.CRAVING_NOW, intent("I'm craving right now"))
        assertEquals(CoachIntent.STATS, intent("How am I doing?"))
        assertEquals(CoachIntent.COFFEE, intent("Why do I get cravings after coffee?"))
        assertEquals(CoachIntent.SLIPPED, intent("I slipped"))
    }

    @Test fun allIntents() {
        val cases = mapOf(
            "I really want a cigarette" to CoachIntent.CRAVING_NOW,
            "I'm about to buy a pack" to CoachIntent.CRAVING_NOW,
            "I resisted a craving after lunch!" to CoachIntent.CRAVING_BEATEN,
            "I didn't give in today" to CoachIntent.CRAVING_BEATEN,
            "I smoked two cigarettes last night" to CoachIntent.SLIPPED,
            "I relapsed" to CoachIntent.SLIPPED,
            "How many days is my streak?" to CoachIntent.STATS,
            "How much money have I saved?" to CoachIntent.MONEY,
            "Are my lungs healing?" to CoachIntent.HEALTH,
            "Why should I bother anymore" to CoachIntent.MOTIVATION,
            "Work is so stressful" to CoachIntent.STRESS,
            "I can't sleep at night" to CoachIntent.SLEEP,
            "I'm so bored" to CoachIntent.BOREDOM,
            "Going to a party with beer tonight" to CoachIntent.ALCOHOL,
            "My morning tea makes me want one" to CoachIntent.COFFEE,
            "I'm worried about weight gain" to CoachIntent.WEIGHT,
            "I have headaches and I'm so irritable" to CoachIntent.WITHDRAWAL,
            "Hello" to CoachIntent.GREETING,
            "Thanks, that helped" to CoachIntent.THANKS,
            "Can I use a patch while pregnant?" to CoachIntent.MEDICAL,
            "Check on me in 20 minutes" to CoachIntent.CHECKIN,
            "What are my biggest triggers?" to CoachIntent.PATTERNS,
            "What did I write about work?" to CoachIntent.JOURNAL,
            "purple elephant" to CoachIntent.UNKNOWN,
            "" to CoachIntent.UNKNOWN,
        )
        cases.forEach { (text, expected) -> assertEquals(text, expected, intent(text)) }
    }

    @Test fun greetingWithQuestionAnswersQuestion() {
        assertEquals(CoachIntent.CRAVING_NOW, intent("Hi, I really need a smoke"))
        assertEquals(CoachIntent.MONEY, intent("hey how much money did I save"))
    }

    @Test fun secondaryIntentsAreKept() {
        val d = IntentDetector.detect("I'm craving so bad and stressed about work")
        assertEquals(CoachIntent.CRAVING_NOW, d.primary)
        assertTrue(d.has(CoachIntent.STRESS))
    }

    @Test fun beatingCravingGate() {
        assertTrue(IntentDetector.mentionsBeatingCraving("I got through a craving"))
        assertTrue(IntentDetector.mentionsBeatingCraving("resisted the urge"))
        assertFalse(IntentDetector.mentionsBeatingCraving("I didn't smoke today"))
        assertFalse(IntentDetector.mentionsBeatingCraving("I'm craving"))
    }

    @Test fun parseMinutes() {
        assertEquals(20, IntentDetector.parseMinutes("in 20 minutes"))
        assertEquals(120, IntentDetector.parseMinutes("in 2 hours"))
        assertEquals(30, IntentDetector.parseMinutes("in half an hour"))
        assertEquals(60, IntentDetector.parseMinutes("in an hour please"))
        assertNull(IntentDetector.parseMinutes("later"))
    }

    @Test fun parseIntensity() {
        assertEquals(4, IntentDetector.parseIntensity("it was 8/10"))
        assertEquals(5, IntentDetector.parseIntensity("the worst one yet"))
        assertEquals(2, IntentDetector.parseIntensity("a small one"))
        assertNull(IntentDetector.parseIntensity("I beat it"))
    }
}
