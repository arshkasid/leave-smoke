package com.leavesmoke.app.feature.sos

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leavesmoke.app.buddy.BuddySosToolCard
import com.leavesmoke.app.domain.Triggers
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appViewModel
import com.leavesmoke.app.ui.nav.Routes
import com.leavesmoke.app.ui.theme.Ember
import com.leavesmoke.app.ui.theme.Leaf
import com.leavesmoke.app.ui.theme.Sky
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val FRIEND_MESSAGE = "I'm having a craving, can you talk?"

private val intensityLabels = listOf("Mild", "Noticeable", "Strong", "Very strong", "Intense")

@Composable
fun SosScreen(onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val vm = appViewModel { c -> SosViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val slips by vm.slips.collectAsStateWithLifecycle()
    val resistedCount by vm.resistedCount.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) { vm.onEnter() }

    BackHandler(enabled = state.step != SosStep.INTENSITY && state.step != SosStep.CELEBRATE) { vm.back() }

    fun textFriend() {
        vm.useTool("text_friend")
        val sms = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", FRIEND_MESSAGE)
        try {
            context.startActivity(sms)
        } catch (_: ActivityNotFoundException) {
            val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, FRIEND_MESSAGE)
            try {
                context.startActivity(Intent.createChooser(share, "Text a friend"))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "No messaging app found", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val title = when (state.step) {
        SosStep.BREATHING -> "Guided breathing"
        SosStep.GAME -> "Distraction game"
        SosStep.REASONS -> "Remember why"
        SosStep.TIPS -> "Quick things that help"
        SosStep.CELEBRATE -> "You did it"
        else -> "SOS"
    }
    val back: () -> Unit = {
        when (state.step) {
            SosStep.INTENSITY -> onBack()
            SosStep.CELEBRATE -> { vm.reset(); onBack() }
            else -> vm.back()
        }
    }

    AppScaffold(title = title, onBack = back) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.step != SosStep.CELEBRATE) {
                WaveTimerCard(startedAt = state.startedAt, onFinish = { vm.go(SosStep.FINISH) }, showFinish = state.step != SosStep.FINISH)
            }
            AnimatedContent(
                targetState = state.step,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                label = "sosStep",
            ) { step ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    when (step) {
                        SosStep.INTENSITY -> IntensityStep(
                            intensity = state.intensity,
                            trigger = state.trigger,
                            onIntensity = vm::setIntensity,
                            onTrigger = vm::toggleTrigger,
                            onContinue = { vm.go(SosStep.TOOLS) },
                        )
                        SosStep.TOOLS -> ToolsStep(
                            onBreathing = { vm.useTool("breathing", SosStep.BREATHING) },
                            onGame = { vm.useTool("game", SosStep.GAME) },
                            onReasons = { vm.useTool("remind_why", SosStep.REASONS) },
                            onTips = { vm.useTool("tips", SosStep.TIPS) },
                            onTextFriend = ::textFriend,
                            onOpenBuddies = { onNavigate(Routes.BUDDIES) },
                            onDone = { vm.go(SosStep.FINISH) },
                        )
                        SosStep.BREATHING -> ToolWrapper(onTools = { vm.go(SosStep.TOOLS) }, onDone = { vm.go(SosStep.FINISH) }) {
                            BreathingExercise()
                        }
                        SosStep.GAME -> ToolWrapper(onTools = { vm.go(SosStep.TOOLS) }, onDone = { vm.go(SosStep.FINISH) }) {
                            MemoryGameView()
                        }
                        SosStep.REASONS -> ToolWrapper(onTools = { vm.go(SosStep.TOOLS) }, onDone = { vm.go(SosStep.FINISH) }) {
                            ReasonsView(prefs, slips, onOpenSettings = { onNavigate(Routes.SETTINGS) })
                        }
                        SosStep.TIPS -> ToolWrapper(onTools = { vm.go(SosStep.TOOLS) }, onDone = { vm.go(SosStep.FINISH) }) {
                            TipsView()
                        }
                        SosStep.FINISH -> FinishStep(
                            saving = state.saving,
                            onYes = { vm.saveResisted() },
                            onSmoked = { vm.saveSlipped { id -> onNavigate(Routes.slip(id)) } },
                            onNotYet = { vm.go(SosStep.TOOLS) },
                        )
                        SosStep.CELEBRATE -> CelebrateStep(
                            beaten = resistedCount,
                            onAddNote = { state.savedCravingId?.let { onNavigate(Routes.journalEdit(cravingId = it, prompt = "craving")) } },
                            onDone = { vm.reset(); onNavigate(Routes.HOME) },
                        )
                    }
                }
            }
            if (state.step != SosStep.CELEBRATE) {
                TextButton(onClick = { onNavigate(Routes.RESOURCES) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Icon(Icons.Outlined.SupportAgent, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Need to talk to someone?")
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Ride the wave timer

@Composable
private fun WaveTimerCard(startedAt: Long, showFinish: Boolean, onFinish: () -> Unit) {
    // Ticks only this card once per second, so the rest of the flow (breathing, game) isn't recomposed.
    val now by produceState(System.currentTimeMillis(), startedAt) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    val remaining = WaveTimer.remainingSec(startedAt, now)
    val progress = WaveTimer.progress(startedAt, now)
    val done = remaining == 0
    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(3000, easing = LinearEasing), RepeatMode.Restart),
        label = "wavePhase",
    )
    val waveColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
    val container = if (done) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
    val onContainer = if (done) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer

    Card(
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    ) {
        Column(
            Modifier.drawBehind {
                // Wave height follows the craving curve: rises to a peak around a third of the way, then falls.
                val peak = if (progress < 0.33f) progress / 0.33f else (1f - (progress - 0.33f) / 0.67f)
                val amp = size.height * (0.06f + 0.14f * peak.coerceIn(0f, 1f))
                val base = size.height * 0.78f
                val path = Path().apply {
                    moveTo(0f, size.height)
                    var x = 0f
                    while (x <= size.width) {
                        val y = base - amp * sin(x / size.width * 4 * PI.toFloat() + phase)
                        lineTo(x, y)
                        x += 8f
                    }
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(path, waveColor)
            }.padding(16.dp),
        ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Ride the wave", style = MaterialTheme.typography.titleMedium, color = onContainer)
                        Text(WaveTimer.message(progress), style = MaterialTheme.typography.bodyMedium, color = onContainer)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (done) "Done" else WaveTimer.format(remaining),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = onContainer,
                        modifier = Modifier.semantics {
                            contentDescription = if (done) "Timer finished" else "${remaining / 60} minutes ${remaining % 60} seconds left"
                        },
                    )
                }
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                if (done && showFinish) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onFinish) { Text("I'm ready to wrap up") }
                }
        }
    }
}

