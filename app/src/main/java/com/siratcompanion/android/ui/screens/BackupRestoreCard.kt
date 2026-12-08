package com.siratcompanion.android.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.siratcompanion.android.backup.UserBackupService
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.hijricalendar.CustomEventNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BackupRestoreCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { status = withContext(Dispatchers.IO) { UserBackupService.write(context, uri) }.fold({ "Backup created" }, { "Backup failed: ${it.message}" }) }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            status = withContext(Dispatchers.IO) { UserBackupService.restore(context, uri) }.fold({
                PreferencesHelper.reloadFromDisk(); CustomEventNotifier.rescheduleAllAsync(context); "Backup restored. Restart the app to refresh every screen."
            }, { "Restore failed: ${it.message}" })
        }
    }
    Card(modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("backup_restore_card")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Backup and restore", style = MaterialTheme.typography.titleMedium)
            Text("Save settings, Tasbih state, notification preferences, and calendar event data.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { export.launch("SiratCompanion_Backup.json") }, modifier = Modifier.weight(1f).testTag("create_backup")) { Text("Create backup") }
                OutlinedButton(onClick = { restore.launch(arrayOf("application/json", "text/json", "text/plain")) }, modifier = Modifier.weight(1f).testTag("restore_backup")) { Text("Restore") }
            }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
