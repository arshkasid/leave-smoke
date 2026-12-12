package com.leavesmoke.app.cravings

import com.leavesmoke.app.feature.sos.BreathingPatterns
import com.leavesmoke.app.feature.sos.CopingTips
import com.leavesmoke.app.feature.sos.MemoryGame
import com.leavesmoke.app.feature.sos.WaveTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SosLogicTest {
    @Test fun breathingPatterns_haveExpectedTimings() {
        assertEquals(listOf(4, 7, 8), BreathingPatterns.fourSevenEight.phases.map { it.seconds })
        assertEquals(19, BreathingPatterns.fourSevenEight.cycleSeconds)
        assertEquals(listOf(4, 4, 4, 4), BreathingPatterns.box.phases.map { it.seconds })
        assertEquals(16, BreathingPatterns.box.cycleSeconds)
        assertSame(BreathingPatterns.box, BreathingPatterns.byId("box"))
        assertSame(BreathingPatterns.fourSevenEight, BreathingPatterns.byId("unknown"))
    }

    @Test fun breathingPatterns_inhaleGrowsExhaleShrinks() {
        BreathingPatterns.all.forEach { p ->
            p.phases.filter { it.label == "Breathe in" }.forEach { assertEquals(BreathingPatterns.LARGE, it.targetScale) }
            p.phases.filter { it.label == "Breathe out" }.forEach { assertEquals(BreathingPatterns.SMALL, it.targetScale) }
        }
    }

    @Test fun waveTimer() {
        val start = 1_000_000L
        assertEquals(WaveTimer.DURATION_SEC, WaveTimer.remainingSec(start, start))
        assertEquals(WaveTimer.DURATION_SEC - 61, WaveTimer.remainingSec(start, start + 61_500))
        assertEquals(0, WaveTimer.remainingSec(start, start + 10 * 60_000))
        assertEquals(0f, WaveTimer.progress(start, start - 5000), 0.0001f)
        assertEquals(1f, WaveTimer.progress(start, start + 99 * 60_000), 0.0001f)
        assertEquals("4:05", WaveTimer.format(245))
        assertEquals("0:09", WaveTimer.format(9))
        assertTrue(WaveTimer.message(1f).contains("passed"))
        assertTrue(listOf(0f, 0.4f, 0.7f, 1f).map { WaveTimer.message(it) }.toSet().size == 4)
    }

    @Test fun memoryGame_newGameHasPairs() {
        val g = MemoryGame.newGame(8, Random(1))
        assertEquals(16, g.cards.size)
        assertEquals(8, g.totalPairs)
        g.cards.groupBy { it.symbol }.values.forEach { assertEquals(2, it.size) }
        assertFalse(g.isComplete)
    }

    @Test fun memoryGame_matchAndMismatch() {
        var g = MemoryGame.newGame(4, Random(7))
        val first = 0
        val match = g.cards.indexOfFirst { it.symbol == g.cards[first].symbol && it.id != first }
        val other = g.cards.indexOfFirst { it.symbol != g.cards[first].symbol }

        // mismatch
        g = MemoryGame.flip(g, first)
        assertEquals(first, g.firstPick)
        g = MemoryGame.flip(g, other)
        assertTrue(g.needsResolve)
        assertEquals(1, g.moves)
        // taps are ignored until resolved
        val blocked = MemoryGame.flip(g, match)
        assertSame(g, blocked)
        g = MemoryGame.resolve(g)
        assertFalse(g.needsResolve)
        assertNull(g.firstPick)
        assertTrue(g.cards.none { it.faceUp })

        // match
        g = MemoryGame.flip(g, first)
        g = MemoryGame.flip(g, match)
        assertEquals(2, g.moves)
        assertTrue(g.cards[first].matched && g.cards[match].matched)
        assertEquals(1, g.pairsFound)
        // matched cards can't be flipped again
        assertSame(g, MemoryGame.flip(g, first))
    }

    @Test fun memoryGame_tappingSameCardTwiceDoesNothing() {
        var g = MemoryGame.newGame(4, Random(3))
        g = MemoryGame.flip(g, 2)
        assertSame(g, MemoryGame.flip(g, 2))
        assertSame(g, MemoryGame.flip(g, 99))
    }

    @Test fun memoryGame_canBeCompleted() {
        var g = MemoryGame.newGame(8, Random(42))
        val bySymbol = g.cards.groupBy { it.symbol }
        bySymbol.values.forEach { pair ->
            g = MemoryGame.flip(g, pair[0].id)
            g = MemoryGame.flip(g, pair[1].id)
        }
        assertTrue(g.isComplete)
        assertEquals(8, g.moves)
    }

    @Test fun copingTips_includeWaterWalkDelay() {
        val titles = CopingTips.all.joinToString { it.title.lowercase() }
        assertTrue(titles.contains("water"))
        assertTrue(titles.contains("walk"))
        assertTrue(titles.contains("delay"))
    }
}
