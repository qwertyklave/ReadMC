package io.github.qwertyklave.readmc.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.qwertyklave.readmc.core.designsystem.NocturneColors
import io.github.qwertyklave.readmc.core.designsystem.NocturneShapes

/**
 * D12 — Notification Permission Explanation Sheet (Android 13+ POST_NOTIFICATIONS).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationPermissionSheet(
    onGrantClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NocturneColors.Surface,
        contentColor = NocturneColors.TextPrimary,
        scrimColor = NocturneColors.ModalScrim
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.NotificationsActive,
                    contentDescription = null,
                    tint = NocturneColors.SecondaryAccent,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Medya Oynatma Bildirimi",
                    style = MaterialTheme.typography.headlineSmall,
                    color = NocturneColors.TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "ReadMC, kilit ekranında ve bildirim panelinde Oynat/Duraklat ve Geri/İleri kontrollerini gösterebilmek için bildirim izni ister. İzni vermeseniz bile sesli kitap dinlemeye devam edebilirsiniz.",
                style = MaterialTheme.typography.bodyMedium,
                color = NocturneColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = NocturneShapes.Pill,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NocturneColors.SecondaryAccent)
                ) {
                    Text("Şimdi Değil")
                }
                Spacer(modifier = Modifier.width(12.dp))
                Button(
                    onClick = onGrantClick,
                    shape = NocturneShapes.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NocturneColors.PrimaryAccent,
                        contentColor = NocturneColors.TextPrimary
                    )
                ) {
                    Text("İzin Ver")
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
