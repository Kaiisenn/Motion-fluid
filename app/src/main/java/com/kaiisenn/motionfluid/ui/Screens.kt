package com.kaiisenn.motionfluid.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.core.app.NotificationManagerCompat
import com.kaiisenn.motionfluid.AppSettings
import com.kaiisenn.motionfluid.BuildConfig
import com.kaiisenn.motionfluid.Calibration
import com.kaiisenn.motionfluid.Event
import com.kaiisenn.motionfluid.Glyph
import com.kaiisenn.motionfluid.IslandAction
import com.kaiisenn.motionfluid.IslandItem
import com.kaiisenn.motionfluid.IslandService
import com.kaiisenn.motionfluid.IslandStore
import com.kaiisenn.motionfluid.IslandStyle
import com.kaiisenn.motionfluid.Kind
import com.kaiisenn.motionfluid.Motion
import com.kaiisenn.motionfluid.MotionApp
import com.kaiisenn.motionfluid.Priority
import com.kaiisenn.motionfluid.R
import com.kaiisenn.motionfluid.accentChoices
import com.kaiisenn.motionfluid.loadCalibration
import com.kaiisenn.motionfluid.loadSettings
import com.kaiisenn.motionfluid.saveCalibration
import com.kaiisenn.motionfluid.saveSettings
import com.kaiisenn.motionfluid.scanDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val tabs = listOf(Glyph.HOME to "Beranda", Glyph.PALETTE to "Tampilan", Glyph.SPARK to "Fitur", Glyph.MORE to "Lainnya")

private fun accessibilityOn(context: Context): Boolean {
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    val mine = ComponentName(context, IslandService::class.java)
    return enabled.orEmpty().split(':').any { ComponentName.unflattenFromString(it) == mine }
}

private fun open(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent) }
        .onFailure { Toast.makeText(context, "Setelan ini tidak tersedia di HP ini", Toast.LENGTH_SHORT).show() }
}

private fun appDetails(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

@Composable
fun AppRoot(resumes: Int) {
    val context = LocalContext.current
    var splash by rememberSaveable { mutableStateOf(true) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var settings by remember { mutableStateOf(loadSettings(context)) }
    val update: (AppSettings) -> Unit = {
        settings = it
        saveSettings(context, it)
    }
    val backdrop = rememberBackdrop()
    var stagger by remember { mutableStateOf(true) }
    LaunchedEffect(tab) { if (tab != 0) stagger = false }

    BackHandler(enabled = tab != 0 && !splash) { tab = 0 }

    Box(Modifier.fillMaxSize().background(Ink)) {
        Box(Modifier.fillMaxSize().backdropSource(backdrop)) {
            Aurora(tab, Modifier.fillMaxSize())
            if (!splash) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val side = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(spring(1f, 420f)) { side * it / 10 } + fadeIn(tween(200, delayMillis = 60))) togetherWith
                            fadeOut(tween(90))
                    },
                    label = "page",
                ) { page ->
                    CompositionLocalProvider(LocalStagger provides stagger) { Column(
                        Modifier.fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 100.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        when (page) {
                            0 -> HomePage(resumes, settings)
                            1 -> LookPage(settings, update)
                            2 -> FeaturePage(settings, update)
                            else -> MorePage(resumes, settings, update)
                        }
                    } }
                }
            }
        }
        if (!splash) {
            LiquidTabBar(
                tabs, tab, backdrop,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            ) { tab = it }
        }
        if (splash) Splash { splash = false }
    }
}

@Composable
private fun Title(text: String, subtitle: String) {
    Column {
        Text(text, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Muted, fontSize = 13.sp)
    }
}

@Composable
private fun Note(text: String) = Text(text, color = Muted, fontSize = 12.sp)

@Composable
private fun PreviewCard(settings: AppSettings) {
    var scene by rememberSaveable { mutableIntStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf(true) }
    GlassCard("Pratinjau") {
        IslandPreview(settings, scene, expanded) { expanded = !expanded }
        Segmented(previewScenes, scene) { scene = it }
        Note("Ketuk island untuk membuka atau menutup.")
    }
}

private fun demo(item: IslandItem) {
    IslandStore.remove(item.key) // boleh muncul lagi walau tadi sudah digeser
    IslandStore.post(item)
}

