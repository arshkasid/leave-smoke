package com.leavesmoke.app.feature.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leavesmoke.app.data.prefs.QuitMethod
import com.leavesmoke.app.domain.formatCurrency
import com.leavesmoke.app.notify.NotificationScheduler
import com.leavesmoke.app.ui.components.appViewModel
import com.leavesmoke.app.widget.QuitWidget
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency

private const val STEP_COUNT = 6

@Composable
fun OnboardingScreen(onFinished: () -> Unit) {
    val vm = appViewModel { c -> OnboardingViewModel(c) }
    val draft by vm.draft.collectAsStateWithLifecycle()
    val pager = rememberPagerState { STEP_COUNT }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var saving by remember { mutableStateOf(false) }
    val page = pager.currentPage

    BackHandler(enabled = page > 0) { scope.launch { pager.animateScrollToPage(page - 1) } }

    val canContinue = when (page) {
        2 -> draft.habitsValid
        3 -> draft.reasonValid
        else -> true
    }

    Scaffold(
        topBar = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 16.dp, start = 24.dp, end = 24.dp, bottom = 8.dp)
            ) {
                Text(
                    "Step ${page + 1} of $STEP_COUNT",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (page + 1f) / STEP_COUNT },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        bottomBar = {
            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (page > 0) {
                    OutlinedButton(
                        onClick = { scope.launch { pager.animateScrollToPage(page - 1) } },
                        modifier = Modifier.weight(1f),
                    ) { Text("Back") }
                }
                val last = page == STEP_COUNT - 1
                Button(
                    enabled = canContinue && !saving,
                    onClick = {
                        if (!last) {
                            scope.launch { pager.animateScrollToPage(page + 1) }
                        } else {
                            saving = true
                            scope.launch {
                                vm.save()
                                NotificationScheduler.init(context)
                                QuitWidget.requestUpdate(context)
                                onFinished()
                            }
                        }
                    },
                    modifier = Modifier.weight(if (page > 0) 1.4f else 1f),
                ) { Text(if (last) "Start my journey" else if (page == 0) "Get started" else "Continue") }
            }
        },
    ) { padding ->
        HorizontalPager(
            state = pager,
            userScrollEnabled = false,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { step ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (step) {
                    0 -> WelcomeStep(draft, vm::edit)
                    1 -> QuitDateStep(draft, vm::edit)
                    2 -> HabitsStep(draft, vm::edit)
                    3 -> ReasonStep(draft, vm::edit)
                    4 -> MethodStep(draft, vm::edit)
                    else -> SupportStep(draft, vm::edit)
                }
            }
        }
    }
}

private typealias Edit = ((OnboardingDraft) -> OnboardingDraft) -> Unit

