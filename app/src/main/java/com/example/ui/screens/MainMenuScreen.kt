package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppVersionInfo
import com.example.model.ArenaId
import com.example.model.BotDifficulty
import com.example.model.PlayerSettings
import com.example.ui.components.AircraftPreviewCanvas
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldRepair
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.SkyDeep
import com.example.ui.theme.SkyGlass
import com.example.ui.theme.SkyPanel
import com.example.ui.theme.TeamAlphaColor
import com.example.ui.theme.TeamBetaColor
import com.example.ui.theme.VioletAnomaly

@Composable
fun MainMenuScreen(
    settings: PlayerSettings,
    practiceDialogVisible: Boolean,
    onNicknameChange: (String) -> Unit,
    onToggleAutoAim: (Boolean) -> Unit,
    onOpenOnline: () -> Unit,
    onCreateRoom: () -> Unit,
    onJoinRoom: () -> Unit,
    onOpenPractice: () -> Unit,
    onDismissPractice: () -> Unit,
    onStartPractice: (ArenaId, BotDifficulty, Int, Int, Int, Map<Int, Int>?) -> Unit,
    onOpenHangar: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "menu_idle")
    val animTime by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 6.283f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "idle_phase"
    )
    var showNicknameEditor by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(SkyDeep)) {
        Image(
            painter = painterResource(id = R.drawable.img_skyshift_hangar_bg),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xE8060D1E), Color(0xBB08142C), Color(0xCC060D1E))
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Hero & Active Aircraft Showcase
            Column(
                modifier = Modifier.weight(1.05f).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.tagline_menu),
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanElectric,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            color = EmeraldRepair.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, EmeraldRepair.copy(alpha = 0.65f))
                        ) {
                            Text(
                                text = "v${AppVersionInfo.CURRENT_VERSION_NAME} • Kode ${AppVersionInfo.CURRENT_VERSION_CODE}",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldRepair,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "SKYSHIFT ARENA",
                            style = MaterialTheme.typography.displayLarge,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = AppVersionInfo.RELEASE_BADGE,
                            style = MaterialTheme.typography.labelSmall,
                            color = GoldSolar,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                }

                Surface(
                    color = SkyGlass,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("ARMADA AKTIF", style = MaterialTheme.typography.labelSmall, color = GoldSolar)
                            Text(settings.selectedAircraft.displayName, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                            Text(
                                "${settings.selectedAircraft.abilityName} • ${settings.selectedAircraft.tagline}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        AircraftPreviewCanvas(
                            aircraft = settings.selectedAircraft,
                            timeSec = animTime,
                            isBoosting = true,
                            scale = 1.75f,
                            modifier = Modifier.size(88.dp)
                        )
                    }
                }

                // Pilot Callsign Bar (opens top-aligned editor so keyboard never obscures text) + Auto Aim Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { showNicknameEditor = true },
                        color = SkyGlass,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.2.dp, CyanElectric.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("btn_edit_nickname")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "NAMA PILOT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanElectric
                                )
                                Text(
                                    text = settings.nickname.ifBlank { "Pilot-01" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Ubah Nama Pilot",
                                tint = CyanElectric,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = { onToggleAutoAim(!settings.autoAim) },
                        color = if (settings.autoAim) CyanElectric.copy(alpha = 0.18f) else SkyGlass,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.2.dp,
                            if (settings.autoAim) CyanElectric else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.height(48.dp).testTag("card_auto_aim")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.GpsFixed,
                                contentDescription = "Auto Aim",
                                tint = if (settings.autoAim) CyanElectric else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "Auto Aim",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White
                                )
                                Text(
                                    text = if (settings.autoAim) "ON • Musuh Terdekat" else "OFF • Manual",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (settings.autoAim) CyanElectric else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.autoAim,
                                onCheckedChange = onToggleAutoAim,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = SkyDeep,
                                    checkedTrackColor = CyanElectric
                                ),
                                modifier = Modifier.testTag("switch_auto_aim")
                            )
                        }
                    }
                }
            }

            // Right Action Deck (Online + LAN + Practice + Hangar/Settings)
            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
            ) {
                MenuActionCard(
                    title = stringResource(R.string.menu_online_play),
                    subtitle = "Multiplayer internet real-time via Firebase",
                    icon = Icons.Default.Public,
                    accent = CyanElectric,
                    isPrimary = true,
                    testTag = "btn_online_play",
                    onClick = onOpenOnline
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    MenuActionCard(
                        title = stringResource(R.string.menu_create_room),
                        subtitle = "Host LAN Wi-Fi",
                        icon = Icons.Default.AddCircle,
                        accent = GoldSolar,
                        isPrimary = false,
                        testTag = "btn_create_room",
                        modifier = Modifier.weight(1f),
                        onClick = onCreateRoom
                    )
                    MenuActionCard(
                        title = stringResource(R.string.menu_join_room),
                        subtitle = "Gabung LAN / QR",
                        icon = Icons.Default.QrCodeScanner,
                        accent = GoldSolar,
                        isPrimary = false,
                        testTag = "btn_join_room",
                        modifier = Modifier.weight(1f),
                        onClick = onJoinRoom
                    )
                }
                MenuActionCard(
                    title = stringResource(R.string.menu_practice),
                    subtitle = "Latihan offline hingga 20 bot & tim custom",
                    icon = Icons.Default.FlightTakeoff,
                    accent = EmeraldRepair,
                    isPrimary = false,
                    testTag = "btn_practice",
                    onClick = onOpenPractice
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    MenuActionCard(
                        title = stringResource(R.string.menu_hangar),
                        subtitle = "5 pesawat & kemampuan",
                        icon = Icons.Default.AirplanemodeActive,
                        accent = VioletAnomaly,
                        isPrimary = false,
                        testTag = "btn_hangar",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenHangar
                    )
                    MenuActionCard(
                        title = stringResource(R.string.menu_settings),
                        subtitle = "Kontrol, grafis, update",
                        icon = Icons.Default.Settings,
                        accent = Color(0xFF94A9CC),
                        isPrimary = false,
                        testTag = "btn_settings",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenSettings
                    )
                }
            }
        }

        if (showNicknameEditor) {
            TopNicknameEditorOverlay(
                initialNickname = settings.nickname,
                onDismiss = { showNicknameEditor = false },
                onSave = { updated ->
                    val cleaned = updated.trim().ifBlank { "Pilot-01" }.take(16)
                    onNicknameChange(cleaned)
                    showNicknameEditor = false
                }
            )
        }
    }

    if (practiceDialogVisible) {
        PracticeConfigDialog(
            playerName = settings.nickname,
            onDismiss = onDismissPractice,
            onStart = onStartPractice
        )
    }
}

