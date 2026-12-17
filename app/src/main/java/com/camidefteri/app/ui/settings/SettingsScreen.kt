package com.camidefteri.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.camidefteri.app.BuildConfigInfo
import com.camidefteri.app.R
import com.camidefteri.app.data.SyncState
import com.camidefteri.app.domain.PrayerTimesHelper
import com.camidefteri.app.ui.MainViewModel
import com.camidefteri.app.ui.common.currentLocale
import com.camidefteri.app.ui.common.syncFailureText
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val items by vm.mosques.collectAsStateWithLifecycle()
    val sync by vm.syncState.collectAsStateWithLifecycle()
    val locale = currentLocale()
    val lastSync = vm.repository.lastSyncMillis
    val lastSyncText = if (lastSync == 0L) stringResource(R.string.settings_never) else remember(lastSync, locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale).withZone(PrayerTimesHelper.ZONE).format(Instant.ofEpochMilli(lastSync))
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.nav_settings), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)

        SettingsCard(stringResource(R.string.settings_language)) {
            val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
            val options = listOf(
                "" to stringResource(R.string.settings_language_system),
                "tr" to "Türkçe",
                "en" to "English",
            )
            options.forEach { (tag, label) ->
                val selected = if (tag.isEmpty()) current.isEmpty() else current.startsWith(tag)
                Row(
                    Modifier.fillMaxWidth().selectable(selected = selected) {
                        AppCompatDelegate.setApplicationLocales(
                            if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
                        )
                    }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selected, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Text(label)
                }
            }
        }

        SettingsCard(stringResource(R.string.settings_data)) {
            Text(stringResource(R.string.settings_data_summary, items.size, lastSyncText), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = vm::sync, enabled = sync !is SyncState.Running) {
                    Text(stringResource(R.string.settings_update_data))
                }
                if (sync is SyncState.Running) {
                    Spacer(Modifier.width(12.dp))
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
            when (val s = sync) {
                is SyncState.Done -> Text(stringResource(R.string.sync_done, s.count), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                is SyncState.Failed -> Column(Modifier.padding(top = 6.dp)) {
                    Text(syncFailureText(s), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Text(s.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                is SyncState.Retrying -> Column(Modifier.padding(top = 6.dp)) {
                    Text(
                        stringResource(R.string.sync_retrying_plain),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    vm.repository.lastSyncError?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                else -> {}
            }
        }

        BackupCard(vm)

        CloudBackupCard(vm)

        SettingsCard(stringResource(R.string.settings_about)) {
            Text(stringResource(R.string.settings_about_body), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.settings_attribution), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val context = LocalContext.current
            androidx.compose.material3.TextButton(
                onClick = {
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(PRIVACY_URL)))
                },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) { Text(stringResource(R.string.settings_privacy)) }
            Text(stringResource(R.string.settings_version, BuildConfigInfo.VERSION_NAME), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun BackupCard(vm: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val res = context.resources
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = try {
                val text = vm.repository.exportBackup()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                }
                res.getString(R.string.backup_exported)
            } catch (e: Exception) {
                res.getString(R.string.backup_failed, e.message ?: e.javaClass.simpleName)
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = try {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                } ?: error("empty file")
                res.getString(R.string.backup_imported, vm.repository.importBackup(text))
            } catch (e: Exception) {
                res.getString(R.string.backup_failed, e.message ?: e.javaClass.simpleName)
            }
        }
    }
    SettingsCard(stringResource(R.string.backup_title)) {
        Text(stringResource(R.string.backup_body), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { exportLauncher.launch("cami-defteri-${LocalDate.now()}.json") }) {
                Text(stringResource(R.string.backup_export))
            }
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                Text(stringResource(R.string.backup_import))
            }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
    }
}

/** Public privacy policy (also linked from the Play Store listing). */
const val PRIVACY_URL = "https://github.com/Ntelhon/Cami-Defteri/blob/main/PRIVACY.md"
