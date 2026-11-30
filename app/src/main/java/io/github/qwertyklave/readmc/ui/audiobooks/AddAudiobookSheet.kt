package io.github.qwertyklave.readmc.ui.audiobooks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qwertyklave.readmc.core.designsystem.NocturneColors
import io.github.qwertyklave.readmc.core.designsystem.NocturneShapes
import io.github.qwertyklave.readmc.data.preferences.ImportMode
import io.github.qwertyklave.readmc.data.repository.AudiobookRepository
import io.github.qwertyklave.readmc.ui.components.TimeFormatters

/**
 * D4 — SAF audiobook import options sheet:
 * - Single book vs multiple separate books vs merge multi-file into one book
 * - Link mode (SAF_LINK) vs Copy mode (APP_COPY) with quota/cloud guidance
 * - Live streaming copy progress & cancel button
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddAudiobookSheet(
    pending: PendingSafImport,
    progress: AudiobookRepository.ImportProgress?,
    onDismiss: () -> Unit,
    onCancelCopy: () -> Unit,
    onConfirmImport: (mergeAsSingleBook: Boolean, customMergedTitle: String?, importMode: ImportMode) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mergeAsSingle by remember(pending) { mutableStateOf(false) }
    var mergedTitle by remember(pending) {
        val first = pending.fileNames.firstOrNull()?.substringBeforeLast('.') ?: "Yeni Kitap"
        mutableStateOf(first)
    }
    var selectedMode by remember(pending) { mutableStateOf(pending.recommendedMode) }

    ModalBottomSheet(
        onDismissRequest = { if (progress == null) onDismiss() },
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
                text = if (pending.uris.size == 1) "Sesli Kitap Ekle" else "${pending.uris.size} Ses Dosyası Seçildi",
                style = MaterialTheme.typography.headlineSmall,
                color = NocturneColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = pending.fileNames.take(3).joinToString(", ") +
                    if (pending.fileNames.size > 3) " +${pending.fileNames.size - 3} dosya" else "",
                style = MaterialTheme.typography.bodySmall,
                color = NocturneColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (progress != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Kopyalanıyor (${progress.currentFileIndex}/${progress.totalFiles}): ${progress.currentFileName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NocturneColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                val fraction = if (progress.totalBytes > 0) {
                    (progress.bytesCopied.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                if (progress.totalBytes > 0) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = NocturneColors.PrimaryAccent,
                        trackColor = NocturneColors.SeekTrackInactive
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${TimeFormatters.formatBytes(progress.bytesCopied)} / ${TimeFormatters.formatBytes(progress.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = NocturneColors.TextSecondary
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = NocturneColors.PrimaryAccent,
                        trackColor = NocturneColors.SeekTrackInactive
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onCancelCopy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = NocturneShapes.Pill,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NocturneColors.ErrorCoral)
                ) {
                    Text("İptal Et")
                }
            } else {
                if (pending.uris.size > 1) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Ekleme Şekli",
                        style = MaterialTheme.typography.titleMedium,
                        color = NocturneColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OptionRow(
                        selected = !mergeAsSingle,
                        title = "Ayrı ayrı kitap olarak ekle",
                        subtitle = "Seçilen ${pending.uris.size} dosya klasöre ayrı kitaplar halinde eklenir.",
                        onClick = { mergeAsSingle = false }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OptionRow(
                        selected = mergeAsSingle,
                        title = "Tek kitabın parçaları olarak birleştir",
                        subtitle = "Tüm dosyalar tek kitap altında sıralı bölümler olarak çalınır.",
                        onClick = { mergeAsSingle = true }
                    )
                    if (mergeAsSingle) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = mergedTitle,
                            onValueChange = { if (it.length <= 160) mergedTitle = it },
                            singleLine = true,
                            label = { Text("Birleştirilen Kitap Adı") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = NocturneShapes.Cover,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NocturneColors.SecondaryAccent,
                                unfocusedBorderColor = NocturneColors.DividerSubtle,
                                focusedTextColor = NocturneColors.TextPrimary,
                                unfocusedTextColor = NocturneColors.TextPrimary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Dosya Depolama Modu",
                    style = MaterialTheme.typography.titleMedium,
                    color = NocturneColors.TextPrimary
                )
                if (pending.hasCloudUri || pending.quotaStatus.isNearLimit) {
                    Spacer(modifier = Modifier.height(6.dp))
                    val warnText = when {
                        pending.quotaStatus.isNearLimit ->
                            "Sistem kalıcı URI sınırı dolmak üzere (${pending.quotaStatus.activeCount}/${pending.quotaStatus.limit}). 'Uygulamaya Kopyala' önerilir."
                        else ->
                            "Bulut tabanlı sağlayıcı seçildi; çevrimdışı kesintisiz dinleme için 'Uygulamaya Kopyala' önerilir."
                    }
                    Text(
                        text = warnText,
                        style = MaterialTheme.typography.bodySmall,
                        color = NocturneColors.ErrorCoral,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(NocturneShapes.Badge)
                            .background(NocturneColors.ErrorContainerBg)
                            .border(1.dp, NocturneColors.ErrorCoral, NocturneShapes.Badge)
                            .padding(10.dp)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OptionRow(
                    selected = selectedMode == ImportMode.SAF_LINK,
                    title = "Bağla (Varsayılan)",
                    subtitle = "Dosya telefonunda yerinde kalır, ek alan kaplamaz.",
                    onClick = { selectedMode = ImportMode.SAF_LINK }
                )
                Spacer(modifier = Modifier.height(6.dp))
                OptionRow(
                    selected = selectedMode == ImportMode.APP_COPY,
                    title = "Uygulamaya Kopyala",
                    subtitle = "Dosya uygulama alanına kopyalanır; URI sınırından etkilenmez.",
                    onClick = { selectedMode = ImportMode.APP_COPY }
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
                        Text("Vazgeç")
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = {
                            onConfirmImport(
                                mergeAsSingle,
                                if (mergeAsSingle) mergedTitle else null,
                                selectedMode
                            )
                        },
                        shape = NocturneShapes.Pill,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NocturneColors.PrimaryAccent,
                            contentColor = NocturneColors.TextPrimary
                        )
                    ) {
                        Text("Ekle")
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun OptionRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(NocturneShapes.Cover)
            .background(if (selected) NocturneColors.SurfaceContainerHigh else NocturneColors.Background.copy(alpha = 0.45f))
            .border(
                width = 1.dp,
                color = if (selected) NocturneColors.SecondaryAccent else NocturneColors.DividerSubtle,
                shape = NocturneShapes.Cover
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = NocturneColors.SecondaryAccent,
                unselectedColor = NocturneColors.TextSecondary
            )
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = NocturneColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = NocturneColors.TextSecondary
            )
        }
    }
}
