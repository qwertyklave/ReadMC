package io.github.qwertyklave.readmc.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qwertyklave.readmc.core.designsystem.NocturneColors
import io.github.qwertyklave.readmc.core.designsystem.NocturneShapes
import io.github.qwertyklave.readmc.data.media.LocalCoverCache
import io.github.qwertyklave.readmc.player.PlayerUiState
import io.github.qwertyklave.readmc.ui.components.CoverArtwork

/**
 * D6 — Persistent Mini Player (64dp fixed height above bottom navigation).
 */
@Composable
fun MiniPlayerBar(
    state: PlayerUiState,
    coverCache: LocalCoverCache,
    onOpenFullPlayer: () -> Unit,
    onSeekBack: () -> Unit,
    onTogglePlayPause: () -> Unit
) {
    if (!state.hasActiveMedia) return

    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NocturneColors.Surface)
            .clickable(onClick = onOpenFullPlayer)
    ) {
        HorizontalDivider(thickness = 1.dp, color = NocturneColors.MiniPlayerBorder)
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
            color = NocturneColors.PrimaryAccent,
            trackColor = NocturneColors.SeekTrackInactive
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverArtwork(
                coverCache = coverCache,
                coverCacheKey = state.activeCoverKey,
                contentDescription = state.activeBookTitle,
                modifier = Modifier.size(44.dp),
                shape = NocturneShapes.MiniCover,
                iconSize = 22.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.activeBookTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = NocturneColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${state.activeFolderName} • ${state.currentTrackTitle}",
                    style = MaterialTheme.typography.bodySmall,
                    color = NocturneColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onSeekBack) {
                Icon(
                    imageVector = Icons.Outlined.Replay10,
                    contentDescription = "Geri sar",
                    tint = NocturneColors.SecondaryAccent
                )
            }
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(NocturneShapes.Pill)
                    .background(NocturneColors.PrimaryAccent)
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = if (state.isPlaying) "Duraklat" else "Oynat",
                    tint = NocturneColors.TextPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}
