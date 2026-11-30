package io.github.qwertyklave.readmc.ui.audiobooks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.qwertyklave.readmc.core.designsystem.NocturneColors
import io.github.qwertyklave.readmc.core.designsystem.NocturneShapes

/**
 * D2 — Create / Rename Folder modal bottom sheet styled with Nocturne tokens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateOrRenameFolderSheet(
    title: String,
    initialName: String = "",
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(initialName) { mutableStateOf(initialName) }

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
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = NocturneColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Her klasör kendi kitap sırasını ve kaldığı dinleme konumunu bağımsız olarak saklar.",
                style = MaterialTheme.typography.bodySmall,
                color = NocturneColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 120) name = it },
                singleLine = true,
                label = { Text("Klasör Adı") },
                placeholder = { Text("Örn. Harry Potter, Orta Dünya...") },
                modifier = Modifier.fillMaxWidth(),
                shape = NocturneShapes.Cover,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NocturneColors.SecondaryAccent,
                    unfocusedBorderColor = NocturneColors.DividerSubtle,
                    focusedTextColor = NocturneColors.TextPrimary,
                    unfocusedTextColor = NocturneColors.TextPrimary,
                    focusedLabelColor = NocturneColors.SecondaryAccent,
                    unfocusedLabelColor = NocturneColors.TextSecondary,
                    cursorColor = NocturneColors.SecondaryAccent
                )
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = NocturneShapes.Pill,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NocturneColors.SecondaryAccent)
                ) {
                    Text("Vazgeç")
                }
                Spacer(modifier = Modifier.width(12.dp))
                Button(
                    onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                    enabled = name.isNotBlank(),
                    shape = NocturneShapes.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NocturneColors.PrimaryAccent,
                        contentColor = NocturneColors.TextPrimary
                    )
                ) {
                    Text(confirmLabel)
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
