package io.github.qwertyklave.readmc.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qwertyklave.readmc.core.designsystem.NocturneColors
import io.github.qwertyklave.readmc.core.designsystem.NocturneShapes
import io.github.qwertyklave.readmc.core.designsystem.NocturneTextStyles
import io.github.qwertyklave.readmc.data.db.entity.FileSourceType
import io.github.qwertyklave.readmc.ui.components.TimeFormatters

/**
 * D11 — Privacy & Security Screen.
 * Shows the 3 mandatory privacy pledges, SAF URI quota, and per-file + confirmed bulk revocation.
 */
@Composable
fun PrivacySecurityScreen(
    viewModel: SettingsViewModel,
    hasMiniPlayer: Boolean,
    onBack: () -> Unit
) {
    val grantedFiles by viewModel.grantedFiles.collectAsState()
    val quota by viewModel.quotaStatus.collectAsState()
    var confirmRevokeAll by remember { mutableStateOf(false) }

    val bottomPadding = if (hasMiniPlayer) 144.dp else 40.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NocturneColors.Background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Geri",
                        tint = NocturneColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Gizlilik ve Güvenlik",
                    style = MaterialTheme.typography.headlineSmall,
                    color = NocturneColors.TextPrimary
                )
            }
        }

        // ReadMC Privacy Commitment (3 mandatory pledges — Section 8.3)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = NocturneShapes.Card,
                color = NocturneColors.Surface
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "ReadMC Gizlilik Taahhüdü",
                        style = MaterialTheme.typography.titleMedium,
                        color = NocturneColors.TextPrimary
                    )
                    PrivacyPledgeRow(
                        icon = Icons.Outlined.CloudOff,
                        title = "İnternet kullanmaz",
                        subtitle = "Uygulamada INTERNET izni ve ağ bağlantısı kodu yoktur."
                    )
                    PrivacyPledgeRow(
                        icon = Icons.Outlined.FolderOff,
                        title = "Telefonunu taramaz",
                        subtitle = "Otomatik medya taraması veya arka plan dosya indeksleme yapılmaz."
                    )
                    PrivacyPledgeRow(
                        icon = Icons.Outlined.VerifiedUser,
                        title = "Yalnızca senin seçtiğin dosyalara erişir",
                        subtitle = "Dosyalara sadece sistem dosya seçicisi üzerinden salt-okunur erişilir. Erişimi veya kaydı kaldırdığında orijinal dosyan telefonundan silinmez."
                    )
                }
            }
        }

        // SAF URI Quota Meter
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = NocturneShapes.Card,
                color = NocturneColors.Surface
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Kalıcı Dosya İzni Kotası",
                            style = MaterialTheme.typography.titleMedium,
                            color = NocturneColors.TextPrimary
                        )
                        Text(
                            text = "${quota.activeCount} / ${quota.limit}",
                            style = NocturneTextStyles.CounterTabular,
                            color = if (quota.isNearLimit) NocturneColors.ErrorCoral else NocturneColors.SecondaryAccent
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { (quota.activeCount.toFloat() / quota.limit.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(NocturneShapes.Pill),
                        color = if (quota.isNearLimit) NocturneColors.ErrorCoral else NocturneColors.PrimaryAccent,
                        trackColor = NocturneColors.SeekTrackInactive
                    )
                }
            }
        }

        item {
            Text(
                text = "Erişim Verilen Dosyalar (${grantedFiles.size})",
                style = MaterialTheme.typography.titleMedium,
                color = NocturneColors.TextPrimary
            )
        }

        if (grantedFiles.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = NocturneShapes.Card,
                    color = NocturneColors.Surface
                ) {
                    Text(
                        text = "Henüz erişim verilmiş bir dosya yok.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NocturneColors.TextSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(grantedFiles, key = { it.id }) { item ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = NocturneShapes.Card,
                    color = NocturneColors.Surface
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = NocturneColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.displayFileName,
                                style = MaterialTheme.typography.bodySmall,
                                color = NocturneColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val modeLabel = if (item.sourceType == FileSourceType.APP_COPY) {
                                "Uygulama Kopyası"
                            } else {
                                if (item.isAccessible) "SAF Bağlı" else "Erişim Kaldırıldı / Eksik"
                            }
                            Text(
                                text = "$modeLabel • ${TimeFormatters.formatBytes(item.fileSizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (item.isAccessible) NocturneColors.SecondaryAccent else NocturneColors.ErrorCoral
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { viewModel.revokeSingleFileAccess(item) },
                            shape = NocturneShapes.Pill,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = NocturneColors.ErrorCoral)
                        ) {
                            Icon(Icons.Outlined.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Kaldır", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = { confirmRevokeAll = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .border(1.dp, NocturneColors.ErrorCoral, NocturneShapes.Pill),
                    shape = NocturneShapes.Pill,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NocturneColors.ErrorCoral)
                ) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Tüm Erişimleri Kaldır")
                }
            }
        }
    }

    if (confirmRevokeAll) {
        AlertDialog(
            onDismissRequest = { confirmRevokeAll = false },
            containerColor = NocturneColors.Surface,
            titleContentColor = NocturneColors.TextPrimary,
            textContentColor = NocturneColors.TextSecondary,
            title = { Text("Tüm SAF dosya erişimleri kaldırılsın mı?") },
            text = {
                Text("ReadMC'nin harici dosyalarınıza kalıcı okuma izinleri iptal edilir. Telefonunuzdaki orijinal dosyalar kesinlikle silinmez.")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.revokeAllSafAccess()
                    confirmRevokeAll = false
                }) {
                    Text("Tümünü Kaldır", color = NocturneColors.ErrorCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRevokeAll = false }) {
                    Text("Vazgeç", color = NocturneColors.SecondaryAccent)
                }
            }
        )
    }
}

@Composable
private fun PrivacyPledgeRow(icon: ImageVector, title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = NocturneColors.SecondaryAccent, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(title, style = MaterialTheme.typography.labelLarge, color = NocturneColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = NocturneColors.TextSecondary)
        }
    }
}
