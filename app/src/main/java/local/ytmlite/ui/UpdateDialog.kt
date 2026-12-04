package local.ytmlite.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import local.ytmlite.update.AppUpdater
import local.ytmlite.update.UpdateUi

@Composable
fun UpdateDialog() {
    val u = UpdateUi.available ?: return
    if (!UpdateUi.showDialog) return
    val ctx = LocalContext.current
    // Zgoda na instalację mogła się zmienić w ustawieniach systemu — sprawdzamy przy każdym powrocie.
    var canInstall by remember { mutableStateOf(AppUpdater.canInstall(ctx)) }
    LifecycleResumeEffect(Unit) {
        canInstall = AppUpdater.canInstall(ctx)
        onPauseOrDispose { }
    }
    val progress = UpdateUi.progress
    val downloading = progress != null
    val apk = UpdateUi.apk

    AlertDialog(
        onDismissRequest = { if (!downloading) UpdateUi.showDialog = false },
        properties = DialogProperties(dismissOnClickOutside = !downloading, dismissOnBackPress = !downloading),
        containerColor = Color(0xFF16181E),
        titleContentColor = Tx,
        textContentColor = Tx2,
        title = { Text("Dostępna aktualizacja") },
        text = {
            Column {
                Text("${u.title} · masz ${AppUpdater.installedVersionName(ctx)}", color = Tx)
                if (u.notes.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(u.notes, fontSize = 13.sp, modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()))
                }
                if (progress != null) {
                    Spacer(Modifier.height(14.dp))
                    if (progress < 0f) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent.color)
                    else LinearProgressIndicator({ progress }, Modifier.fillMaxWidth(), color = Accent.color)
                    Text(if (progress < 0f) "Pobieranie…" else "Pobieranie… ${(progress * 100).toInt()}%", fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                }
                UpdateUi.error?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp)
                }
                if (apk != null && !canInstall) {
                    Spacer(Modifier.height(10.dp))
                    Text("Android wymaga jednorazowej zgody na instalowanie aplikacji z tego źródła. Włącz ją i wróć tutaj.", fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            when {
                apk == null -> TextButton(onClick = { UpdateUi.download(ctx) }, enabled = !downloading) {
                    Text(if (UpdateUi.error != null) "Spróbuj ponownie" else "Pobierz", color = if (downloading) Tx3 else Accent.color)
                }
                !canInstall -> TextButton(onClick = { AppUpdater.openInstallPermission(ctx) }) { Text("Otwórz ustawienia", color = Accent.color) }
                else -> TextButton(onClick = { AppUpdater.install(ctx, apk) }) { Text("Zainstaluj", color = Accent.color) }
            }
        },
        dismissButton = {
            if (!downloading) TextButton(onClick = { UpdateUi.showDialog = false }) { Text("Później", color = Tx) }
        },
    )
}
