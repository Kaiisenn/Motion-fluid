package com.kaiisenn.motionfluid

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kaiisenn.motionfluid.ui.Island
import com.kaiisenn.motionfluid.ui.IslandCallbacks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Satu keadaan island. Sengaja bukan data class: setiap render harus terkirim. */
class UiModel(
    val item: IslandItem?,
    val bubble: IslandItem?,
    val layout: IslandLayout,
    val tier: Tier,
    val settings: AppSettings,
    val expanded: Boolean,
    val visible: Boolean,
    private val compactW: Int,
    private val expandedH: Int,
    private val screenH: Int,
    private val expandedW: Int,
) {
    val width get() = if (!visible) layout.thickness else if (expanded) expandedW else compactW
    val height get() = if (!visible) layout.thickness else if (expanded) expandedH else layout.compactH

    /** Window dibuat simetris agar island tetap di tengah saat ada gelembung kedua. */
    val windowWidth get() = if (bubble != null && visible && !expanded) width + 2 * (layout.thickness * 5 / 4) else width

    /** Posisi atas island di kanvas; kartu tinggi digeser naik agar tidak keluar layar. */
    val top get() = max(0, min(layout.y, screenH - height))

    fun hidden() = UiModel(item, null, layout, tier, settings, false, false, compactW, expandedH, screenH, expandedW)
}

class IslandService : AccessibilityService(), IslandCallbacks {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val expanded = MutableStateFlow(false)
    private val refresh = MutableStateFlow(0)
    private val touches = MutableStateFlow(0)
    private val ui = MutableStateFlow<UiModel?>(null)

    private lateinit var windows: WindowManager
    private lateinit var profile: DeviceProfile
    private lateinit var events: SystemEvents
    lateinit var tools: IslandTools
        private set
    private var view: ComposeView? = null
    private var touch: View? = null
    private var owner: OverlayOwner? = null
    // Dua window: kanvas gambar yang ukurannya tetap (animasi tidak patah) dan area sentuh tak terlihat.
    private val params = WindowManager.LayoutParams()
    private val touchParams = WindowManager.LayoutParams()
    private var openKey: String? = null
    private val autoOpened = HashSet<String>()
    private var demo: Job? = null

