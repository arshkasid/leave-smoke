package com.leavesmoke.app.feature.settings

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SmokingRooms
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leavesmoke.app.coach.CoachSettingsSection
import com.leavesmoke.app.data.prefs.QuitMethod
import com.leavesmoke.app.data.prefs.UserPrefs
import com.leavesmoke.app.domain.formatCurrency
import com.leavesmoke.app.feature.journal.ShareFiles
import com.leavesmoke.app.feature.resources.ContactActions
import com.leavesmoke.app.feature.resources.SupportDirectory
import com.leavesmoke.app.notify.NotificationScheduler
import com.leavesmoke.app.security.AppLock
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appViewModel
import com.leavesmoke.app.ui.nav.Routes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private enum class SettingsDialog {
    NAME, QUIT_DATE, QUIT_TIME, CIGS, PRICE, PACK, CURRENCY, YEARS, REASON, METHOD, COUNTRY, CHECKIN_TIME, DELETE,
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val vm = appViewModel { c -> SettingsViewModel(c) }
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    var busy by remember { mutableStateOf(false) }

    // Re-checked on every resume, since the user may change these in system settings.
    var canLock by remember { mutableStateOf(AppLock.canAuthenticate(context)) }
    var notificationsAllowed by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    LifecycleResumeEffect(Unit) {
        canLock = AppLock.canAuthenticate(context)
        notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose { }
    }
    var askedNotificationPermission by rememberSaveable { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (granted) runCatching { NotificationScheduler.init(context) }
    }

    AppScaffold(title = "Settings", onBack = onBack) { padding ->
        val p = prefs
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (p == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
                    ProfileSection(p) { dialog = it }

                    PrivacySection(
                        enabled = p.appLockEnabled,
                        canLock = canLock,
                        onToggle = { on ->
                            if (!on) {
                                vm.update { it.copy(appLockEnabled = false) }
                            } else {
                                val activity = context.findFragmentActivity()
                                if (activity == null) {
                                    scope.launch { snackbar.showSnackbar("App lock could not be set up on this screen.") }
                                } else {
                                    AppLock.authenticate(
                                        activity = activity,
                                        title = "Turn on app lock",
                                        subtitle = "Confirm it is you",
                                        onSuccess = {
                                            AppLock.markUnlocked()
                                            vm.update { it.copy(appLockEnabled = true) }
                                        },
                                        onError = { _, msg -> scope.launch { snackbar.showSnackbar("App lock was not turned on. $msg") } },
                                    )
                                }
                            }
                        },
                        onOpenSecuritySettings = { openIntent(context, Intent(Settings.ACTION_SECURITY_SETTINGS)) },
                    )

                    NotificationsSection(
                        p = p,
                        allowed = notificationsAllowed,
                        onAllow = {
                            if (Build.VERSION.SDK_INT >= 33 && !askedNotificationPermission) {
                                askedNotificationPermission = true
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                openNotificationSettings(context)
                            }
                        },
                        onOpenSystem = { openNotificationSettings(context) },
                        onUpdate = vm::updateNotifications,
                        onPickTime = { dialog = SettingsDialog.CHECKIN_TIME },
                    )

                    SectionHeader("AI coach")
                    CoachSettingsSection()

                    DataSection(
                        busy = busy,
                        onExport = {
                            if (!busy) {
                                busy = true
                                scope.launch {
                                    try {
                                        val file = vm.exportAllData(context)
                                        if (!ShareFiles.share(context, file, "application/json", "Share your Leave Smoke data")) {
                                            snackbar.showSnackbar("No app available to share the file.")
                                        }
                                    } catch (e: Exception) {
                                        snackbar.showSnackbar("Sorry, your data could not be exported. Please try again.")
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        },
                        onDelete = { dialog = SettingsDialog.DELETE },
                    )

                    AboutSection(version = remember { vm.appVersion(context) }, onNavigate = onNavigate, onOpen = { ContactActions.open(context, it) })
                }

                SettingsDialogs(
                    dialog = dialog,
                    p = p,
                    onDismiss = { dialog = null },
                    update = { t -> vm.update(t); dialog = null },
                    updateNotifications = { t -> vm.updateNotifications(t); dialog = null },
                    onDeleteAll = {
                        dialog = null
                        busy = true
                        scope.launch {
                            try {
                                vm.deleteAllData(context)
                                // Resetting prefs normally swaps the app to onboarding by itself. If this screen is
                                // still showing a moment later, go there explicitly.
                                delay(500)
                                onNavigate(Routes.ONBOARDING)
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                busy = false
                                snackbar.showSnackbar("Something went wrong while deleting. Please try again.")
                            }
                        }
                    },
                )
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

private fun Context.findFragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

private fun openIntent(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent) }
}

private fun openNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    }
    runCatching { context.startActivity(intent) }.onFailure {
        openIntent(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, value: String?, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = value?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, subtitle: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    )
}

private fun formatQuitDate(millis: Long): String =
    if (millis <= 0) "Not set"
    else DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

private fun formatQuitTime(millis: Long): String =
    if (millis <= 0) "Not set"
    else DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

private fun formatClock(h: Int, m: Int): String = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(LocalTime.of(h, m))

@Composable
private fun ProfileSection(p: UserPrefs, open: (SettingsDialog) -> Unit) {
    SectionHeader("Profile")
    SettingRow(Icons.Filled.Person, "Name", p.name.ifBlank { "Not set" }) { open(SettingsDialog.NAME) }
    SettingRow(Icons.Filled.CalendarToday, "Quit date", formatQuitDate(p.quitDateMillis)) { open(SettingsDialog.QUIT_DATE) }
    SettingRow(Icons.Filled.Schedule, "Quit time", formatQuitTime(p.quitDateMillis)) { open(SettingsDialog.QUIT_TIME) }
    SettingRow(Icons.Filled.SmokingRooms, "Cigarettes per day (before quitting)", p.cigsPerDay.toString()) { open(SettingsDialog.CIGS) }
    SettingRow(Icons.Filled.Payments, "Pack price", formatCurrency(p.packPrice, p.currencyCode)) { open(SettingsDialog.PRICE) }
    SettingRow(Icons.Filled.Inventory2, "Cigarettes per pack", p.packSize.toString()) { open(SettingsDialog.PACK) }
    SettingRow(Icons.Filled.Payments, "Currency", p.currencyCode) { open(SettingsDialog.CURRENCY) }
    SettingRow(Icons.Filled.Timelapse, "Years smoked", p.yearsSmoked.toString()) { open(SettingsDialog.YEARS) }
    SettingRow(Icons.Filled.Favorite, "Your reason to quit", p.reason.ifBlank { "Not set" }) { open(SettingsDialog.REASON) }
    SettingRow(
        Icons.Filled.Route, "Quit method",
        QuitMethod.entries.firstOrNull { it.name == p.method }?.label ?: QuitMethod.COLD_TURKEY.label,
    ) { open(SettingsDialog.METHOD) }
    SettingRow(Icons.Filled.Public, "Country", SupportDirectory.countryName(p.countryCode)) { open(SettingsDialog.COUNTRY) }
}

@Composable
private fun PrivacySection(enabled: Boolean, canLock: Boolean, onToggle: (Boolean) -> Unit, onOpenSecuritySettings: () -> Unit) {
    SectionHeader("Privacy & security")
    SwitchRow(
        icon = Icons.Filled.Fingerprint,
        title = "App lock",
        subtitle = if (canLock) "Ask for your fingerprint, face or screen lock when opening the app. Also hides the app in recent apps and blocks screenshots."
        else "Set up a screen lock (PIN, pattern, password or fingerprint) on your phone to use app lock.",
        checked = enabled,
        enabled = canLock || enabled,
        onChange = onToggle,
    )
    if (!canLock && !enabled) {
        TextButton(onClick = onOpenSecuritySettings, modifier = Modifier.padding(start = 56.dp)) { Text("Open security settings") }
    }
    ListItem(
        headlineContent = { Text("Your data is encrypted and never leaves this phone") },
        supportingContent = {
            Text("Your progress, journal, photos and voice notes are stored only on this device. There are no accounts and no cloud sync.")
        },
        leadingContent = { Icon(Icons.Filled.Lock, contentDescription = null) },
    )
}

@Composable
private fun NotificationsSection(
    p: UserPrefs,
    allowed: Boolean,
    onAllow: () -> Unit,
    onOpenSystem: () -> Unit,
    onUpdate: ((UserPrefs) -> UserPrefs) -> Unit,
    onPickTime: () -> Unit,
) {
    SectionHeader("Notifications")
    if (!allowed) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.NotificationsOff, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Notifications are off for Leave Smoke", style = MaterialTheme.typography.titleSmall)
                }
                Text("Allow notifications to get your check-in reminders and milestone celebrations.", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onAllow) { Text("Allow") }
                    TextButton(onClick = onOpenSystem) { Text("System settings") }
                }
            }
        }
    }
    SwitchRow(
        Icons.Filled.NotificationsActive, "Daily check-in reminder",
        "A gentle evening reminder to note your mood and cravings",
        p.dailyCheckinEnabled,
    ) { on -> onUpdate { it.copy(dailyCheckinEnabled = on) } }
    if (p.dailyCheckinEnabled) {
        SettingRow(Icons.Filled.Schedule, "Reminder time", formatClock(p.checkinHour, p.checkinMinute), onPickTime)
    }
    SwitchRow(
        Icons.Filled.EmojiEvents, "Milestones",
        "Celebrate health and money milestones as you reach them",
        p.milestoneNotificationsEnabled,
    ) { on -> onUpdate { it.copy(milestoneNotificationsEnabled = on) } }
    SwitchRow(
        Icons.Filled.TipsAndUpdates, "Risky-time nudges",
        "A short nudge before the times of day you usually get cravings",
        p.riskTimeNotificationsEnabled,
    ) { on -> onUpdate { it.copy(riskTimeNotificationsEnabled = on) } }
    if (allowed) {
        TextButton(onClick = onOpenSystem, modifier = Modifier.padding(start = 56.dp)) { Text("Open system notification settings") }
    }
}

