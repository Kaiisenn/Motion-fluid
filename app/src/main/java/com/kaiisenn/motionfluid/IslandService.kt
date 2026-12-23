package com.kaiisenn.motionfluid

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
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
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class UiModel(
    val item: IslandItem?,
    val layout: IslandLayout,
    val tier: Tier,
    val expanded: Boolean,
    val visible: Boolean,
) {
    val width get() = if (!visible) layout.thickness else if (expanded) layout.expandedW else layout.compactW
    val height get() = if (!visible) layout.thickness else if (expanded) layout.expandedH else layout.compactH
}

class IslandService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val expanded = MutableStateFlow(false)
    private val refresh = MutableStateFlow(0)
    private val ui = MutableStateFlow<UiModel?>(null)

    private lateinit var windows: WindowManager
    private lateinit var profile: DeviceProfile
    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null
    private val params = WindowManager.LayoutParams()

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
        createWindow()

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
            combine(IslandStore.items, expanded, refresh) { items, open, _ -> items.firstOrNull() to open }
                .collectLatest { (item, open) -> render(item, open) }
        }
        // Peringatan singkat hilang dari island setelah 4 detik (notifikasinya tetap ada).
        scope.launch {
            combine(IslandStore.items.map { it.firstOrNull() }, expanded) { item, open -> item to open }
                .distinctUntilChanged { a, b -> a.first?.stamp == b.first?.stamp && a.second == b.second }
                .collectLatest { (item, open) ->
                    if (item != null && !item.ongoing && !open) {
                        delay(4_000)
                        IslandStore.remove(item.key)
                    }
                }
        }
        // Kartu yang dibiarkan terbuka menutup sendiri.
        scope.launch {
            expanded.collectLatest { open ->
                if (open) {
                    delay(8_000)
                    expanded.value = false
                }
            }
        }
    }

    private fun createWindow() {
        params.apply {
            type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            format = PixelFormat.TRANSLUCENT
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            width = 1
            height = 1
            if (Build.VERSION.SDK_INT >= 30) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0 // jangan digeser ke bawah status bar
            } else {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val overlayOwner = OverlayOwner().also { owner = it }
        view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(overlayOwner)
            setViewTreeSavedStateRegistryOwner(overlayOwner)
            visibility = View.GONE
            setContent {
                Island(
                    models = ui,
                    onTap = ::onTap,
                    onExpand = { expanded.value = true },
                    onCollapse = { expanded.value = false },
                    onDismiss = ::onDismiss,
                    onSettled = ::settle,
                )
            }
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) expanded.value = false
                false
            }
        }
        windows.addView(view, params)
    }

    private suspend fun render(item: IslandItem?, open: Boolean) {
        val layout = layoutFor(
            profile.screenW, profile.screenH, profile.density, profile.statusBarH,
            profile.hole, loadCalibration(this),
        )
        val screenOn = getSystemService(PowerManager::class.java).isInteractive
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val shown = if (locked && item?.fromNotification == true) {
            item.copy(title = "Notifikasi", text = "Buka kunci untuk melihat", icon = null, mediaToken = null, contentIntent = null)
        } else {
            item
        }
        val visible = shown != null && screenOn
        if (!visible) expanded.value = false

        val previous = ui.value
        val moved = previous != null && previous.layout.let {
            it.align != layout.align || it.x != layout.x || it.y != layout.y || it.vertical != layout.vertical
        }
        if (moved && previous!!.visible) {
            // Pindah posisi (rotasi/kalibrasi): pudarkan dulu, baru pindahkan window.
            ui.value = previous.copy(visible = false, expanded = false)
            delay(160)
        }

        val model = UiModel(shown ?: previous?.item, layout, profile.tier, open && visible, visible)
        params.gravity = Gravity.TOP or when (layout.align) {
            Align.START -> Gravity.LEFT
            Align.CENTER -> Gravity.CENTER_HORIZONTAL
            Align.END -> Gravity.RIGHT
        }
        params.x = layout.x
        params.y = layout.y
        params.preferredDisplayModeId = profile.fastModeId
        if (visible || view?.visibility == View.VISIBLE) {
            // Window dibesarkan sekali ke gabungan ukuran lama dan baru sebelum animasi.
            resize(maxOf(if (moved) 0 else params.width, model.width), maxOf(if (moved) 0 else params.height, model.height))
            view?.visibility = View.VISIBLE
        }
        ui.value = model
        delay(1_200) // pengaman bila animasi tidak pernah selesai
        settle(model)
    }

    private fun settle(model: UiModel) {
        if (model !== ui.value) return
        if (model.visible) resize(model.width, model.height) else view?.visibility = View.GONE
    }

    private fun resize(width: Int, height: Int) {
        val target = view ?: return
        params.width = width
        params.height = height
        windows.updateViewLayout(target, params)
    }

    private fun onTap() {
        val model = ui.value ?: return
        if (!model.expanded) {
            expanded.value = true
            return
        }
        val intent = model.item?.contentIntent ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                val options = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
                intent.send(this, 0, null, null, null, null, options.toBundle())
            } else {
                intent.send()
            }
        }
        expanded.value = false
    }

    private fun onDismiss() {
        val item = ui.value?.item ?: return
        expanded.value = false
        if (item.fromNotification && item.clearable) NotificationService.dismiss(item.key)
        IslandStore.remove(item.key)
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
        scope.cancel()
        handler.removeCallbacks(rescan)
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        prefs(this).unregisterOnSharedPreferenceChangeListener(prefsListener)
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { windows.removeView(current) }
        owner?.destroy()
    }
}