    private val handler = Handler(Looper.getMainLooper())
    private val rescan = Runnable {
        profile = scanDevice(this)
        refresh.value++
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) = scheduleRescan()
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh.value++ }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                expanded.value = false
                IslandStore.clearTransient()
            }
            refresh.value++
        }
    }

    override fun onServiceConnected() {
        windows = getSystemService(WindowManager::class.java)
        profile = scanDevice(this)
        IslandStore.clearTransient() // jangan putar ulang pesan lama
        tools = IslandTools(this)
        createWindow()
        events = SystemEvents(this, tools).also { it.start() }
        instance = this

        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, handler)
        prefs(this).registerOnSharedPreferenceChangeListener(prefsListener)
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        scope.launch {
            combine(IslandStore.items, expanded, refresh) { items, open, _ -> items to open }
                .collectLatest { (items, open) -> render(items, open) }
        }
        // Peringatan singkat hilang sendiri (notifikasinya tetap ada di panel).
        scope.launch {
            combine(IslandStore.items, expanded, refresh) { items, open, _ -> items to open }
                .collectLatest { (items, open) ->
                    val peek = (loadSettings(this@IslandService).peekSeconds * 1000).toLong()
                    // Kartu yang terbuka sendiri tetap boleh kedaluwarsa.
                    val held = if (open) items.firstOrNull()?.takeIf { !it.autoExpand }?.key else null
                    val next = items.filter { it.key != held }
                        .mapNotNull { item -> deadline(item.stamp, item.ttlMs, item.ongoing, peek)?.let { item.key to it } }
                        .minByOrNull { it.second } ?: return@collectLatest
                    delay(max(0L, next.second - SystemClock.elapsedRealtime()))
                    IslandStore.expire(next.first)
                }
        }
        // Kartu yang dibiarkan terbuka menutup sendiri; setiap sentuhan mengulang hitungan.
        scope.launch {
            combine(expanded, touches) { open, _ -> open }.collectLatest { open ->
                if (open) {
                    delay((loadSettings(this@IslandService).collapseSeconds * 1000).toLong())
                    // Panggilan yang masih berdering jangan ditutup.
                    val ringing = IslandStore.items.value.firstOrNull()?.let { it.kind == Kind.CALL && it.autoExpand } == true
                    if (!ringing) expanded.value = false
                }
            }
        }
    }

    private fun WindowManager.LayoutParams.asIsland(extraFlags: Int) = apply {
        type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        format = PixelFormat.TRANSLUCENT
        flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            extraFlags
        gravity = Gravity.TOP or Gravity.LEFT
        width = 1
        height = 1
        if (Build.VERSION.SDK_INT >= 30) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0 // jangan digeser ke bawah status bar
        } else {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun createWindow() {
        params.asIsland(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        touchParams.asIsland(WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
        val overlayOwner = OverlayOwner().also { owner = it }
        val canvas = ComposeView(this).apply {
            setViewTreeLifecycleOwner(overlayOwner)
            setViewTreeSavedStateRegistryOwner(overlayOwner)
            visibility = View.GONE
            setContent { Island(models = ui, callbacks = this@IslandService, onSettled = ::settle) }
        }
        val catcher = View(this).apply {
            visibility = View.GONE
            setOnTouchListener { _, event -> forward(event) }
        }
        view = canvas
        touch = catcher
        windows.addView(canvas, params)
        windows.addView(catcher, touchParams)
    }

    /** Teruskan sentuhan ke kanvas dengan koordinat layar yang sama. */
    private fun forward(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            expanded.value = false
            return false
        }
        val canvas = view ?: return false
        val origin = IntArray(2).also { canvas.getLocationOnScreen(it) }
        val copy = MotionEvent.obtain(event)
        copy.setLocation(event.rawX - origin[0], event.rawY - origin[1])
        canvas.dispatchTouchEvent(copy)
        copy.recycle()
        return true
    }

    private suspend fun render(items: List<IslandItem>, open: Boolean) {
        val settings = loadSettings(this)
        val layout = layoutFor(
            profile.screenW, profile.screenH, profile.density, profile.statusBarH,
            profile.hole, loadCalibration(this),
        )
        fun dp(v: Int) = (v * profile.density).roundToInt()
        val screenOn = getSystemService(PowerManager::class.java).isInteractive
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val landscape = profile.screenW > profile.screenH

        autoOpened.retainAll(items.map { it.key }.toSet())
        val head = items.firstOrNull()
        if (head != null && screenOn) {
            if (head.autoExpand && !open && autoOpened.add(head.key)) {
                expanded.value = true // render berikutnya menampilkan kartunya
                return
            }
            if (head.autoExpand) autoOpened.add(head.key)
            // Panggilan sudah dijawab: kartu yang tadi terbuka sendiri kembali ringkas.
            if (!head.autoExpand && autoOpened.remove(head.key) && open) {
                expanded.value = false
                return
            }
        }

        val top = head
            ?: if (settings.showIdle) IslandItem("idle", "Motion Fluid", "", 0, ongoing = true, kind = Kind.IDLE, stamp = 0) else null
        if (open && openKey != null && top?.key != openKey && top?.kind != Kind.CALL && top?.autoExpand != true) {
            openKey = null
            expanded.value = false // render berikutnya menampilkan versi ringkas
            return
        }
        openKey = if (open) top?.key else null
        val shown = top?.let { if (locked) redact(it) else it }
        val visible = shown != null && screenOn && !(settings.hideLandscape && landscape)
        if (!visible) expanded.value = false
        val isOpen = open && visible

        val previous = ui.value
        val item = shown ?: previous?.item

        val scene = item?.scene ?: Scene.PLAIN
        val wide = min(max(layout.gap + dp(150), dp(188)), layout.expandedW)
        val compactW = when {
            layout.vertical || layout.align != Align.CENTER -> layout.compactW
            item?.kind == Kind.IDLE -> min(max(layout.gap + dp(36), dp(96)), layout.expandedW)
            scene == Scene.SCREEN_RECORD || scene == Scene.PRIVACY || scene == Scene.UNLOCK -> layout.compactW
            scene == Scene.SILENT || scene == Scene.RING || scene == Scene.LOW_BATTERY || scene == Scene.ACCESSORY -> wide
            scene == Scene.VOICE || item?.kind == Kind.CALL || item?.kind == Kind.CHARGING || item?.kind == Kind.SYSTEM -> wide
            else -> layout.compactW
        }
        val contentDp = expandedContentDp(
            item?.kind ?: Kind.IDLE,
            hasActions = item?.actions?.isNotEmpty() == true,
            lyrics = settings.lyrics,
            pinned = settings.pinned.isNotEmpty(),
            scene = scene,
        )
        val expandedH = (if (layout.vertical) dp(12) else layout.thickness) + dp(contentDp)
        // Buka kunci dan pembayaran memakai bentuk kotak dan lonjong, bukan kartu lebar.
        val expandedW = when (scene) {
            Scene.UNLOCK -> min(dp(112), layout.expandedW)
            Scene.CARD -> min(dp(200), layout.expandedW)
            else -> layout.expandedW
        }

        val bubble = if (settings.bubble && !isOpen && !locked && !layout.vertical && layout.align == Align.CENTER) {
            items.drop(1).firstOrNull { it.ongoing }
        } else {
            null
        }

        val moved = previous != null && previous.layout.let {
            it.align != layout.align || it.x != layout.x || it.y != layout.y || it.vertical != layout.vertical
        }
        if (moved && previous!!.visible) {
            // Pindah posisi (rotasi/kalibrasi): pudarkan dulu, baru pindahkan window.
            ui.value = previous.hidden()
            delay(160)
        }

        val model = UiModel(item, bubble, layout, profile.tier, settings, isOpen, visible, compactW, expandedH, profile.screenH, expandedW)
        // Kanvas cukup tinggi untuk kartu terbesar, jadi tidak pernah diubah selama animasi.
        val canvasH = min(profile.screenH, layout.y + layout.thickness + max(layout.compactH, dp(230)) + dp(24))
        if (params.width != profile.screenW || params.height != canvasH || params.preferredDisplayModeId != profile.fastModeId) {
            params.width = profile.screenW
            params.height = canvasH
            params.preferredDisplayModeId = profile.fastModeId
            view?.let { windows.updateViewLayout(it, params) }
        }
        if (visible) view?.visibility = View.VISIBLE
        placeTouch(model)
        ui.value = model
        delay(2_000) // pengaman bila animasi tidak pernah selesai
        settle(model)
    }

    private fun placeTouch(model: UiModel) {
        val target = touch ?: return
        if (!model.visible) {
            target.visibility = View.GONE
            return
        }
        val layout = model.layout
        touchParams.width = model.windowWidth
        touchParams.height = model.height
        touchParams.x = when (layout.align) {
            Align.START -> layout.x
            Align.CENTER -> (profile.screenW - model.windowWidth) / 2 + layout.x
            Align.END -> profile.screenW - layout.x - model.windowWidth
        }
        touchParams.y = model.top
        windows.updateViewLayout(target, touchParams)
        target.visibility = View.VISIBLE
    }

    /** Isi pribadi disembunyikan di layar kunci. */
    private fun redact(item: IslandItem): IslandItem =
        if (!item.fromNotification || item.kind == Kind.MEDIA) {
            item
        } else {
            item.copy(title = "Notifikasi", text = "Buka kunci untuk melihat", icon = null, contentIntent = null, actions = emptyList())
        }

    private fun settle(model: UiModel) {
        if (model === ui.value && !model.visible) view?.visibility = View.GONE
    }

    override fun onTap() {
        val model = ui.value ?: return
        touched()
        val intent = model.item?.contentIntent
        if (intent != null && (model.expanded || model.settings.tapOpensApp)) {
            sendPending(this, intent)
            expanded.value = false
        } else {
            expanded.value = true
        }
    }

    override fun expand() {
        touched()
        expanded.value = true
    }

    override fun collapse() {
        expanded.value = false
    }

    override fun dismiss() {
        val item = ui.value?.item ?: return
        expanded.value = false
        if (item.kind == Kind.IDLE) return
        if (item.fromNotification && item.clearable && item.kind != Kind.MEDIA) NotificationService.dismiss(item.key)
        IslandStore.dismiss(item)
    }

    override fun hide() {
        val item = ui.value?.item ?: return
        expanded.value = false
        if (item.kind != Kind.IDLE) IslandStore.dismiss(item)
    }

    override fun openOutput(packageName: String) {
        expanded.value = false
        val panel = Intent("com.android.settings.panel.action.MEDIA_OUTPUT")
            .putExtra("com.android.settings.panel.extra.PACKAGE_NAME", packageName)
        // Tidak semua HP punya panel keluaran suara; cadangannya setelan Bluetooth.
        runCatching { startActivity(panel.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure {
                runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
    }

    fun startDemo() {
        demo?.cancel()
        demo = scope.launch { playDemo { open -> expanded.value = open } }
    }

    fun stopDemo() {
        demo?.cancel()
        demo = null
    }

    override fun touched() {
        touches.value++
    }

    override fun startTimer(minutes: Int) {
        expanded.value = false
        tools.startTimer(minutes * 60_000L)
    }

    override fun startStopwatch() {
        expanded.value = false
        tools.startStopwatch()
    }

    override fun torchOn() {
        expanded.value = false
        tools.setTorch(true)
    }

    override fun launchApp(packageName: String) {
        expanded.value = false
        runCatching {
            packageManager.getLaunchIntentForPackage(packageName)
                ?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    private fun scheduleRescan() {
        handler.removeCallbacks(rescan)
        handler.postDelayed(rescan, 100)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::profile.isInitialized) scheduleRescan()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        tearDown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        tearDown()
        super.onDestroy()
    }

    private fun tearDown() {
        val current = view ?: return
        view = null
        instance = null
        scope.cancel()
        handler.removeCallbacks(rescan)
        events.stop()
        tools.release()
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        prefs(this).unregisterOnSharedPreferenceChangeListener(prefsListener)
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { windows.removeView(current) }
        touch?.let { runCatching { windows.removeView(it) } }
        touch = null
        owner?.destroy()
    }

    companion object {
        /** Dipakai layar aplikasi untuk tombol tes. */
        var instance: IslandService? = null
            private set
    }
}
