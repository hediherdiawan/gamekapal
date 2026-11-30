package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.MatchSummary
import com.example.ui.SessionRole
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.SkyDeep
import com.example.ui.theme.SkyPanel
import com.example.ui.theme.TeamAlphaColor
import com.example.ui.theme.TeamBetaColor
import com.example.ui.theme.VioletAnomaly

@Composable
fun MatchSummaryScreen(
    summary: MatchSummary,
    role: SessionRole,
    onRematch: () -> Unit,
    onExitToMenu: () -> Unit
) {
    BackHandler { onExitToMenu() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkyDeep)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = summary.winnerTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (summary.isDraw) GoldSolar else CyanElectric
                )
                Text(
                    text = "${summary.mode.displayName} • ${summary.arena.displayName}${if (summary.wasOvertime) " • Lewat Overtime" else ""}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (summary.mode.isTeamBased) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("TIM BIRU: ${summary.teamAlphaScore}", style = MaterialTheme.typography.titleLarge, color = TeamAlphaColor)
                    Text("TIM MERAH: ${summary.teamBetaScore}", style = MaterialTheme.typography.titleLarge, color = TeamBetaColor)
                }
            }
        }

        // Scoreboard table
        Surface(
            color = SkyPanel,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                    Text("PILOT", style = MaterialTheme.typography.labelSmall, color = GoldSolar, modifier = Modifier.weight(1.8f))
                    Text("PESAWAT", style = MaterialTheme.typography.labelSmall, color = GoldSolar, modifier = Modifier.weight(1.1f))
                    Text("SKOR", style = MaterialTheme.typography.labelSmall, color = GoldSolar, modifier = Modifier.weight(0.7f))
                    Text("ELIM", style = MaterialTheme.typography.labelSmall, color = GoldSolar, modifier = Modifier.weight(0.7f))
                    Text("BANTUAN", style = MaterialTheme.typography.labelSmall, color = GoldSolar, modifier = Modifier.weight(0.8f))
                    Text("ANOMALI", style = MaterialTheme.typography.labelSmall, color = GoldSolar, modifier = Modifier.weight(0.8f))
                }
                summary.playerResults.forEach { p ->
                    Surface(
                        color = Color(0xFF15254B),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.weight(1.8f))
                            Text(p.aircraft.displayName, style = MaterialTheme.typography.bodyMedium, color = Color(p.aircraft.accentHex), modifier = Modifier.weight(1.1f))
                            Text("${p.score}", style = MaterialTheme.typography.labelLarge, color = CyanElectric, modifier = Modifier.weight(0.7f))
                            Text("${p.eliminations}", style = MaterialTheme.typography.labelMedium, color = Color.White, modifier = Modifier.weight(0.7f))
                            Text("${p.assists}", style = MaterialTheme.typography.labelMedium, color = Color.White, modifier = Modifier.weight(0.8f))
                            Text("${p.transformationsUsed}", style = MaterialTheme.typography.labelMedium, color = VioletAnomaly, modifier = Modifier.weight(0.8f))
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            OutlinedButton(
                onClick = onExitToMenu,
                modifier = Modifier.height(48.dp).testTag("summary_menu")
            ) {
                Text("Keluar ke Menu")
            }
            if (role == SessionRole.LAN_HOST || role == SessionRole.ONLINE_HOST || role == SessionRole.PRACTICE) {
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = onRematch,
                    colors = ButtonDefaults.buttonColors(containerColor = CyanElectric, contentColor = SkyDeep),
                    modifier = Modifier.height(48.dp).testTag("summary_rematch")
                ) {
                    Text(
                        if (role == SessionRole.LAN_HOST || role == SessionRole.ONLINE_HOST) {
                            "Pertandingan Ulang (Lobi)"
                        } else {
                            "Main Lagi"
                        }
                    )
                }
            }
        }
    }
}