@Composable
private fun TopNicknameEditorOverlay(
    initialNickname: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    BackHandler { onDismiss() }
    var textValue by remember(initialNickname) {
        mutableStateOf(
            TextFieldValue(
                text = initialNickname,
                selection = TextRange(initialNickname.length)
            )
        )
    }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    // Top-aligned modal card ensures keyboard in landscape never covers the input field
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC8040814))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            color = SkyPanel,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.5.dp, CyanElectric),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Ubah Nama Panggilan Pilot",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        text = "${textValue.text.length}/16",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanElectric
                    )
                }

                OutlinedTextField(
                    value = textValue,
                    onValueChange = { next ->
                        val clipped = next.text.take(16)
                        textValue = next.copy(
                            text = clipped,
                            selection = TextRange(
                                next.selection.start.coerceAtMost(clipped.length),
                                next.selection.end.coerceAtMost(clipped.length)
                            )
                        )
                    },
                    label = { Text("Nama Pilot") },
                    singleLine = true,
                    trailingIcon = {
                        if (textValue.text.isNotEmpty()) {
                            IconButton(onClick = { textValue = TextFieldValue("") }) {
                                Icon(Icons.Default.Close, contentDescription = "Hapus Nama")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSave(textValue.text) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("input_nickname")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Batal")
                    }
                    Button(
                        onClick = { onSave(textValue.text) },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanElectric, contentColor = SkyDeep),
                        modifier = Modifier.height(48.dp).testTag("btn_save_nickname")
                    ) {
                        Text("Simpan Nama")
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    isPrimary: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (isPrimary) accent.copy(alpha = 0.22f) else SkyGlass,
        shape = RoundedCornerShape(11.dp),
        border = BorderStroke(if (isPrimary) 1.5.dp else 1.dp, accent.copy(alpha = if (isPrimary) 0.9f else 0.45f)),
        modifier = modifier.fillMaxWidth().testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(imageVector = icon, contentDescription = title, tint = accent, modifier = Modifier.size(20.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun PracticeConfigDialog(
    playerName: String,
    onDismiss: () -> Unit,
    onStart: (ArenaId, BotDifficulty, Int, Int, Int, Map<Int, Int>?) -> Unit
) {
    var selectedArena by remember { mutableStateOf(ArenaId.PRISMA_ARCHIPELAGO) }
    var difficulty by remember { mutableStateOf(BotDifficulty.SEDANG) }
    var botCount by remember { mutableIntStateOf(3) }
    var durationSec by remember { mutableIntStateOf(300) }
    var scoreLimit by remember { mutableIntStateOf(12) }
    var useCustomTeams by remember { mutableStateOf(false) }
    val customTeams = remember { mutableStateMapOf<Int, Int>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SkyPanel,
        title = { Text("Latihan Offline", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text("Pilih Arena (${ArenaId.entries.size} Latar)", style = MaterialTheme.typography.labelLarge, color = CyanElectric)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ArenaId.entries.forEach { arena ->
                        FilterChip(
                            selected = selectedArena == arena,
                            onClick = { selectedArena = arena },
                            label = { Text(arena.displayName, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Text(
                    text = selectedArena.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("Tingkat Kesulitan Bot", style = MaterialTheme.typography.labelLarge, color = GoldSolar)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotDifficulty.entries.forEach { diff ->
                        FilterChip(
                            selected = difficulty == diff,
                            onClick = { difficulty = diff },
                            label = { Text(diff.displayName) }
                        )
                    }
                }

                Text("Jumlah Bot: $botCount (Maks 20)", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = botCount.toFloat(),
                    onValueChange = { botCount = it.toInt().coerceIn(1, 20) },
                    valueRange = 1f..20f,
                    steps = 18
                )

                Text("Timer & Batas Skor", style = MaterialTheme.typography.labelLarge, color = CyanElectric)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        0 to "∞ Tanpa Batas",
                        180 to "3m",
                        300 to "5m",
                        420 to "7m"
                    ).forEach { (sec, label) ->
                        FilterChip(
                            selected = durationSec == sec,
                            onClick = { durationSec = sec },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0 to "Skor ∞", 12 to "Skor 12", 20 to "Skor 20").forEach { (lim, label) ->
                        FilterChip(
                            selected = scoreLimit == lim,
                            onClick = { scoreLimit = lim },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Text("Pengaturan Tim (Opsional)", style = MaterialTheme.typography.labelLarge, color = VioletAnomaly)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !useCustomTeams,
                        onClick = { useCustomTeams = false },
                        label = { Text("Default (Otomatis)", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = useCustomTeams,
                        onClick = { useCustomTeams = true },
                        label = { Text("Tim Custom", style = MaterialTheme.typography.labelSmall) }
                    )
                }

                if (useCustomTeams) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Ketuk untuk pindah Tim Biru / Merah",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { customTeams.clear() }) {
                            Text("Reset", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    val playerTeam = customTeams[1] ?: 0
                    PracticeTeamMemberRow(
                        label = "${playerName.ifBlank { "Anda" }} (Anda)",
                        team = playerTeam,
                        onToggle = { customTeams[1] = if (playerTeam == 0) 1 else 0 }
                    )

                    for (i in 0 until botCount) {
                        val botId = 100 + i
                        val defaultTeam = (i + 1) % 2
                        val botTeam = customTeams[botId] ?: defaultTeam
                        PracticeTeamMemberRow(
                            label = "Bot-${i + 1}",
                            team = botTeam,
                            onToggle = { customTeams[botId] = if (botTeam == 0) 1 else 0 }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val teamMap = if (useCustomTeams) {
                        buildMap<Int, Int> {
                            put(1, customTeams[1] ?: 0)
                            for (i in 0 until botCount) {
                                val botId = 100 + i
                                put(botId, customTeams[botId] ?: ((i + 1) % 2))
                            }
                        }
                    } else {
                        null
                    }
                    onStart(selectedArena, difficulty, botCount, durationSec, scoreLimit, teamMap)
                },
                modifier = Modifier.testTag("btn_start_practice")
            ) {
                Text("Mulai Latihan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@Composable
private fun PracticeTeamMemberRow(
    label: String,
    team: Int,
    onToggle: () -> Unit
) {
    val teamColor = if (team == 0) TeamAlphaColor else TeamBetaColor
    Surface(
        onClick = onToggle,
        color = Color(0xFF15254B),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, teamColor.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth().height(48.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Color.White)
            Surface(
                color = teamColor.copy(alpha = 0.22f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, teamColor)
            ) {
                Text(
                    text = if (team == 0) "Tim Biru" else "Tim Merah",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = teamColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}
