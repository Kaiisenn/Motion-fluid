package com.kaiisenn.motionfluid

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import kotlinx.coroutines.delay

private const val GREEN = 0xFF5CF27A.toInt()
private const val RED = 0xFFFF6B6B.toInt()
private const val BLUE = 0xFF6FC3FF.toInt()
private const val PURPLE = 0xFFB79CFF.toInt()
private const val ORANGE = 0xFFFFA53B.toInt()

/** Gambar contoh: gradasi dengan huruf opsional. */
private fun art(from: Int, to: Int, letter: String = ""): Bitmap {
    val size = 128
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, 0f, size.toFloat(), from, to, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
    if (letter.isNotEmpty()) {
        paint.shader = null
        paint.color = 0xFFFFFFFF.toInt()
        paint.textSize = 64f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(letter, size / 2f, size / 2f + 22f, paint)
    }
    return bitmap
}

/**
 * Semua adegan diputar berurutan di island asli, supaya animasinya bisa dinilai tanpa
 * menunggu telepon atau notifikasi sungguhan. [open] membuka atau menutup kartu.
 */
suspend fun playDemo(open: (Boolean) -> Unit) {
    var last: String? = null
    fun show(item: IslandItem) {
        IslandStore.remove(item.key)
        IslandStore.post(item)
        val previous = last
        if (previous != null && previous != item.key) IslandStore.remove(previous)
        last = item.key
    }
    fun item(
        key: String,
        title: String,
        text: String = "",
        kind: Kind = Kind.SYSTEM,
        priority: Int = Priority.CALL,
        scene: Scene = Scene.PLAIN,
        glyph: Glyph? = null,
        accent: Int? = null,
    ) = IslandItem("demo-$key", title, text, priority, ongoing = true, kind = kind, scene = scene, glyph = glyph, accent = accent)

    fun now() = SystemClock.elapsedRealtime()
    val none: (String?) -> Unit = {}
    val sunset = art(0xFFFF8A00.toInt(), 0xFFB98CFF.toInt())
    val ocean = art(0xFF4B5CF0.toInt(), 0xFF7FE7FF.toInt())

    try {
        // Panggilan berjalan, lalu musik memisah jadi gelembung.
        val call = item("call", "Ibu", kind = Kind.CALL, glyph = Glyph.PHONE, accent = GREEN).copy(chronoBase = now() - 2_000)
        show(call)
        delay(2_200)
        IslandStore.post(
            item("bubble", "Glow", "Echo", Kind.MEDIA, Priority.MEDIA, accent = 0xFFFF8FB8.toInt()).copy(icon = sunset, playing = true),
        )
        delay(2_400)
        IslandStore.remove("demo-bubble")
        delay(900)

        show(
            item("ring", "Ibu", "Panggilan masuk", Kind.CALL, glyph = Glyph.PHONE, accent = GREEN).copy(
                icon = art(0xFF34C759.toInt(), 0xFF0A6B4E.toInt(), "I"), autoExpand = true,
                actions = listOf(IslandAction("Tolak", run = none), IslandAction("Jawab", run = none)),
            ),
        )
        delay(2_800)

        show(item("unlock", "Terbuka", scene = Scene.UNLOCK, glyph = Glyph.UNLOCK, accent = GREEN).copy(autoExpand = true))
        delay(2_600)

        show(
            item("voice", "Perekam", kind = Kind.TIMER, scene = Scene.VOICE, accent = RED)
                .copy(chronoBase = now() - 74_000, autoExpand = true, actions = listOf(IslandAction("Berhenti", run = none))),
        )
        delay(3_000)

        val music = item("music", "Glow", "Echo", Kind.MEDIA, accent = 0xFFFF8FB8.toInt()).copy(icon = sunset, playing = true, autoExpand = true)
        show(music)
        delay(2_200)
        IslandStore.post(music.copy(title = "Pulse", icon = ocean, accent = BLUE))
        delay(2_200)

        val timer = item("timer", "Timer", kind = Kind.TIMER, glyph = Glyph.TIMER, accent = ORANGE).copy(
            chronoBase = now() + 23_000, chronoDown = true, totalMs = 60_000,
            actions = listOf(IslandAction("Jeda", run = none), IslandAction("Batal", run = none)),
        )
        show(timer)
        delay(1_800)
        open(true)
        delay(2_600)

        val card = item("card", "Pembayaran", "Berhasil", scene = Scene.CARD, accent = GREEN).copy(autoExpand = true)
        show(card)
        delay(2_800)
        open(false)
        delay(1_400)

        show(item("charge", "Mengisi daya", "70%", Kind.CHARGING, glyph = Glyph.BOLT, accent = GREEN).copy(level = 70))
        delay(2_200)

        show(item("nav", "900 ft", "Page St, belok kanan", Kind.NAVIGATION, glyph = Glyph.NAV, accent = BLUE))
        delay(1_800)
        open(true)
        delay(2_000)
        open(false)

        show(item("low", "Baterai lemah", "20%", scene = Scene.LOW_BATTERY, accent = RED).copy(level = 20))
        delay(2_200)

        show(
            item("screen", "Rekam layar", kind = Kind.TIMER, scene = Scene.SCREEN_RECORD, accent = RED)
                .copy(chronoBase = now() - 2_000, actions = listOf(IslandAction("Berhenti", run = none))),
        )
        delay(1_800)
        open(true)
        delay(2_400)
        open(false)

        show(item("silent", "Senyap", scene = Scene.SILENT, glyph = Glyph.BELL_OFF, accent = RED))
        delay(2_200)
        show(item("silent", "Dering", scene = Scene.RING, glyph = Glyph.BELL, accent = BLUE))
        delay(2_000)

        show(item("dnd", "Jangan ganggu", "Aktif", scene = Scene.DND, glyph = Glyph.MOON, accent = PURPLE))
        delay(1_600)
        open(true)
        delay(2_200)
        open(false)

        show(item("buds", "Earbuds", "Tersambung", scene = Scene.ACCESSORY, glyph = Glyph.EARBUDS, accent = GREEN).copy(autoExpand = true))
        delay(2_600)

        val share = item("share", "Mengirim", "1 foto", Kind.PROGRESS, glyph = Glyph.DOWNLOAD, accent = BLUE).copy(progress = 0f, autoExpand = true)
        show(share)
        for (step in 1..10) {
            delay(220)
            IslandStore.post(share.copy(progress = step / 10f))
        }
        delay(1_400)
    } finally {
        // Juga saat dihentikan di tengah jalan.
        open(false)
        IslandStore.items.value.filter { it.key.startsWith("demo-") }.forEach { IslandStore.remove(it.key) }
    }
}
