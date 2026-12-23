package com.kaiisenn.motionfluid

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat

class MainActivity : ComponentActivity() {
    private var resumes by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) { Screen(resumes) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumes++
    }

    private fun accessibilityOn(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val mine = ComponentName(this, IslandService::class.java)
        return enabled.orEmpty().split(':').any { ComponentName.unflattenFromString(it) == mine }
    }

    @Composable
    private fun Screen(tick: Int) {
        val accessibility = remember(tick) { accessibilityOn() }
        val notifications = remember(tick) { packageName in NotificationManagerCompat.getEnabledListenerPackages(this) }
        val profile = remember(tick) { scanDevice(this) }
        var calibration by remember { mutableStateOf(loadCalibration(this)) }
        var preview by remember { mutableStateOf(IslandStore.items.value.any { it.key == "preview" }) }
        var disclosure by remember { mutableStateOf(false) }

        fun update(next: Calibration) {
            calibration = next
            saveCalibration(this, next)
        }

        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Motion Fluid", style = MaterialTheme.typography.headlineMedium)
            Text("Versi ${BuildConfig.VERSION_NAME} · tahap pengembangan")

            Section("1. Izin") {
                Text("Island (Aksesibilitas): ${if (accessibility) "aktif" else "belum aktif"}")
                Button(onClick = { disclosure = true }) { Text("Aktifkan island") }
                Text("Akses notifikasi: ${if (notifications) "aktif" else "belum aktif"}")
                Button(onClick = { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Aktifkan notifikasi") }
                Text("Kalau muncul \"Setelan terbatas\": buka info aplikasi, ketuk menu ⋮, pilih \"Izinkan setelan terbatas\".")
                OutlinedButton(onClick = {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }) { Text("Buka info aplikasi") }
            }

            Section("2. Hasil scan perangkat") {
                Text("Layar ${profile.screenW}×${profile.screenH} · maks ${profile.maxRefreshHz.toInt()} Hz · Tier ${profile.tier}")
                Text("Kamera: ${profile.hole.kind}" + (profile.hole.box?.let { " (${it.width}×${it.height} px di x=${it.centerX})" } ?: ""))
            }

            Section("3. Kalibrasi posisi") {
                Button(
                    enabled = accessibility,
                    onClick = {
                        preview = !preview
                        if (preview) {
                            IslandStore.post(IslandItem("preview", "Pratinjau", "Geser slider sampai pas dengan kamera", Priority.TIMER, ongoing = true))
                        } else {
                            IslandStore.remove("preview")
                        }
                    },
                ) { Text(if (preview) "Tutup pratinjau" else "Tampilkan pratinjau") }
                Text("Horizontal")
                Slider(calibration.offsetX, { update(calibration.copy(offsetX = it)) }, valueRange = -0.1f..0.1f)
                Text("Vertikal")
                Slider(calibration.offsetY, { update(calibration.copy(offsetY = it)) }, valueRange = -0.02f..0.04f)
                Text("Ukuran")
                Slider(calibration.scale, { update(calibration.copy(scale = it)) }, valueRange = 0.8f..1.4f)
                TextButton(onClick = { update(Calibration()) }) { Text("Reset") }
            }

            Section("4. Tes animasi") {
                Button(enabled = accessibility, onClick = {
                    IslandStore.post(IslandItem("test-message", "Halo", "Ini contoh pesan singkat", Priority.MESSAGE, ongoing = false))
                }) { Text("Tes pesan") }
                Button(enabled = accessibility, onClick = {
                    IslandStore.post(IslandItem("test-progress", "Mengunduh", "Contoh progres", Priority.PROGRESS, ongoing = false, progress = 0.6f))
                }) { Text("Tes progres") }
                Text("Ketuk untuk membuka, geser samping untuk menghapus, geser ke atas untuk menutup.")
            }
        }

        if (disclosure) {
            AlertDialog(
                onDismissRequest = { disclosure = false },
                title = { Text("Izin Aksesibilitas") },
                text = { Text(getString(R.string.accessibility_description)) },
                confirmButton = {
                    TextButton(onClick = {
                        disclosure = false
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }) { Text("Setuju, buka setelan") }
                },
                dismissButton = { TextButton(onClick = { disclosure = false }) { Text("Batal") } },
            )
        }
    }

    @Composable
    private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                content()
            }
        }
    }
}