@Composable
private fun HomePage(resumes: Int, settings: AppSettings) {
    val context = LocalContext.current
    var disclosure by remember { mutableStateOf(false) }
    val island = remember(resumes) { accessibilityOn(context) }
    val notifications = remember(resumes) { context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context) }

    Appear(0) { Title("Motion Fluid", "Versi ${BuildConfig.VERSION_NAME} · tahap pengembangan") }
    Appear(1) { PreviewCard(settings) }
    Appear(2) {
        GlassCard("Izin") {
            PermissionRow("Island (Aksesibilitas)", island) { disclosure = true }
            PermissionRow("Akses notifikasi & musik", notifications) {
                open(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            if (!island || !notifications) {
                Note("Muncul \"Setelan terbatas\"? Buka info aplikasi, ketuk ⋮, pilih \"Izinkan setelan terbatas\".")
                GlassButton("Buka info aplikasi", Modifier.fillMaxWidth()) { open(context, appDetails(context)) }
            }
        }
    }
    Appear(3) {
        GlassCard("Coba di island asli") {
            val ready = island
            if (!ready) Note("Aktifkan izin Island dulu.")
            GlassButton("▶ Putar semua animasi", Modifier.fillMaxWidth(), primary = true, enabled = ready) {
                IslandService.instance?.startDemo()
            }
            GlassButton("Hentikan", Modifier.fillMaxWidth(), enabled = ready) { IslandService.instance?.stopDemo() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Pesan", Modifier.weight(1f), enabled = ready) {
                    demo(
                        IslandItem(
                            "demo-message", "Teman", "Nanti sore jadi?", Priority.MESSAGE, ongoing = false,
                            actions = listOf(IslandAction("Balas", reply = true) {}, IslandAction("Tandai dibaca") { IslandStore.remove("demo-message") }),
                        ),
                    )
                }
                GlassButton("Panggilan", Modifier.weight(1f), enabled = ready) {
                    demo(
                        IslandItem(
                            "demo-call", "Ibu", "Panggilan masuk", Priority.CALL, ongoing = true, kind = Kind.CALL,
                            glyph = Glyph.PHONE, accent = 0xFF5CF27A.toInt(), ttlMs = 15_000,
                            actions = listOf(
                                IslandAction("Tolak") { IslandStore.remove("demo-call") },
                                IslandAction("Jawab") { IslandStore.remove("demo-call") },
                            ),
                        ),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Musik", Modifier.weight(1f), enabled = ready) {
                    demo(
                        IslandItem(
                            "demo-music", "Lagu Contoh", "Hanya demo tampilan", Priority.MEDIA, ongoing = true, kind = Kind.MEDIA,
                            playing = true, accent = 0xFFFF8FB8.toInt(), ttlMs = 15_000,
                        ),
                    )
                }
                GlassButton("Unduhan", Modifier.weight(1f), enabled = ready) {
                    demo(
                        IslandItem(
                            "demo-download", "Mengunduh", "berkas-contoh.zip", Priority.PROGRESS, ongoing = true,
                            kind = Kind.PROGRESS, progress = 0.64f, ttlMs = 10_000,
                        ),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Timer 1 menit", Modifier.weight(1f), enabled = ready) { IslandService.instance?.startTimer(1) }
                GlassButton("Stopwatch", Modifier.weight(1f), enabled = ready) { IslandService.instance?.startStopwatch() }
            }
            Note("Tekan lama untuk membuka. Geser samping: ganti lagu atau hapus. Geser atas: tutup.")
        }
    }

    if (disclosure) {
        Popup({ disclosure = false }) {
            Text("Izin Aksesibilitas", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(context.getString(R.string.accessibility_description), color = Muted, fontSize = 14.sp)
            GlassButton("Setuju, buka setelan", Modifier.fillMaxWidth(), primary = true) {
                disclosure = false
                open(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            GlassButton("Batal", Modifier.fillMaxWidth()) { disclosure = false }
        }
    }
}

@Composable
private fun PermissionRow(label: String, active: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (active) Color(0xFF3DD6A0) else Color(0xFFFF7A7A)))
        Text(label, Modifier.padding(horizontal = 10.dp).weight(1f), color = Color.White, fontSize = 14.sp)
        GlassButton(if (active) "Aktif" else "Aktifkan", primary = !active, onClick = onClick)
    }
}

@Composable
private fun Popup(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(30.dp)
        Column(
            Modifier.fillMaxWidth().clip(shape).background(Color(0xF2151926)).border(1.dp, Color(0x40FFFFFF), shape).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

@Composable
private fun LookPage(settings: AppSettings, update: (AppSettings) -> Unit) {
    val context = LocalContext.current
    var calibration by remember { mutableStateOf(loadCalibration(context)) }
    val move: (Calibration) -> Unit = {
        calibration = it
        saveCalibration(context, it)
    }
    var pinned by remember { mutableStateOf(IslandStore.items.value.any { it.key == "preview" }) }

    Appear(0) { Title("Tampilan", "Bentuk, warna, dan posisi island") }
    Appear(1) { PreviewCard(settings) }
    Appear(2) {
        GlassCard("Gaya") {
            Segmented(IslandStyle.entries.map { it.label }, settings.style.ordinal) { update(settings.copy(style = IslandStyle.entries[it])) }
            Note("Warna aksen (lingkaran pertama = otomatis dari sampul lagu)")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                accentChoices.forEach { choice ->
                    Box(
                        Modifier.size(36.dp).bounceClick { update(settings.copy(accent = choice)) }.clip(CircleShape)
                            .background(if (choice == 0) Color(0x33FFFFFF) else Color(choice))
                            .border(if (settings.accent == choice) 3.dp else 1.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (choice == 0) Text("A", color = Color.White, fontSize = 13.sp) }
                }
            }
            Note("Kepadatan kaca ${(settings.opacity * 100).toInt()}%")
            GlassSlider(settings.opacity, { update(settings.copy(opacity = it)) }, range = 0.55f..1f)
            Note("Kelengkungan kartu ${settings.corner.toInt()}")
            GlassSlider(settings.corner, { update(settings.copy(corner = it)) }, range = 18f..44f)
            ToggleRow("Kilau tepi", settings.glow) { update(settings.copy(glow = it)) }
        }
    }
    Appear(3) {
        GlassCard("Posisi di kamera") {
            GlassButton(if (pinned) "Sembunyikan island contoh" else "Tampilkan island contoh", Modifier.fillMaxWidth(), primary = !pinned) {
                if (IslandService.instance == null) {
                    Toast.makeText(context, "Aktifkan izin Island dulu", Toast.LENGTH_SHORT).show()
                } else {
                    pinned = !pinned
                    if (pinned) {
                        demo(IslandItem("preview", "Pratinjau", "Geser slider sampai pas", Priority.TIMER, ongoing = true))
                    } else {
                        IslandStore.remove("preview")
                    }
                }
            }
            Note("Kiri ↔ kanan")
            GlassSlider(calibration.offsetX, { move(calibration.copy(offsetX = it)) }, range = -0.1f..0.1f)
            Note("Atas ↕ bawah")
            GlassSlider(calibration.offsetY, { move(calibration.copy(offsetY = it)) }, range = -0.02f..0.04f)
            Note("Ukuran")
            GlassSlider(calibration.scale, { move(calibration.copy(scale = it)) }, range = 0.8f..1.4f)
            GlassButton("Reset posisi", Modifier.fillMaxWidth()) { move(Calibration()) }
        }
    }
}

@Composable
private fun FeaturePage(settings: AppSettings, update: (AppSettings) -> Unit) {
    var picking by remember { mutableStateOf<String?>(null) }

    Appear(0) { Title("Fitur", "Pilih apa saja yang muncul di island") }
    Appear(1) {
        GlassCard("Island") {
            ToggleRow("Selalu tampil", settings.showIdle, "Pil kecil; ketuk untuk jam, timer, senter, pintasan") { update(settings.copy(showIdle = it)) }
            ToggleRow("Gelembung aktivitas kedua", settings.bubble) { update(settings.copy(bubble = it)) }
            ToggleRow("Sembunyikan saat landscape", settings.hideLandscape) { update(settings.copy(hideLandscape = it)) }
            ToggleRow("Ketuk langsung buka aplikasi", settings.tapOpensApp, "Tekan lama tetap membuka kartu") { update(settings.copy(tapOpensApp = it)) }
            ToggleRow("Balasan cepat", settings.quickReply, "Balas pesan tanpa membuka aplikasinya") { update(settings.copy(quickReply = it)) }
        }
    }
    Appear(2) {
        GlassCard("Musik") {
            ToggleRow("Lirik berjalan", settings.lyrics, "Judul dan nama artis dikirim ke lrclib.net untuk mencari lirik") {
                update(settings.copy(lyrics = it))
            }
        }
    }
    Appear(3) {
        GlassCard("Peristiwa sistem") {
            Event.entries.forEach { event ->
                ToggleRow(event.label, settings.on(event)) { on ->
                    update(settings.copy(disabledEvents = if (on) settings.disabledEvents - event.name else settings.disabledEvents + event.name))
                }
            }
        }
    }
    Appear(4) {
        GlassCard("Aplikasi") {
            GlassButton("Pintasan di kartu (${settings.pinned.size}/5)", Modifier.fillMaxWidth()) { picking = "pinned" }
            GlassButton("Blokir dari island (${settings.blocked.size})", Modifier.fillMaxWidth()) { picking = "blocked" }
        }
    }

    val mode = picking
    if (mode != null) {
        val pins = mode == "pinned"
        AppPicker(
            title = if (pins) "Pilih maksimal 5 pintasan" else "Aplikasi yang diblokir",
            selected = if (pins) settings.pinned else settings.blocked,
            limit = if (pins) 5 else Int.MAX_VALUE,
            onChange = { update(if (pins) settings.copy(pinned = it) else settings.copy(blocked = it)) },
            onClose = { picking = null },
        )
    }
}

@Composable
private fun AppPicker(title: String, selected: Set<String>, limit: Int, onChange: (Set<String>) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val apps by produceState(emptyList<Pair<String, String>>()) {
        value = withContext(Dispatchers.IO) {
            val manager = context.packageManager
            manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName to it.loadLabel(manager).toString() }
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase() }
        }
    }
    Popup(onClose) {
        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        if (apps.isEmpty()) Note("Memuat daftar aplikasi…")
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(apps, key = { it.first }) { (name, label) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(name, 34.dp)
                    Text(label, Modifier.padding(horizontal = 12.dp).weight(1f), color = Color.White, fontSize = 14.sp, maxLines = 1)
                    LiquidSwitch(name in selected) { on ->
                        if (!on) {
                            onChange(selected - name)
                        } else if (selected.size < limit) {
                            onChange(selected + name)
                        }
                    }
                }
            }
        }
        GlassButton("Selesai", Modifier.fillMaxWidth(), primary = true, onClick = onClose)
    }
}

@Composable
private fun MorePage(resumes: Int, settings: AppSettings, update: (AppSettings) -> Unit) {
    val context = LocalContext.current
    val profile = remember(resumes) { scanDevice(context) }
    var log by remember(resumes) { mutableStateOf(MotionApp.readLog(context)) }

    Appear(0) { Title("Lainnya", "Gerak, baterai, dan bantuan") }
    Appear(1) {
        GlassCard("Gaya gerak") {
            Segmented(Motion.entries.map { it.label }, settings.motion.ordinal) { update(settings.copy(motion = Motion.entries[it])) }
            Note("Kecepatan ${(settings.speed * 100).toInt()}%")
            GlassSlider(settings.speed, { update(settings.copy(speed = it)) }, range = 0.6f..1.6f)
            Note("Pemberitahuan tampil ${settings.peekSeconds.toInt()} detik")
            GlassSlider(settings.peekSeconds, { update(settings.copy(peekSeconds = it)) }, range = 2f..10f)
            Note("Kartu menutup sendiri setelah ${settings.collapseSeconds.toInt()} detik")
            GlassSlider(settings.collapseSeconds, { update(settings.copy(collapseSeconds = it)) }, range = 3f..20f)
            ToggleRow("Getaran saat disentuh", settings.haptics) { update(settings.copy(haptics = it)) }
        }
    }
    Appear(2) {
        GlassCard("Biar tidak dimatikan HP") {
            Note("Di Tecno, Infinix, Xiaomi, Oppo, dan Vivo: izinkan mulai otomatis dan jangan batasi baterai.")
            GlassButton("Setelan baterai", Modifier.fillMaxWidth()) {
                open(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
            GlassButton("Info aplikasi", Modifier.fillMaxWidth()) { open(context, appDetails(context)) }
        }
    }
    Appear(3) {
        GlassCard("Perangkat") {
            Note("Layar ${profile.screenW}×${profile.screenH} · ${profile.maxRefreshHz.toInt()} Hz · Tier ${profile.tier}")
            Note("Kamera: ${profile.hole.kind}" + (profile.hole.box?.let { " (${it.width}×${it.height} px)" } ?: ""))
        }
    }
    Appear(4) {
        GlassCard("Catatan error") {
            if (log.isBlank()) {
                Note("Belum ada crash tercatat.")
            } else {
                Note(log.lineSequence().take(8).joinToString("\n"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton("Salin log", Modifier.weight(1f), primary = true) {
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("Motion Fluid log", log))
                        Toast.makeText(context, "Log disalin", Toast.LENGTH_SHORT).show()
                    }
                    GlassButton("Hapus", Modifier.weight(1f)) {
                        MotionApp.logFile(context).delete()
                        log = ""
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(4.dp))
}