// ---------------------------------------------------------------- Steps

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntensityStep(
    intensity: Int?,
    trigger: String?,
    onIntensity: (Int) -> Unit,
    onTrigger: (String) -> Unit,
    onContinue: () -> Unit,
) {
    Text("You reached for help instead of a cigarette. That's the hardest part.", style = MaterialTheme.typography.bodyLarge)
    Text("How strong is the urge?", style = MaterialTheme.typography.titleLarge)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        (1..5).forEach { v ->
            val selected = intensity == v
            val color = lerpColor(Leaf, Ember, (v - 1) / 4f)
            Box(
                Modifier.size(56.dp).clip(CircleShape)
                    .background(if (selected) color else color.copy(alpha = 0.15f))
                    .border(2.dp, color, CircleShape)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onIntensity(v) })
                    .semantics { contentDescription = "Strength $v of 5, ${intensityLabels[v - 1]}" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$v",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    Text(
        intensity?.let { intensityLabels[it - 1] } ?: "Tap a number: 1 is mild, 5 is intense.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
    )
    Text("What set it off? (optional)", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Triggers.all.forEach { t ->
            FilterChip(
                selected = trigger == t.id,
                onClick = { onTrigger(t.id) },
                label = { Text("${t.emoji} ${t.label}") },
            )
        }
    }
    PrimaryWideButton(text = if (intensity == null) "Pick a strength to continue" else "Choose a tool", enabled = intensity != null, onClick = onContinue)
}

