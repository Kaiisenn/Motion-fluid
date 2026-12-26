package com.kaiisenn.motionfluid

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/** Peristiwa sistem. Tidak ada polling: semuanya lewat callback. */
class SystemEvents(private val context: Context, private val tools: IslandTools) {
    private val handler = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val cameras = context.getSystemService(CameraManager::class.java)

    private val knownAudio = HashSet<Int>()
    private val torchState = HashMap<String, Boolean>()
    private var lastNetwork: String? = null

    private fun show(
        event: Event,
        title: String,
        text: String,
        glyph: Glyph,
        accent: Int,
        kind: Kind = Kind.SYSTEM,
        level: Int? = null,
        scene: Scene = Scene.PLAIN,
        openFor: Long? = null,
    ) {
        if (!loadSettings(context).on(event)) return
        IslandStore.post(
            IslandItem(
                "event-${event.name}", title, text, Priority.OTHER, ongoing = false, kind = kind,
                glyph = glyph, accent = accent, level = level, scene = scene,
                autoExpand = openFor != null, ttlMs = openFor,
            ),
        )
    }

    private fun battery(): Int = context.getSystemService(BatteryManager::class.java)
        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val sticky = isInitialStickyBroadcast
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED ->
                    show(Event.CHARGING, "Mengisi daya", "${battery()}%", Glyph.BOLT, GREEN, Kind.CHARGING, battery())
                Intent.ACTION_POWER_DISCONNECTED ->
                    show(Event.CHARGING, "Daya dilepas", "${battery()}%", Glyph.BATTERY, GREEN, Kind.CHARGING, battery())
                Intent.ACTION_BATTERY_LOW ->
                    show(Event.LOW_BATTERY, "Baterai lemah", "${battery()}%", Glyph.BATTERY, RED, level = battery(), scene = Scene.LOW_BATTERY)
                Intent.ACTION_USER_PRESENT ->
                    show(Event.UNLOCK, "Terbuka", "Selamat datang", Glyph.UNLOCK, GREEN, scene = Scene.UNLOCK, openFor = 2_200)
                AudioManager.RINGER_MODE_CHANGED_ACTION -> if (!sticky) {
                    when (audio.ringerMode) {
                        AudioManager.RINGER_MODE_SILENT -> show(Event.RINGER, "Senyap", "Dering dimatikan", Glyph.BELL_OFF, RED, scene = Scene.SILENT)
                        AudioManager.RINGER_MODE_VIBRATE -> show(Event.RINGER, "Getar", "Mode getar", Glyph.VIBRATE, PURPLE)
                        else -> show(Event.RINGER, "Dering", "Suara aktif", Glyph.BELL, BLUE, scene = Scene.RING)
                    }
                }
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                    val on = intent.getBooleanExtra("state", false)
                    show(Event.AIRPLANE, "Mode pesawat", if (on) "Aktif" else "Mati", Glyph.PLANE, ORANGE)
                }
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> {
                    val filter = c.getSystemService(NotificationManager::class.java).currentInterruptionFilter
                    val on = filter != NotificationManager.INTERRUPTION_FILTER_ALL
                    show(Event.DND, "Jangan ganggu", if (on) "Aktif" else "Mati", Glyph.MOON, PURPLE, scene = Scene.DND)
                }
            }
        }
    }

    private val audioCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            added.filter { it.isSink && it.type in HEADSETS && knownAudio.add(it.id) }.firstOrNull()?.let {
                show(
                    Event.HEADPHONES, it.productName?.toString().orEmpty().ifBlank { "Headset" }, "Tersambung",
                    Glyph.EARBUDS, GREEN, scene = Scene.ACCESSORY, openFor = 3_000,
                )
            }
        }

        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            removed.filter { knownAudio.remove(it.id) }.firstOrNull()?.let {
                show(Event.HEADPHONES, it.productName?.toString().orEmpty().ifBlank { "Headset" }, "Terputus", Glyph.HEADPHONES, GREY)
            }
        }
    }

    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            val name = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Data seluler"
                else -> return
            }
            if (lastNetwork != null && lastNetwork != name) show(Event.NETWORK, name, "Tersambung", Glyph.WIFI, BLUE)
            lastNetwork = name
        }

        override fun onLost(network: Network) {
            if (lastNetwork != null) show(Event.NETWORK, "Offline", "Koneksi terputus", Glyph.WIFI, RED)
            lastNetwork = "Offline"
        }
    }

    private val torch = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            val before = torchState.put(cameraId, enabled)
            if (before == enabled) return
            if (enabled && loadSettings(context).on(Event.TORCH)) {
                IslandStore.post(
                    IslandItem(
                        TORCH, "Senter", "Menyala", Priority.PROGRESS, ongoing = true, kind = Kind.TORCH,
                        glyph = Glyph.TORCH, accent = YELLOW,
                        actions = listOf(IslandAction("Matikan") { tools.setTorch(false) }),
                    ),
                )
            } else if (!enabled && torchState.values.none { it }) {
                IslandStore.remove(TORCH)
            }
        }
    }

    private val busyCameras = HashSet<String>()
    private var micBusy = false

    /** Titik indikator selagi kamera atau mikrofon dipakai aplikasi mana pun. */
    private fun privacy() {
        val camera = busyCameras.isNotEmpty()
        if ((!camera && !micBusy) || !loadSettings(context).on(Event.PRIVACY)) {
            IslandStore.remove(PRIVACY)
            return
        }
        IslandStore.post(
            IslandItem(
                PRIVACY, if (camera) "Kamera" else "Mikrofon", "Sedang dipakai", Priority.OTHER, ongoing = true,
                scene = Scene.PRIVACY, glyph = if (camera) Glyph.CAMERA else Glyph.MIC, accent = if (camera) GREEN else ORANGE,
            ),
        )
    }

    private val cameraUse = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            if (busyCameras.add(cameraId)) privacy()
        }

        override fun onCameraAvailable(cameraId: String) {
            if (busyCameras.remove(cameraId)) privacy()
        }
    }

    private val micUse = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            val busy = configs.isNotEmpty()
            if (busy != micBusy) {
                micBusy = busy
                privacy()
            }
        }
    }

    fun start() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type in HEADSETS }.forEach { knownAudio.add(it.id) }
        audio.registerAudioDeviceCallback(audioCallback, handler)
        runCatching { connectivity.registerDefaultNetworkCallback(network, handler) }
        runCatching { cameras.registerTorchCallback(torch, handler) }
        runCatching { cameras.registerAvailabilityCallback(cameraUse, handler) }
        runCatching { audio.registerAudioRecordingCallback(micUse, handler) }
    }

    fun stop() {
        runCatching { context.unregisterReceiver(receiver) }
        runCatching { audio.unregisterAudioDeviceCallback(audioCallback) }
        runCatching { connectivity.unregisterNetworkCallback(network) }
        runCatching { cameras.unregisterTorchCallback(torch) }
        runCatching { cameras.unregisterAvailabilityCallback(cameraUse) }
        runCatching { audio.unregisterAudioRecordingCallback(micUse) }
        IslandStore.remove(TORCH)
        IslandStore.remove(PRIVACY)
    }

    private companion object {
        const val TORCH = "event-torch-on"
        const val PRIVACY = "event-privacy-use"
        val HEADSETS = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_USB_HEADSET,
        )
        const val GREEN = 0xFF5CF27A.toInt()
        const val RED = 0xFFFF6B6B.toInt()
        const val BLUE = 0xFF6FC3FF.toInt()
        const val PURPLE = 0xFFB79CFF.toInt()
        const val ORANGE = 0xFFFFA53B.toInt()
        const val YELLOW = 0xFFFFE066.toInt()
        const val GREY = 0xFFB8BCC8.toInt()
    }
}
