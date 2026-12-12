package com.leavesmoke.app.feature.sos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.CleanHands
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.leavesmoke.app.data.db.Slip
import com.leavesmoke.app.data.prefs.UserPrefs
import com.leavesmoke.app.domain.HealthMilestones
import com.leavesmoke.app.domain.QuitStats
import com.leavesmoke.app.domain.formatDuration
import com.leavesmoke.app.ui.theme.Ember
import com.leavesmoke.app.ui.theme.Leaf
import com.leavesmoke.app.ui.theme.Sky
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- Breathing

@Composable
fun BreathingExercise(modifier: Modifier = Modifier) {
    var patternId by rememberSaveable { mutableStateOf(BreathingPatterns.fourSevenEight.id) }
    var running by rememberSaveable { mutableStateOf(true) }
    val pattern = BreathingPatterns.byId(patternId)
    val scale = remember { Animatable(BreathingPatterns.SMALL) }
    var phaseLabel by remember { mutableStateOf("Get ready") }
    var secondsLeft by remember { mutableIntStateOf(0) }
    var cycles by rememberSaveable { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(patternId, running) {
        if (!running) {
            phaseLabel = "Paused"
            secondsLeft = 0
            return@LaunchedEffect
        }
        scale.animateTo(BreathingPatterns.SMALL, tween(600))
        while (true) {
            for (phase in pattern.phases) {
                phaseLabel = phase.label
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                coroutineScope {
                    launch {
                        scale.animateTo(
                            phase.targetScale,
                            tween(phase.seconds * 1000, easing = if (phase.label == "Hold") LinearEasing else FastOutSlowInEasing),
                        )
                    }
                    for (s in phase.seconds downTo 1) {
                        secondsLeft = s
                        delay(1000)
                    }
                }
            }
            cycles++
        }
    }

    val ringColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
    val fillColor = MaterialTheme.colorScheme.primary
    val glow = MaterialTheme.colorScheme.primaryContainer

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            BreathingPatterns.all.forEachIndexed { i, p ->
                SegmentedButton(
                    selected = p.id == patternId,
                    onClick = { patternId = p.id; cycles = 0; running = true },
                    shape = SegmentedButtonDefaults.itemShape(i, BreathingPatterns.all.size),
                ) { Text("${p.name} breathing", maxLines = 1) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            pattern.description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Box(
            Modifier.widthIn(max = 280.dp).fillMaxWidth().aspectRatio(1f)
                .semantics { contentDescription = "Breathing circle. $phaseLabel" },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val maxR = size.minDimension / 2
                drawCircle(ringColor, radius = maxR - 4.dp.toPx(), style = Stroke(width = 3.dp.toPx()))
                drawCircle(glow, radius = maxR * scale.value)
                drawCircle(fillColor, radius = maxR * scale.value * 0.82f)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    phaseLabel,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (running && secondsLeft > 0) {
                    Text("$secondsLeft", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            if (cycles == 0) "Follow the circle. Breathe in as it grows, out as it shrinks."
            else "$cycles ${if (cycles == 1) "round" else "rounds"} done. Keep going as long as you like.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { running = !running }) {
            Icon(if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (running) "Pause" else "Start again")
        }
    }
}

// ---------------------------------------------------------------- Memory game

private val memoryIcons: List<ImageVector> = listOf(
    Icons.Filled.Favorite, Icons.Filled.Star, Icons.Filled.WbSunny, Icons.Filled.WaterDrop,
    Icons.Filled.LocalFlorist, Icons.Filled.Pets, Icons.Filled.MusicNote, Icons.Filled.Spa,
)
private val memoryNames = listOf("heart", "star", "sun", "water drop", "flower", "paw", "music note", "leaf")
private val memoryColors = listOf(
    Color(0xFFD9534F), Color(0xFFE0A100), Color(0xFFE07A3F), Color(0xFF3B8FD9),
    Color(0xFFB45FC2), Color(0xFF8D6E63), Color(0xFF3B6EA8), Color(0xFF2E9D6B),
)

@Composable
fun MemoryGameView(modifier: Modifier = Modifier) {
    var game by remember { mutableStateOf(MemoryGame.newGame(memoryIcons.size)) }
    var startedAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var finishedSec by remember { mutableStateOf<Int?>(null) }
    var gamesWon by rememberSaveable { mutableIntStateOf(0) }
    var bestMoves by rememberSaveable { mutableStateOf<Int?>(null) }

    LaunchedEffect(game.needsResolve) {
        if (game.needsResolve) {
            delay(750)
            game = MemoryGame.resolve(game)
        }
    }
    LaunchedEffect(game.isComplete) {
        if (game.isComplete && finishedSec == null) {
            finishedSec = ((System.currentTimeMillis() - startedAt) / 1000).toInt()
            gamesWon++
            bestMoves = bestMoves?.let { minOf(it, game.moves) } ?: game.moves
        }
    }

    fun restart() {
        game = MemoryGame.newGame(memoryIcons.size)
        startedAt = System.currentTimeMillis()
        finishedSec = null
    }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "Find all the matching pairs. Focusing on a small puzzle gives the craving less room.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Pairs ${game.pairsFound}/${game.totalPairs}", style = MaterialTheme.typography.labelLarge)
            Text("Moves ${game.moves}", style = MaterialTheme.typography.labelLarge)
            bestMoves?.let { Text("Best $it", style = MaterialTheme.typography.labelLarge) }
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            game.cards.chunked(4).forEachIndexed { row, cards ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    cards.forEachIndexed { col, card ->
                        MemoryTile(card, Modifier.weight(1f)) { game = MemoryGame.flip(game, row * 4 + col) }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        finishedSec?.let { sec ->
            Text(
                "Nice! All pairs in ${game.moves} moves and ${sec / 60}:${"%02d".format(sec % 60)}.",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (gamesWon > 1) Text("$gamesWon games finished this session.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(onClick = ::restart) {
            Icon(Icons.Filled.Refresh, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (game.isComplete) "Play again" else "New board")
        }
    }
}

@Composable
private fun MemoryTile(card: MemoryCard, modifier: Modifier, onClick: () -> Unit) {
    val rotation by animateFloatAsState(if (card.faceUp || card.matched) 180f else 0f, tween(250), label = "flip")
    val showFace = rotation > 90f
    val desc = if (showFace) memoryNames[card.symbol] + if (card.matched) ", matched" else "" else "Hidden card"
    Card(
        modifier = modifier.aspectRatio(1f)
            .graphicsLayerRotation(rotation)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !card.faceUp && !card.matched, onClickLabel = "Turn over", onClick = onClick)
            .semantics { contentDescription = desc },
        colors = CardDefaults.cardColors(
            containerColor = when {
                card.matched -> MaterialTheme.colorScheme.primaryContainer
                showFace -> MaterialTheme.colorScheme.surfaceVariant
                else -> MaterialTheme.colorScheme.secondary
            },
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (showFace) {
                Icon(
                    memoryIcons[card.symbol],
                    contentDescription = null,
                    tint = memoryColors[card.symbol],
                    modifier = Modifier.fillMaxSize(0.55f).graphicsLayerRotation(180f),
                )
            } else {
                Icon(Icons.Filled.Eco, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
            }
        }
    }
}

private fun Modifier.graphicsLayerRotation(degrees: Float): Modifier =
    this.graphicsLayer {
        rotationY = degrees
        cameraDistance = 12f * density
    }

// ---------------------------------------------------------------- Remind me why

@Composable
fun ReasonsView(prefs: UserPrefs?, slips: List<Slip>, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    if (prefs == null) return
    val now = System.currentTimeMillis()
    val stats = QuitStats.compute(prefs, slips, now)
    val started = prefs.quitDateMillis in 1..now
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text("Your reason", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.height(6.dp))
                if (prefs.reason.isNotBlank()) {
                    Text(
                        "“${prefs.reason.trim()}”",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                } else {
                    Text(
                        "You haven't written down your reason yet. Having it in your own words makes moments like this easier.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    TextButton(onClick = onOpenSettings) { Text("Add my reason") }
                }
            }
        }
        if (started) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile("Smoke-free", formatDuration(stats.currentStreakMillis), Modifier.weight(1f))
                StatTile("Money saved", stats.formatMoney(), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile("Cigarettes avoided", "${stats.cigarettesAvoided}", Modifier.weight(1f))
                StatTile("Days since quit date", "${stats.days}", Modifier.weight(1f))
            }
            val elapsedMin = stats.currentStreakMillis / 60_000
            val next = HealthMilestones.next(elapsedMin)
            if (next != null) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Next health milestone: ${next.title}", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text(next.description, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { HealthMilestones.progress(next, elapsedMin) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${formatDuration((next.offsetMinutes - elapsedMin).coerceAtLeast(0) * 60_000)} to go. Smoking now would restart this clock.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            Card(Modifier.fillMaxWidth()) {
                Text(
                    "Your quit date is coming up. Every craving you ride out now is practice for the big day.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------- Tips

private val tipIcons: List<ImageVector> = listOf(
    Icons.Filled.LocalDrink, Icons.AutoMirrored.Filled.DirectionsWalk, Icons.Filled.Timer, Icons.Outlined.Place,
    Icons.Outlined.CleanHands, Icons.Outlined.Lightbulb, Icons.Outlined.Restaurant, Icons.Filled.Air,
)

@Composable
fun TipsView(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CopingTips.all.forEachIndexed { i, tip ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                    Icon(
                        tipIcons.getOrElse(i) { Icons.Outlined.Lightbulb },
                        contentDescription = null,
                        tint = listOf(Leaf, Sky, Ember)[i % 3],
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(tip.title, style = MaterialTheme.typography.titleSmall)
                        Text(tip.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun SecondaryLinkButton(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(text) }
}

@Composable
fun PrimaryWideButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(text) }
}