@Composable
private fun ToolsStep(
    onBreathing: () -> Unit,
    onGame: () -> Unit,
    onReasons: () -> Unit,
    onTips: () -> Unit,
    onTextFriend: () -> Unit,
    onOpenBuddies: () -> Unit,
    onDone: () -> Unit,
) {
    Text("Pick something to do while the wave passes. You can try more than one.", style = MaterialTheme.typography.bodyLarge)
    ToolCard(Icons.Filled.Air, "Guided breathing", "4-7-8 or box breathing with a calming circle", Leaf, onBreathing)
    ToolCard(Icons.Filled.Extension, "Distraction game", "A quick memory puzzle to keep your mind busy", Sky, onGame)
    ToolCard(Icons.Filled.Favorite, "Remind me why", "Your reason, money saved and what's next for your body", Ember, onReasons)
    ToolCard(Icons.Filled.LocalDrink, "Water, walk, delay", "Simple things that take the edge off", Leaf, onTips)
    ToolCard(Icons.Filled.Sms, "Text a friend", "Send \"$FRIEND_MESSAGE\"", Sky, onTextFriend)
    BuddySosToolCard(onOpenBuddies = onOpenBuddies)
    PrimaryWideButton(text = "I'm done, check in", onClick = onDone)
}

@Composable
private fun ToolCard(icon: ImageVector, title: String, subtitle: String, tint: Color, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clip(CardDefaults.shape).clickable(onClick = onClick, role = Role.Button)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tint)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
private fun ToolWrapper(onTools: () -> Unit, onDone: () -> Unit, content: @Composable () -> Unit) {
    content()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = onTools, modifier = Modifier.weight(1f)) { Text("Other tools") }
        androidx.compose.material3.Button(onClick = onDone, modifier = Modifier.weight(1f)) { Text("I'm done") }
    }
}

@Composable
private fun FinishStep(saving: Boolean, onYes: () -> Unit, onSmoked: () -> Unit, onNotYet: () -> Unit) {
    Text("Did you get through it?", style = MaterialTheme.typography.headlineSmall)
    Text(
        "Whatever happened, you paused and reached for support. That matters, and every honest answer helps you learn your patterns.",
        style = MaterialTheme.typography.bodyLarge,
    )
    PrimaryWideButton(text = "Yes, I got through it", enabled = !saving, onClick = onYes)
    OutlinedButton(onClick = onSmoked, enabled = !saving, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("I smoked") }
    TextButton(onClick = onNotYet, enabled = !saving, modifier = Modifier.fillMaxWidth()) { Text("Not yet, back to my tools") }
}

@Composable
private fun CelebrateStep(beaten: Int, onAddNote: () -> Unit, onDone: () -> Unit) {
    val pop = remember { Animatable(0.4f) }
    val burst = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    LaunchedEffect(Unit) { burst.animateTo(1f, tween(1600)) }
    val colors = listOf(Leaf, Sky, Ember, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.primary)
    val particles = remember {
        val r = Random(beaten)
        List(36) { Triple(r.nextFloat() * 2 * PI.toFloat(), 0.4f + r.nextFloat() * 0.6f, r.nextInt(5)) }
    }

    Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = burst.value
            val c = Offset(size.width / 2, size.height / 2)
            val maxD = size.minDimension / 2
            particles.forEach { (angle, speed, ci) ->
                val d = maxD * speed * t
                val p = Offset(c.x + cos(angle) * d, c.y + sin(angle) * d + 40f * t * t)
                drawCircle(colors[ci].copy(alpha = (1f - t).coerceIn(0f, 1f)), radius = 6.dp.toPx() * (1f - t * 0.5f), center = p)
            }
        }
        Box(
            Modifier.size(120.dp).scale(pop.value).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
        }
    }
    Text("You rode the wave!", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    Text(
        if (beaten <= 1) "That's your first craving beaten. Each one you get through makes the next one easier."
        else "That's $beaten cravings beaten. Each one you get through makes the next one easier.",
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    PrimaryWideButton(text = "Add a note", onClick = onAddNote)
    OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Back to home") }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color = androidx.compose.ui.graphics.lerp(a, b, t)
