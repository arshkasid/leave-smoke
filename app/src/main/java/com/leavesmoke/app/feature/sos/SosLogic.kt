package com.leavesmoke.app.feature.sos

import kotlin.random.Random

/** One phase of a breathing cycle. [targetScale] is the circle size at the end of the phase (0..1). */
data class BreathPhase(val label: String, val seconds: Int, val targetScale: Float)

data class BreathingPattern(val id: String, val name: String, val description: String, val phases: List<BreathPhase>) {
    val cycleSeconds: Int get() = phases.sumOf { it.seconds }
}

object BreathingPatterns {
    const val SMALL = 0.45f
    const val LARGE = 1f

    val fourSevenEight = BreathingPattern(
        id = "478",
        name = "4-7-8",
        description = "Breathe in for 4, hold for 7, breathe out slowly for 8. The long exhale helps your body settle.",
        phases = listOf(
            BreathPhase("Breathe in", 4, LARGE),
            BreathPhase("Hold", 7, LARGE),
            BreathPhase("Breathe out", 8, SMALL),
        ),
    )

    val box = BreathingPattern(
        id = "box",
        name = "Box",
        description = "In for 4, hold for 4, out for 4, hold for 4. A steady rhythm to calm a racing mind.",
        phases = listOf(
            BreathPhase("Breathe in", 4, LARGE),
            BreathPhase("Hold", 4, LARGE),
            BreathPhase("Breathe out", 4, SMALL),
            BreathPhase("Hold", 4, SMALL),
        ),
    )

    val all = listOf(fourSevenEight, box)

    fun byId(id: String): BreathingPattern = all.firstOrNull { it.id == id } ?: fourSevenEight
}

/** Ride-the-wave timer helpers. */
object WaveTimer {
    const val DURATION_SEC = 5 * 60

    fun elapsedSec(startedAt: Long, now: Long): Int = ((now - startedAt).coerceAtLeast(0) / 1000).toInt()

    fun remainingSec(startedAt: Long, now: Long, durationSec: Int = DURATION_SEC): Int =
        (durationSec - elapsedSec(startedAt, now)).coerceAtLeast(0)

    fun progress(startedAt: Long, now: Long, durationSec: Int = DURATION_SEC): Float =
        (elapsedSec(startedAt, now).toFloat() / durationSec).coerceIn(0f, 1f)

    fun format(sec: Int): String = "%d:%02d".format(sec / 60, sec % 60)

    /** Short encouragement that changes as the wave rises, peaks and falls. */
    fun message(progress: Float): String = when {
        progress >= 1f -> "The wave has passed its peak. You did that."
        progress >= 0.66f -> "The urge is easing. Keep going, you're nearly there."
        progress >= 0.33f -> "This is usually the peak. It will pass, it always does."
        else -> "Cravings rise, peak and fall. Most pass within a few minutes."
    }
}

data class MemoryCard(val id: Int, val symbol: Int, val faceUp: Boolean = false, val matched: Boolean = false)

data class MemoryState(
    val cards: List<MemoryCard>,
    val firstPick: Int? = null,
    val secondPick: Int? = null,
    val moves: Int = 0,
) {
    val isComplete: Boolean get() = cards.isNotEmpty() && cards.all { it.matched }
    val pairsFound: Int get() = cards.count { it.matched } / 2
    val totalPairs: Int get() = cards.size / 2
    /** True when two unmatched cards are showing and must be turned back before the next flip. */
    val needsResolve: Boolean get() = secondPick != null
}

/** Memory matching game logic. Pure so it can be unit tested. */
object MemoryGame {
    fun newGame(pairs: Int, random: Random = Random.Default): MemoryState {
        val symbols = (0 until pairs).flatMap { listOf(it, it) }.shuffled(random)
        return MemoryState(cards = symbols.mapIndexed { i, s -> MemoryCard(id = i, symbol = s) })
    }

    fun flip(state: MemoryState, index: Int): MemoryState {
        if (state.needsResolve || index !in state.cards.indices) return state
        val card = state.cards[index]
        if (card.faceUp || card.matched) return state
        val first = state.firstPick
        if (first == null) {
            return state.copy(cards = state.cards.update(index) { it.copy(faceUp = true) }, firstPick = index)
        }
        val moves = state.moves + 1
        return if (state.cards[first].symbol == card.symbol) {
            val cards = state.cards
                .update(first) { it.copy(faceUp = true, matched = true) }
                .update(index) { it.copy(faceUp = true, matched = true) }
            state.copy(cards = cards, firstPick = null, secondPick = null, moves = moves)
        } else {
            state.copy(cards = state.cards.update(index) { it.copy(faceUp = true) }, secondPick = index, moves = moves)
        }
    }

    /** Turns a mismatched pair back face down. */
    fun resolve(state: MemoryState): MemoryState {
        val a = state.firstPick ?: return state
        val b = state.secondPick ?: return state
        val cards = state.cards.update(a) { it.copy(faceUp = false) }.update(b) { it.copy(faceUp = false) }
        return state.copy(cards = cards, firstPick = null, secondPick = null)
    }

    private inline fun List<MemoryCard>.update(i: Int, f: (MemoryCard) -> MemoryCard): List<MemoryCard> =
        mapIndexed { idx, c -> if (idx == i) f(c) else c }
}

data class CopingTip(val title: String, val detail: String)

object CopingTips {
    val all = listOf(
        CopingTip("Drink a glass of water", "Sip it slowly. It gives your hands and mouth something to do while the urge passes."),
        CopingTip("Walk for 5 minutes", "Step outside or around the room. Moving changes your setting and lifts your mood."),
        CopingTip("Delay for 10 minutes", "Tell yourself you'll decide in 10 minutes. By then the craving has usually faded."),
        CopingTip("Change where you are", "Leave the place where you usually smoke, even just to another room."),
        CopingTip("Keep your hands busy", "Squeeze a stress ball, doodle, or text someone."),
        CopingTip("Brush your teeth", "A fresh, clean taste makes a cigarette much less appealing."),
        CopingTip("Have a crunchy snack", "Carrot sticks, apple slices or sugar-free gum keep your mouth busy."),
        CopingTip("Take three slow breaths", "Breathe in through your nose, out through your mouth. Let your shoulders drop."),
    )
}
