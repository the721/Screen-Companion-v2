package com.screencompanions.app.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.screencompanions.app.R
import com.screencompanions.app.data.CompanionPreferences
import com.screencompanions.app.data.CompanionSettings
import com.screencompanions.app.engine.CharacterPack
import com.screencompanions.app.engine.CharacterRegistry
import com.screencompanions.app.model.StageCommand
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class InstalledAppItem(
    val label: String,
    val packageName: String
)

class MainActivity : ComponentActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val preferences = CompanionPreferences(applicationContext)

        setContent {
            HangarTheme {
                HangarControlScreen(
                    preferences = preferences,
                    onOpenAccessibilitySettings = ::openAccessibilitySettings,
                    onOpenAppDetailsSettings = ::openAppDetailsSettings,
                    onTestIconJumpOnHome = ::launchHomeAndTriggerIconJump
                )
            }
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
    }

    private fun openAppDetailsSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
    }

    private fun launchHomeAndTriggerIconJump() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(homeIntent) }
        mainHandler.postDelayed({
            CompanionRuntimeBus.sendCommand(StageCommand.HopToRandomIcon)
        }, 480L)
    }
}

@Composable
private fun HangarControlScreen(
    preferences: CompanionPreferences,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit,
    onTestIconJumpOnHome: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val settings by preferences.settingsFlow.collectAsStateWithLifecycle(
        initialValue = CompanionSettings()
    )
    val serviceConnected by CompanionRuntimeBus.serviceConnected.collectAsStateWithLifecycle()
    val visibilityState by CompanionRuntimeBus.visibilityState.collectAsStateWithLifecycle()
    val homePackage by CompanionRuntimeBus.detectedHomePackage.collectAsStateWithLifecycle()
    val liveLedges by CompanionRuntimeBus.detectedLedges.collectAsStateWithLifecycle()

    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var showQuietAppDialog by remember { mutableStateOf(false) }

    LaunchedEffect(homePackage) {
        installedApps = withContext(Dispatchers.IO) {
            queryLaunchableApps(
                pm = context.packageManager,
                selfPackage = context.packageName,
                homeLauncherPackage = homePackage
            )
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            HangarHeaderBanner()

            OverlayStatusCard(
                serviceConnected = serviceConnected,
                statusLabel = visibilityState.statusLabel,
                homePackage = homePackage,
                liveLedgeCount = liveLedges.size,
                manualPaused = settings.manualPaused,
                onToggleManualPause = { paused ->
                    CompanionRuntimeBus.setManualPaused(paused)
                    scope.launch { preferences.setManualPaused(paused) }
                },
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onOpenAppDetailsSettings = onOpenAppDetailsSettings
            )

            FlightDeckTriggersCard(
                enabled = serviceConnected && !settings.manualPaused && settings.enabledCharacterIds.isNotEmpty(),
                onWaveNow = { CompanionRuntimeBus.sendCommand(StageCommand.TriggerWave) },
                onFlyBiplaneNow = { CompanionRuntimeBus.sendCommand(StageCommand.TriggerBiplane) },
                onJumpHomeIcons = onTestIconJumpOnHome
            )

            CastRosterCard(
                packs = CharacterRegistry.availablePacks,
                enabledIds = settings.enabledCharacterIds,
                onToggleCharacter = { id, enabled ->
                    scope.launch { preferences.toggleCharacterEnabled(id, enabled) }
                }
            )

            BehaviorTuningCard(
                settings = settings,
                onScaleCommitted = { scale ->
                    scope.launch { preferences.setCharacterScale(scale) }
                },
                onEnergyCommitted = { energy ->
                    scope.launch { preferences.setActivityEnergy(energy) }
                },
                onBiplaneMinutesCommitted = { mins ->
                    scope.launch { preferences.setBiplaneIntervalMinutes(mins) }
                }
            )

            QuietAppsCard(
                quietPackages = settings.quietPackages,
                installedApps = installedApps,
                onOpenPicker = { showQuietAppDialog = true },
                onRemovePackage = { pkg ->
                    scope.launch { preferences.toggleQuietPackage(pkg, false) }
                }
            )

            Spacer(modifier = Modifier.height(72.dp))
        }
    }

    if (showQuietAppDialog) {
        QuietAppPickerDialog(
            installedApps = installedApps,
            quietPackages = settings.quietPackages,
            onToggleApp = { pkg, shouldMute ->
                scope.launch { preferences.toggleQuietPackage(pkg, shouldMute) }
            },
            onDismiss = { showQuietAppDialog = false }
        )
    }
}

@Composable
private fun HangarHeaderBanner() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.secondary)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0xFF2B4C7E)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = "Ace Pilot Emblem",
                modifier = Modifier.size(54.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "COMPANION HANGAR",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
            Text(
                text = "100% Offline Passthrough Screen Cast",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFD6E3FF)
            )
        }
    }
}

@Composable
private fun OverlayStatusCard(
    serviceConnected: Boolean,
    statusLabel: String,
    homePackage: String,
    liveLedgeCount: Int,
    manualPaused: Boolean,
    onToggleManualPause: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    !serviceConnected -> Color(0xFFE76F51)
                                    manualPaused -> Color(0xFFE9C46A)
                                    else -> Color(0xFF2A9D8F)
                                }
                            )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (serviceConnected) "Overlay Service Connected" else "Overlay Setup Needed",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (serviceConnected) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (manualPaused) "Paused" else "Active",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = !manualPaused,
                            onCheckedChange = { shouldRun -> onToggleManualPause(!shouldRun) }
                        )
                    }
                }
            }

            if (serviceConnected) {
                Text(
                    text = "Stage State: $statusLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = buildString {
                        append("Home Launcher: ")
                        append(homePackage.ifEmpty { "Auto-detecting..." })
                        if (liveLedgeCount > 0) {
                            append(" • $liveLedgeCount live icon ledges")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "On Android 13+, sideloaded APKs lock Accessibility until you allow restricted settings once in App Info:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onOpenAppDetailsSettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("1. Open App Info (⋮ → Allow Restricted Settings)")
                }
                Button(
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("2. Enable \"Screen Companions Overlay\"")
                }
            }
        }
    }
}

