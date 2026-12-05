package local.ytmlite.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import local.ytmlite.update.AppUpdater
import local.ytmlite.update.UpdateUi

/**
 * „Dostępna aktualizacja” w języku Nocturne: panel na rozmytej okładce grającego utworu
 * (ArtGlass), szeryfowy tytuł jak na wkładce płyty, główna akcja = koło akcentu (Pill primary).
 */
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
    val error = UpdateUi.error
    val needsPermission = apk != null && !canInstall

    Dialog(
        onDismissRequest = { if (!downloading) UpdateUi.showDialog = false },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = !downloading,
            dismissOnBackPress = !downloading,
        ),
    ) {
        val shape = RoundedCornerShape(28.dp)
        Box(Modifier.padding(horizontal = 22.dp).fillMaxWidth().clip(shape).background(BgRaised)) {
            ArtGlass(Modifier.matchParentSize())
            Column(Modifier.animateContentSize().padding(start = 24.dp, end = 18.dp, top = 26.dp, bottom = 16.dp)) {
                Text("AKTUALIZACJA", color = Accent.color, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Spacer(Modifier.height(8.dp))
                Text(u.title, color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 32.sp,
                    lineHeight = 36.sp, letterSpacing = (-0.5).sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    listOf("masz ${AppUpdater.installedVersionName(ctx)}", u.sizeLabel).filter { it.isNotEmpty() }.joinToString(" · "),
                    color = Tx2, fontSize = 14.sp,
                )

                val notes = u.noteLines
                if (notes.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    Text("Co nowego", color = Tx, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                        notes.forEach { line ->
                            Row(Modifier.padding(vertical = 3.dp, horizontal = 0.dp)) {
                                Box(Modifier.padding(top = 8.dp).size(5.dp).clip(CircleShape).background(Accent.color))
                                Spacer(Modifier.width(12.dp))
                                Text(line, color = Tx2, fontSize = 14.sp, lineHeight = 20.sp)
                            }
                        }
                    }
                }

                if (error != null) {
                    Spacer(Modifier.height(16.dp))
                    Text(error, color = Color(0xFFFF8A80), fontSize = 13.sp)
                }
                if (needsPermission) {
                    Spacer(Modifier.height(16.dp))
                    Text("Android potrzebuje jednorazowej zgody na instalowanie aktualizacji z tej aplikacji. Włącz ją i wróć tutaj.",
                        color = Tx2, fontSize = 13.sp, lineHeight = 18.sp)
                }

                Spacer(Modifier.height(22.dp))
                if (progress != null) {
                    DownloadBar(progress)
                    Spacer(Modifier.height(10.dp))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when {
                            apk == null -> Pill(if (error != null) "Spróbuj ponownie" else "Pobierz",
                                if (error != null) Icons.Default.Refresh else Icons.Default.Download, primary = true) { UpdateUi.download(ctx) }
                            needsPermission -> Pill("Otwórz ustawienia", Icons.Default.Settings, primary = true) { AppUpdater.openInstallPermission(ctx) }
                            else -> Pill("Zainstaluj", Icons.Default.SystemUpdate, primary = true) { AppUpdater.install(ctx, apk) }
                        }
                        Spacer(Modifier.weight(1f))
                        Pill("Później", null) { UpdateUi.showDialog = false }
                    }
                }
            }
        }
    }
}

/** Pasek pobierania: cienka linia akcentu na włosowym torze + procent, bez obramowań. */
@Composable
private fun DownloadBar(progress: Float) {
    val known = progress >= 0f
    val shown by animateFloatAsState(if (known) progress else 0f, tween(250), label = "dl")
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EqBars(Accent.color, playing = true, size = 16.dp)
            Spacer(Modifier.width(10.dp))
            Text("Pobieranie", color = Tx, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (known) Text("${(progress * 100).toInt()}%", color = Tx2, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Hairline)) {
            Box(Modifier.fillMaxWidth(if (known) shown else 0.3f).height(4.dp).clip(CircleShape).background(Accent.color))
        }
    }
}
