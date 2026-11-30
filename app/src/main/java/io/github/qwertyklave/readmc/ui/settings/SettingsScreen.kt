package io.github.qwertyklave.readmc.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.qwertyklave.readmc.BuildConfig
import io.github.qwertyklave.readmc.core.designsystem.NocturneColors
import io.github.qwertyklave.readmc.core.designsystem.NocturneShapes
import io.github.qwertyklave.readmc.core.designsystem.NocturneTextStyles
import io.github.qwertyklave.readmc.data.preferences.ImportMode
import io.github.qwertyklave.readmc.data.preferences.ReaderFontType
import io.github.qwertyklave.readmc.data.preferences.ReaderThemeMode
import io.github.qwertyklave.readmc.ui.components.TimeFormatters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * D10 — Settings Screen (Oynatma, Okuyucu Varsayılanları, Kitaplık & Veri, Pil, Gizlilik).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    hasMiniPlayer: Boolean,
    onOpenPrivacyScreen: () -> Unit
) {
    val context = LocalContext.current
    val prefs by viewModel.userPreferences.collectAsState()
    val storage by viewModel.storageSummary.collectAsState()
    val quota by viewModel.quotaStatus.collectAsState()
    val pendingRelink by viewModel.pendingRelinkCandidates.collectAsState()

    var showStorageDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshDiagnostics()
    }

    val backupCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) viewModel.exportBackup(uri)
    }

    val backupRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.importBackup(uri)
    }

    val relinkFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.scanForRelinkMatches(uris)
    }

    val bottomPadding = if (hasMiniPlayer) 144.dp else 96.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NocturneColors.Background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Ayarlar",
                    style = MaterialTheme.typography.headlineMedium,
                    color = NocturneColors.TextPrimary
                )
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = NocturneTextStyles.CounterTabular,
                    color = NocturneColors.TextSecondary
                )
            }
        }

        // Local Storage Status Card (D10)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = NocturneShapes.Card,
                color = NocturneColors.Surface
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = NocturneColors.SecondaryAccent,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Yerel Depolama Modu",
                            style = MaterialTheme.typography.titleMedium,
                            color = NocturneColors.TextPrimary
                        )
                        Text(
                            text = "Tüm okuma ve dinleme verileri yalnızca cihazınızda saklanır.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NocturneColors.TextSecondary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(NocturneShapes.Pill)
                            .background(NocturneColors.PrimaryAccent)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("Aktif", style = MaterialTheme.typography.labelSmall, color = NocturneColors.TextPrimary)
                    }
                }
            }
        }

        // Oynatma Ayarları (Section 8.1 & D10)
        item {
            SectionTitle("Oynatma Ayarları")
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = NocturneShapes.Card,
                color = NocturneColors.Surface
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SettingChipGroup(
                        title = "Geri Atlama Süresi",
                        options = listOf(10 to "10 sn", 15 to "15 sn", 30 to "30 sn"),
                        selected = prefs.rewindSeconds,
                        onSelect = { viewModel.setRewindSeconds(it) }
                    )
                    SettingChipGroup(
                        title = "İleri Atlama Süresi",
                        options = listOf(10 to "10 sn", 15 to "15 sn", 30 to "30 sn"),
                        selected = prefs.forwardSeconds,
                        onSelect = { viewModel.setForwardSeconds(it) }
                    )
                    SettingChipGroup(
                        title = "Varsayılan Oynatma Hızı",
                        options = listOf(0.8f to "0.8x", 1.0f to "1.0x", 1.25f to "1.25x", 1.5f to "1.5x", 2.0f to "2.0x"),
                        selected = prefs.defaultPlaybackSpeed,
                        onSelect = { viewModel.setDefaultSpeed(it) }
                    )
                    SettingChipGroup(
                        title = "Devam Ederken Geri Sar",
                        options = listOf(0 to "Kapalı", 3 to "3 sn", 5 to "5 sn", 10 to "10 sn"),
                        selected = prefs.smartRewindOnResumeSeconds,
                        onSelect = { viewModel.setSmartRewindSeconds(it) }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Kitap bitince sıradakine geç", style = MaterialTheme.typography.bodyMedium, color = NocturneColors.TextPrimary)
                            Text("Klasördeki bir sonraki kitabı otomatik başlatır.", style = MaterialTheme.typography.bodySmall, color = NocturneColors.TextSecondary)
                        }
                        Switch(
                            checked = prefs.autoPlayNextBook,
                            onCheckedChange = { viewModel.setAutoPlayNextBook(it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = NocturneColors.PrimaryAccent, checkedThumbColor = NocturneColors.SecondaryAccent)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Son Uygulamalardan Kaldırıldığında", style = MaterialTheme.typography.bodyMedium, color = NocturneColors.TextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoicePill(
                                label = "Durdur (Varsayılan)",
                                selected = !prefs.continueOnTaskRemoved,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.setContinueOnTaskRemoved(false) }
                            )
                            ChoicePill(
                                label = "Çalmaya devam et",
                                selected = prefs.continueOnTaskRemoved,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.setContinueOnTaskRemoved(true) }
                            )
                        }
                    }
                }
            }
        }

        // Okuyucu & İçe Aktarma Varsayılanları
        item {
            SectionTitle("Okuyucu ve İçe Aktarma")
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = NocturneShapes.Card,
                color = NocturneColors.Surface
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SettingChipGroup(
                        title = "Varsayılan Okuyucu Yazı Tipi",
                        options = listOf(ReaderFontType.SERIF to "Serif", ReaderFontType.SANS to "Inter Sans"),
                        selected = prefs.readerFontType,
                        onSelect = { viewModel.setReaderFontType(it) }
                    )
                    SettingChipGroup(
                        title = "Varsayılan Okuyucu Teması",
                        options = listOf(
                            ReaderThemeMode.NIGHT_GREEN to "Gece Yeşili",
                            ReaderThemeMode.BLACK to "Siyah",
                            ReaderThemeMode.SEPIA to "Sepya",
                            ReaderThemeMode.WHITE to "Beyaz"
                        ),
                        selected = prefs.readerTheme,
                        onSelect = { viewModel.setReaderTheme(it) }
                    )
                    SettingChipGroup(
                        title = "Varsayılan Dosya Ekleme Modu",
                        options = listOf(
                            ImportMode.SAF_LINK to "Bağla (Yer kaplamaz)",
                            ImportMode.APP_COPY to "Uygulamaya Kopyala"
                        ),
                        selected = prefs.defaultImportMode,
                        onSelect = { viewModel.setDefaultImportMode(it) }
                    )
                }
            }
        }

        // Kitaplık ve Veri (Section 4.4 & 8.2)
        item {
            SectionTitle("Kitaplık ve Veri")
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = NocturneShapes.Card,
                color = NocturneColors.Surface
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    SettingsActionRow(
                        icon = Icons.Outlined.Backup,
                        title = "Kitaplığı Yedekle",
                        subtitle = "Klasörleri, sıraları ve kaldığın yerleri JSON olarak dışa aktar",
                        onClick = {
                            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                            backupCreateLauncher.launch("ReadMC_Yedek_$stamp.json")
                        }
                    )
                    SettingsActionRow(
                        icon = Icons.Outlined.Restore,
                        title = "Yedekten Geri Yükle",
                        subtitle = "Doğrulanmış JSON yedeğinden kitaplığını geri yükle",
                        onClick = { backupRestoreLauncher.launch(arrayOf("application/json", "*/*")) }
                    )
                    SettingsActionRow(
                        icon = Icons.Outlined.Link,
                        title = "Eksik Dosyaları Yeniden Bağla",
                        subtitle = "Yedek veya taşınma sonrası erişilemeyen dosyaları seçerek eşleştir",
                        onClick = { relinkFilesLauncher.launch(arrayOf("*/*")) }
                    )
                    SettingsActionRow(
                        icon = Icons.Outlined.Storage,
                        title = "Depolama Kullanımı",
                        subtitle = "Uygulama alanı: ${TimeFormatters.formatBytes(storage.totalAppBytes)} • URI: ${quota.activeCount}/${quota.limit}",
                        onClick = { showStorageDialog = true }
                    )
                }
            }
        }

        // Gizlilik, Pil ve Veri Kalıcılığı Uyarısı
        item {
            SectionTitle("Gizlilik ve Pil")
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = NocturneShapes.Card,
                color = NocturneColors.Surface
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    SettingsActionRow(
                        icon = Icons.Outlined.Security,
                        title = "Gizlilik ve Güvenlik",
                        subtitle = "Bağlı dosyaları yönet, erişimleri kaldır (${quota.activeCount}/${quota.limit})",
                        onClick = onOpenPrivacyScreen
                    )
                    SettingsActionRow(
                        icon = Icons.Outlined.BatterySaver,
                        title = "Pil ve Arka Plan Ayarları (Sistem)",
                        subtitle = "One UI / sistem pil kısıtlamasını kaldırmak için sistem ayarını açar",
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            }
                            context.startActivity(intent)
                        }
                    )
                }
            }
        }

        // Mandatory Uninstall vs Update Notice (Section 4.4)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(NocturneShapes.Card)
                    .background(NocturneColors.SurfaceContainerHigh)
                    .border(1.dp, NocturneColors.DividerSubtle, NocturneShapes.Card)
                    .padding(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = NocturneColors.SecondaryAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Uygulamayı kaldırırsan uygulama içindeki kayıtların silinir. Normal APK güncellemesinde kitaplığın ve kaldığın yerler korunur.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NocturneColors.TextPrimary
                )
            }
        }
    }

    if (showStorageDialog) {
        AlertDialog(
            onDismissRequest = { showStorageDialog = false },
            containerColor = NocturneColors.Surface,
            titleContentColor = NocturneColors.TextPrimary,
            textContentColor = NocturneColors.TextSecondary,
            title = { Text("Depolama Kullanımı") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Kopyalanan kitap dosyaları: ${TimeFormatters.formatBytes(storage.importedFilesBytes)}")
                    Text("Yerel kapak önbelleği: ${TimeFormatters.formatBytes(storage.coverCacheBytes)}")
                    Text("Veritabanı: ${TimeFormatters.formatBytes(storage.databaseBytes)}")
                    Text("Toplam ReadMC alanı: ${TimeFormatters.formatBytes(storage.totalAppBytes)}", color = NocturneColors.TextPrimary)
                    Text("Cihazda boş alan: ${TimeFormatters.formatBytes(storage.availableBytes)}")
                    Text("Kalıcı SAF URI kotası: ${quota.activeCount} / ${quota.limit}")
                }
            },
            confirmButton = {
                TextButton(onClick = { showStorageDialog = false }) {
                    Text("Kapat", color = NocturneColors.SecondaryAccent)
                }
            }
        )
    }

    if (pendingRelink.isNotEmpty()) {
        val selectedIds = remember(pendingRelink) {
            mutableStateListOf<String>().apply { addAll(pendingRelink.map { it.id }) }
        }
        AlertDialog(
            onDismissRequest = { viewModel.dismissAmbiguousRelinks() },
            containerColor = NocturneColors.Surface,
            titleContentColor = NocturneColors.TextPrimary,
            textContentColor = NocturneColors.TextSecondary,
            title = { Text("Eşleşmeleri Onayla") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Aşağıdaki dosyalar ad veya boyutla kısmen eşleşti. Bağlamak istediklerinizi onaylayın:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    pendingRelink.forEach { cand ->
                        val checked = cand.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedIds.remove(cand.id) else selectedIds.add(cand.id)
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (it) selectedIds.add(cand.id) else selectedIds.remove(cand.id)
                                },
                                colors = CheckboxDefaults.colors(checkedColor = NocturneColors.PrimaryAccent)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cand.itemTitle, style = MaterialTheme.typography.bodySmall, color = NocturneColors.TextPrimary)
                                Text(
                                    "Beklenen: ${cand.expectedFileName} -> Seçilen: ${cand.candidateFileName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NocturneColors.SecondaryAccent
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val approved = pendingRelink.filter { it.id in selectedIds }
                    viewModel.confirmAmbiguousRelinks(approved)
                }) {
                    Text("Onayla ve Bağla", color = NocturneColors.SecondaryAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissAmbiguousRelinks() }) {
                    Text("Vazgeç", color = NocturneColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = NocturneColors.SecondaryAccent
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> SettingChipGroup(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, color = NocturneColors.TextPrimary)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier
                        .clip(NocturneShapes.Pill)
                        .background(if (isSelected) NocturneColors.PrimaryAccent else NocturneColors.SurfaceContainerHigh)
                        .border(
                            1.dp,
                            if (isSelected) NocturneColors.SecondaryAccent else NocturneColors.DividerSubtle,
                            NocturneShapes.Pill
                        )
                        .clickable { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = label,
                        style = NocturneTextStyles.CounterTabular,
                        color = NocturneColors.TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoicePill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(NocturneShapes.Pill)
            .background(if (selected) NocturneColors.PrimaryAccent else NocturneColors.SurfaceContainerHigh)
            .border(1.dp, if (selected) NocturneColors.SecondaryAccent else NocturneColors.DividerSubtle, NocturneShapes.Pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = NocturneColors.TextPrimary)
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(NocturneShapes.Cover)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = NocturneColors.SecondaryAccent, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = NocturneColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = NocturneColors.TextSecondary)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = NocturneColors.SecondaryAccent)
    }
}