@Composable
private fun DataSection(busy: Boolean, onExport: () -> Unit, onDelete: () -> Unit) {
    SectionHeader("Your data")
    ListItem(
        headlineContent = { Text("Export all data") },
        supportingContent = { Text("Save a copy of your cravings, slips, journal, NRT log and settings as a JSON file") },
        leadingContent = { Icon(Icons.Filled.Download, contentDescription = null) },
        trailingContent = { if (busy) CircularProgressIndicator(Modifier.size(24.dp)) },
        modifier = Modifier.clickable(enabled = !busy, onClick = onExport),
    )
    ListItem(
        headlineContent = { Text("Delete all data") },
        supportingContent = { Text("Permanently erase everything and start over") },
        leadingContent = { Icon(Icons.Filled.DeleteForever, contentDescription = null) },
        colors = ListItemDefaults.colors(
            headlineColor = MaterialTheme.colorScheme.error,
            leadingIconColor = MaterialTheme.colorScheme.error,
        ),
        modifier = Modifier.clickable(enabled = !busy, onClick = onDelete),
    )
}

@Composable
private fun AboutSection(version: String, onNavigate: (String) -> Unit, onOpen: (String) -> Unit) {
    SectionHeader("About")
    SettingRow(Icons.Filled.SupportAgent, "Get support", "Quitlines, crisis lines and tips") { onNavigate(Routes.RESOURCES) }
    ListItem(
        headlineContent = { Text("Leave Smoke") },
        supportingContent = { Text("Version $version") },
        leadingContent = { Icon(Icons.Filled.Info, contentDescription = null) },
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Medical disclaimer", style = MaterialTheme.typography.titleSmall)
            }
            Text(
                "Leave Smoke supports your quit journey but is not a medical device and does not give medical advice, " +
                    "diagnosis or treatment. Health timelines and estimates are general information from public health sources " +
                    "and will differ from person to person. Talk to a doctor or pharmacist before starting or changing nicotine " +
                    "replacement or stop-smoking medicines. In an emergency, call your local emergency number.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    Text(
        "Sources",
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
    )
    listOf(
        "World Health Organization (WHO): tobacco" to "https://www.who.int/health-topics/tobacco",
        "NHS: quit smoking" to "https://www.nhs.uk/better-health/quit-smoking/",
        "CDC: smoking and tobacco use" to "https://www.cdc.gov/tobacco/",
    ).forEach { (label, url) ->
        TextButton(onClick = { onOpen(url) }, modifier = Modifier.padding(start = 8.dp)) {
            Text(label)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SettingsDialogs(
    dialog: SettingsDialog?,
    p: UserPrefs,
    onDismiss: () -> Unit,
    update: ((UserPrefs) -> UserPrefs) -> Unit,
    updateNotifications: ((UserPrefs) -> UserPrefs) -> Unit,
    onDeleteAll: () -> Unit,
) {
    val zone = ZoneId.systemDefault()
    when (dialog) {
        null -> Unit
        SettingsDialog.NAME -> TextInputDialog(
            title = "Your name", initial = p.name, supporting = "Used to greet you. Optional.",
            validate = { it.trim().take(40) }, onDismiss = onDismiss,
        ) { v -> update { it.copy(name = v) } }
        SettingsDialog.QUIT_DATE -> {
            val initial = if (p.quitDateMillis > 0) Instant.ofEpochMilli(p.quitDateMillis).atZone(zone).toLocalDate() else LocalDate.now(zone)
            DateDialog(initial, onDismiss) { date -> update { it.copy(quitDateMillis = SettingsLogic.withDate(it.quitDateMillis, date, zone)) } }
        }
        SettingsDialog.QUIT_TIME -> {
            val t = if (p.quitDateMillis > 0) Instant.ofEpochMilli(p.quitDateMillis).atZone(zone).toLocalTime() else LocalTime.of(8, 0)
            TimeDialog("Quit time", t.hour, t.minute, onDismiss) { h, m ->
                update { it.copy(quitDateMillis = SettingsLogic.withTime(it.quitDateMillis, h, m, zone)) }
            }
        }
        SettingsDialog.CIGS -> TextInputDialog(
            title = "Cigarettes per day", initial = p.cigsPerDay.toString(), keyboardType = KeyboardType.Number,
            supporting = "How many you smoked on a typical day", errorText = "Enter a number from 1 to 100",
            validate = { SettingsLogic.parseInt(it, 1..100) }, onDismiss = onDismiss,
        ) { v -> update { it.copy(cigsPerDay = v) } }
        SettingsDialog.PRICE -> TextInputDialog(
            title = "Pack price (${p.currencyCode})", initial = p.packPrice.toString(), keyboardType = KeyboardType.Decimal,
            errorText = "Enter a price, for example 12.50",
            validate = { SettingsLogic.parsePrice(it) }, onDismiss = onDismiss,
        ) { v -> update { it.copy(packPrice = v) } }
        SettingsDialog.PACK -> TextInputDialog(
            title = "Cigarettes per pack", initial = p.packSize.toString(), keyboardType = KeyboardType.Number,
            errorText = "Enter a number from 1 to 100",
            validate = { SettingsLogic.parseInt(it, 1..100) }, onDismiss = onDismiss,
        ) { v -> update { it.copy(packSize = v) } }
        SettingsDialog.YEARS -> TextInputDialog(
            title = "Years smoked", initial = p.yearsSmoked.toString(), keyboardType = KeyboardType.Number,
            errorText = "Enter a number from 0 to 80",
            validate = { SettingsLogic.parseInt(it, 0..80) }, onDismiss = onDismiss,
        ) { v -> update { it.copy(yearsSmoked = v) } }
        SettingsDialog.REASON -> TextInputDialog(
            title = "Your reason to quit", initial = p.reason, singleLine = false,
            supporting = "We will show this back to you on hard days",
            validate = { it.trim().take(300) }, onDismiss = onDismiss,
        ) { v -> update { it.copy(reason = v) } }
        SettingsDialog.CURRENCY -> CurrencyDialog(p.currencyCode, onDismiss) { code -> update { it.copy(currencyCode = code) } }
        SettingsDialog.METHOD -> ChoiceDialog(
            title = "Quit method",
            options = QuitMethod.entries.map { it.name to it.label },
            selected = p.method,
            onDismiss = onDismiss,
        ) { m -> update { it.copy(method = m) } }
        SettingsDialog.COUNTRY -> ChoiceDialog(
            title = "Country",
            options = SupportDirectory.countryChoices,
            selected = SupportDirectory.forCountry(p.countryCode)?.code ?: "OTHER",
            onDismiss = onDismiss,
        ) { code -> update { it.copy(countryCode = code) } }
        SettingsDialog.CHECKIN_TIME -> TimeDialog("Check-in reminder", p.checkinHour, p.checkinMinute, onDismiss) { h, m ->
            updateNotifications { it.copy(checkinHour = h, checkinMinute = m) }
        }
        SettingsDialog.DELETE -> DeleteAllDialog(onDismiss, onDeleteAll)
    }
}

@Composable
private fun CurrencyDialog(current: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    var custom by rememberSaveable { mutableStateOf(false) }
    if (custom) {
        TextInputDialog(
            title = "Currency code", initial = current,
            supporting = "Three-letter code, for example EUR or JPY", errorText = "That is not a currency code we recognise",
            validate = { SettingsLogic.parseCurrency(it) }, onDismiss = onDismiss, onConfirm = onSelect,
        )
    } else {
        val options = (SettingsLogic.commonCurrencies + current).distinct().map { code ->
            code to (runCatching { "$code · " + java.util.Currency.getInstance(code).displayName }.getOrDefault(code))
        } + ("__other" to "Other currency…")
        ChoiceDialog("Currency", options, current, onDismiss) { v -> if (v == "__other") custom = true else onSelect(v) }
    }
}

@Composable
private fun DeleteAllDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    var understood by rememberSaveable { mutableStateOf(false) }
    val ok = understood && typed.trim().equals("DELETE", ignoreCase = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("Delete all data?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "This permanently erases your progress, cravings, slips, journal entries, photos, voice notes, NRT log, " +
                        "achievements, coach chat and settings. It cannot be undone. You may want to export your data first.",
                )
                Row(
                    Modifier.fillMaxWidth().toggleable(value = understood, role = Role.Checkbox, onValueChange = { understood = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = understood, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Text("I understand this cannot be undone")
                }
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    label = { Text("Type DELETE to confirm") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = ok,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            ) { Text("Delete everything") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