@Composable
private fun StepHeader(title: String, subtitle: String? = null) {
    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WelcomeStep(draft: OnboardingDraft, edit: Edit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Icon(
            Icons.Filled.Eco,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(72.dp),
        )
    }
    Text(
        "Welcome to Leave Smoke",
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.SemiBold,
    )
    Text(
        "A calm companion for quitting smoking. We will set up your plan together in a few short steps.",
        style = MaterialTheme.typography.bodyLarge,
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    "Your data stays on your phone",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "No account, no cloud, no tracking. Everything you enter is encrypted and stored only on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
    OutlinedTextField(
        value = draft.name,
        onValueChange = { v -> edit { it.copy(name = v.take(40)) } },
        label = { Text("What should we call you? (optional)") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuitDateStep(draft: OnboardingDraft, edit: Edit) {
    StepHeader("When is your quit day?", "It can be today, a day you already quit, or a day you are preparing for.")
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceCard(
            selected = draft.quitNow,
            title = "Right now",
            subtitle = "My smoke-free time starts today.",
            onClick = { edit { it.copy(quitNow = true) } },
        )
        ChoiceCard(
            selected = !draft.quitNow,
            title = "Pick a date and time",
            subtitle = "Earlier, if you already stopped, or later, if you are getting ready.",
            onClick = { edit { it.copy(quitNow = false) } },
        )
    }
    if (!draft.quitNow) {
        var showDate by rememberSaveable { mutableStateOf(false) }
        var showTime by rememberSaveable { mutableStateOf(false) }
        val zone = ZoneId.systemDefault()
        val local = Instant.ofEpochMilli(draft.quitDateMillis).atZone(zone).toLocalDateTime()
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { showDate = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(local.toLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
            }
            OutlinedButton(onClick = { showTime = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(local.toLocalTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)))
            }
        }
        val now = System.currentTimeMillis()
        val diffDays = (draft.quitDateMillis - now) / (24L * 60 * 60 * 1000)
        val note = when {
            draft.quitDateMillis <= now && diffDays == 0L -> "Great. Your progress starts counting from then."
            draft.quitDateMillis <= now -> "You stopped ${-diffDays} ${if (-diffDays == 1L) "day" else "days"} ago. That counts, and we will include it."
            diffDays == 0L -> "Your quit day is coming up soon. We will help you get ready."
            else -> "Your quit day is in $diffDays ${if (diffDays == 1L) "day" else "days"}. We will help you prepare until then."
        }
        Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (showDate) {
            val state = rememberDatePickerState(
                initialSelectedDateMillis = local.toLocalDate().atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
            )
            DatePickerDialog(
                onDismissRequest = { showDate = false },
                confirmButton = {
                    TextButton(onClick = {
                        state.selectedDateMillis?.let { sel ->
                            val date = Instant.ofEpochMilli(sel).atZone(ZoneOffset.UTC).toLocalDate()
                            val millis = LocalDateTime.of(date, local.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
                            edit { it.copy(quitDateMillis = millis) }
                        }
                        showDate = false
                    }) { Text("OK") }
                },
                dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } },
            ) { DatePicker(state = state) }
        }
        if (showTime) {
            val state = rememberTimePickerState(initialHour = local.hour, initialMinute = local.minute)
            AlertDialog(
                onDismissRequest = { showTime = false },
                title = { Text("Quit time") },
                text = { TimePicker(state = state) },
                confirmButton = {
                    TextButton(onClick = {
                        val millis = local.withHour(state.hour).withMinute(state.minute).withSecond(0).withNano(0)
                            .atZone(zone).toInstant().toEpochMilli()
                        edit { it.copy(quitDateMillis = millis) }
                        showTime = false
                    }) { Text("OK") }
                },
                dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancel") } },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HabitsStep(draft: OnboardingDraft, edit: Edit) {
    StepHeader("Your smoking habits", "This lets us show how much money and time you are getting back. Rough numbers are fine.")
    NumberField(
        value = draft.cigsPerDay,
        onChange = { v -> edit { it.copy(cigsPerDay = v) } },
        label = "Cigarettes per day",
        error = if (draft.cigsPerDay.isNotBlank() && draft.cigsValue == null) "Enter a number from 1 to 200" else null,
    )
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = currencyLabel(draft.currencyCode),
            onValueChange = {},
            readOnly = true,
            label = { Text("Currency") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            OnboardingOptions.currencies.forEach { code ->
                DropdownMenuItem(
                    text = { Text(currencyLabel(code)) },
                    onClick = {
                        edit { it.copy(currencyCode = code) }
                        expanded = false
                    },
                )
            }
        }
    }
    NumberField(
        value = draft.packPrice,
        onChange = { v -> edit { it.copy(packPrice = v) } },
        label = "Price of one pack",
        decimal = true,
        error = if (draft.packPrice.isNotBlank() && draft.priceValue == null) "Enter the price, for example 340" else null,
    )
    NumberField(
        value = draft.packSize,
        onChange = { v -> edit { it.copy(packSize = v) } },
        label = "Cigarettes in a pack",
        error = if (draft.packSize.isNotBlank() && draft.packSizeValue == null) "Enter a number from 1 to 100" else null,
    )
    NumberField(
        value = draft.yearsSmoked,
        onChange = { v -> edit { it.copy(yearsSmoked = v) } },
        label = "Years you have smoked",
        error = if (draft.yearsSmoked.isNotBlank() && draft.yearsValue == null) "Enter a number of years" else null,
    )
    val cigs = draft.cigsValue
    val price = draft.priceValue
    val size = draft.packSizeValue
    if (cigs != null && price != null && size != null) {
        val perYear = cigs * 365.0 / size * price
        Text(
            "That is about ${formatCurrency(perYear, draft.currencyCode)} a year you will keep.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

private fun currencyLabel(code: String): String = runCatching {
    val c = Currency.getInstance(code)
    val symbol = c.symbol
    if (symbol != code) "$code ($symbol) ${c.displayName}" else "$code ${c.displayName}"
}.getOrDefault(code)

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, error: String?, decimal: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = { v ->
            val filtered = v.filter { it.isDigit() || (decimal && (it == '.' || it == ',')) }.take(9)
            onChange(filtered)
        },
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = if (error != null) ({ Text(error) }) else null,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
            imeAction = ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReasonStep(draft: OnboardingDraft, edit: Edit) {
    StepHeader(
        "Why do you want to quit?",
        "Your reason is your anchor. We will show it to you when things get tough.",
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OnboardingOptions.reasons.forEach { (label, sentence) ->
            FilterChip(
                selected = draft.reason == sentence,
                onClick = { edit { it.copy(reason = sentence) } },
                label = { Text(label) },
            )
        }
    }
    OutlinedTextField(
        value = draft.reason,
        onValueChange = { v -> edit { it.copy(reason = v.take(200)) } },
        label = { Text("In your own words") },
        placeholder = { Text("For example: I want to play football with my kids") },
        minLines = 2,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun MethodStep(draft: OnboardingDraft, edit: Edit) {
    StepHeader("How do you want to quit?", "There is no single right way. You can change this later in settings.")
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        QuitMethod.entries.forEach { m ->
            ChoiceCard(
                selected = draft.method == m,
                title = m.label,
                subtitle = when (m) {
                    QuitMethod.COLD_TURKEY -> "Stop completely from your quit day. Many people succeed this way, especially with support."
                    QuitMethod.TAPER -> "Cut down step by step over 4 weeks, with a daily limit that gets a little smaller each week."
                    QuitMethod.NRT -> "Use patches, gum or lozenges to ease withdrawal while you stop smoking."
                },
                onClick = { edit { it.copy(method = m) } },
            )
        }
    }
    if (draft.method == QuitMethod.NRT) {
        Text(
            "A pharmacist or doctor can help you choose the right product and strength for you.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SupportStep(draft: OnboardingDraft, edit: Edit) {
    StepHeader("Support near you", "We will show free quitlines and services for your country.")
    Column(Modifier.selectableGroup()) {
        OnboardingOptions.countries.forEach { (code, label) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = draft.countryCode == code,
                        onClick = { edit { it.copy(countryCode = code) } },
                        role = Role.RadioButton,
                    )
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = draft.countryCode == code, onClick = null)
                Spacer(Modifier.width(12.dp))
                Text(label, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    NotificationPermissionCard()
}

@Composable
private fun NotificationPermissionCard() {
    val context = LocalContext.current
    val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var granted by remember {
        mutableStateOf(
            !needsPermission || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        asked = true
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text("Gentle reminders", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                "A short evening check-in, health milestones as you reach them, and a heads-up before your usual craving time. You can turn each one off in settings.",
                style = MaterialTheme.typography.bodyMedium,
            )
            when {
                granted -> Text("Reminders are on.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                asked -> Text(
                    "No problem. You can allow notifications later in your phone settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Button(onClick = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                    Text("Allow notifications")
                }
            }
        }
    }
}

@Composable
private fun ChoiceCard(selected: Boolean, title: String, subtitle: String, onClick: () -> Unit, icon: ImageVector? = null) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(12.dp))
            if (icon != null) {
                Icon(icon, contentDescription = null)
                Spacer(Modifier.width(12.dp))
            }
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