@Composable
private fun FlightDeckTriggersCard(
    enabled: Boolean,
    onWaveNow: () -> Unit,
    onFlyBiplaneNow: () -> Unit,
    onJumpHomeIcons: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Flight Deck — Instant Test Actions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Test behaviors immediately on this screen, or jump straight to your Home Screen to watch shortcut platforming.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onWaveNow,
                    enabled = enabled,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Wave Now")
                }
                Button(
                    onClick = onFlyBiplaneNow,
                    enabled = enabled,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Fly Biplane")
                }
            }

            OutlinedButton(
                onClick = onJumpHomeIcons,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Go Home & Jump Across Shortcuts")
            }
        }
    }
}

@Composable
private fun CastRosterCard(
    packs: List<CharacterPack>,
    enabledIds: Set<String>,
    onToggleCharacter: (String, Boolean) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Cast Roster (${enabledIds.size}/${packs.size} Active)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            packs.forEachIndexed { index, pack ->
                val manifest = pack.manifest
                val isEnabled = manifest.id in enabledIds

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        if (manifest.id == "ace_aviator") {
                            Image(
                                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                                contentDescription = manifest.displayName,
                                modifier = Modifier.size(46.dp)
                            )
                        } else {
                            Text(
                                text = manifest.displayName.take(2).uppercase(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${index + 1}. ${manifest.displayName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = manifest.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { checked -> onToggleCharacter(manifest.id, checked) }
                    )
                }

                if (index < packs.lastIndex) {
                    HorizontalDivider()
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .background(MaterialTheme.colorScheme.background)
                    .padding(12.dp)
            ) {
                Text(
                    text = "+ Next Cast Slot Ready — drop new CharacterPack modules into CharacterRegistry one at a time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BehaviorTuningCard(
    settings: CompanionSettings,
    onScaleCommitted: (Float) -> Unit,
    onEnergyCommitted: (Float) -> Unit,
    onBiplaneMinutesCommitted: (Int) -> Unit
) {
    var scaleDraft by remember(settings.characterScale) {
        mutableFloatStateOf(settings.characterScale)
    }
    var energyDraft by remember(settings.activityEnergy) {
        mutableFloatStateOf(settings.activityEnergy)
    }
    var biplaneDraft by remember(settings.biplaneIntervalMinutes) {
        mutableFloatStateOf(settings.biplaneIntervalMinutes.toFloat())
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Flight & Behavior Tuning",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Character & Biplane Size", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "${((scaleDraft * 100f).roundToInt())}%",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = scaleDraft,
                    onValueChange = { scaleDraft = it },
                    onValueChangeFinished = { onScaleCommitted(scaleDraft) },
                    valueRange = 0.75f..2.0f
                )
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Roam & Jump Energy", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "${((energyDraft * 100f).roundToInt())}%",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = energyDraft,
                    onValueChange = { energyDraft = it },
                    onValueChangeFinished = { onEnergyCommitted(energyDraft) },
                    valueRange = 0.5f..2.0f
                )
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Biplane Flyby Every", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "~${biplaneDraft.roundToInt()} min",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = biplaneDraft,
                    onValueChange = { biplaneDraft = it },
                    onValueChangeFinished = { onBiplaneMinutesCommitted(biplaneDraft.roundToInt()) },
                    valueRange = 2f..30f
                )
            }
        }
    }
}

@Composable
private fun QuietAppsCard(
    quietPackages: Set<String>,
    installedApps: List<InstalledAppItem>,
    onOpenPicker: () -> Unit,
    onRemovePackage: (String) -> Unit
) {
    val labelMap = remember(installedApps) {
        installedApps.associate { it.packageName to it.label }
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Quiet App Rules (${quietPackages.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Full-screen apps and videos already hide companions automatically. Add any extra apps here where you always want a clear screen.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (quietPackages.isNotEmpty()) {
                quietPackages.sorted().forEach { pkg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = labelMap[pkg] ?: pkg,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (labelMap.containsKey(pkg)) {
                                Text(
                                    text = pkg,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        TextButton(onClick = { onRemovePackage(pkg) }) {
                            Text("Remove")
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onOpenPicker,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Choose Quiet Apps")
            }
        }
    }
}

@Composable
private fun QuietAppPickerDialog(
    installedApps: List<InstalledAppItem>,
    quietPackages: Set<String>,
    onToggleApp: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }

    val filteredApps = remember(installedApps, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            installedApps
        } else {
            installedApps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Quiet Apps") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search apps...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                ) {
                    items(filteredApps, key = { it.packageName }) { app ->
                        val isQuiet = app.packageName in quietPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleApp(app.packageName, !isQuiet) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isQuiet,
                                onCheckedChange = { checked -> onToggleApp(app.packageName, checked) }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

private fun queryLaunchableApps(
    pm: PackageManager,
    selfPackage: String,
    homeLauncherPackage: String
): List<InstalledAppItem> {
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolves = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(
            launcherIntent,
            PackageManager.ResolveInfoFlags.of(0L)
        )
    } else {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(launcherIntent, 0)
    }

    return resolves
        .mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == selfPackage || pkg == homeLauncherPackage) return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
            InstalledAppItem(label = label, packageName = pkg)
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}
