package com.kaiisenn.motionfluid

import android.content.Context
import android.content.SharedPreferences

fun prefs(context: Context): SharedPreferences =
    context.getSharedPreferences("motion_fluid", Context.MODE_PRIVATE)

fun loadCalibration(context: Context): Calibration = prefs(context).let {
    Calibration(it.getFloat("offset_x", 0f), it.getFloat("offset_y", 0f), it.getFloat("scale", 1f))
}

fun saveCalibration(context: Context, c: Calibration) {
    prefs(context).edit()
        .putFloat("offset_x", c.offsetX)
        .putFloat("offset_y", c.offsetY)
        .putFloat("scale", c.scale)
        .apply()
}

enum class IslandStyle(val label: String) { BLACK("Hitam"), GLASS("Kaca"), TINT("Warna") }

enum class Motion(val label: String, val damping: Float, val stiffness: Float) {
    SMOOTH("Halus", 0.82f, 380f),
    BOUNCY("Kenyal", 0.62f, 420f),
    SNAPPY("Cepat", 0.92f, 850f),
    SOFT("Lembut", 1f, 220f),
}

enum class Event(val label: String) {
    CHARGING("Pengisian daya"),
    LOW_BATTERY("Baterai lemah"),
    HEADPHONES("Headset tersambung"),
    RINGER("Mode dering / getar / senyap"),
    AIRPLANE("Mode pesawat"),
    DND("Jangan ganggu"),
    NETWORK("Wi-Fi dan data"),
    TORCH("Senter"),
    UNLOCK("Buka kunci"),
    PRIVACY("Indikator kamera dan mik"),
}

/** 0 = ikut warna sampul lagu / bawaan. */
val accentChoices = listOf(0, 0xFF7FE7FF.toInt(), 0xFFB79CFF.toInt(), 0xFFFF8FB8.toInt(), 0xFF7CF5A5.toInt(), 0xFFFFC66B.toInt())
const val DEFAULT_ACCENT = 0xFF7FE7FF.toInt()

data class AppSettings(
    val style: IslandStyle = IslandStyle.BLACK,
    val motion: Motion = Motion.SMOOTH,
    val speed: Float = 1f,
    val opacity: Float = 0.88f,
    val corner: Float = 30f,
    val accent: Int = 0,
    val glow: Boolean = true,
    val showIdle: Boolean = false,
    val bubble: Boolean = true,
    val hideLandscape: Boolean = false,
    val haptics: Boolean = true,
    val tapOpensApp: Boolean = false,
    val lyrics: Boolean = false,
    val quickReply: Boolean = true,
    val peekSeconds: Float = 4f,
    val collapseSeconds: Float = 8f,
    val disabledEvents: Set<String> = emptySet(),
    val blocked: Set<String> = emptySet(),
    val pinned: Set<String> = emptySet(),
) {
    fun on(event: Event) = event.name !in disabledEvents
}

fun loadSettings(context: Context): AppSettings {
    val p = prefs(context)
    val d = AppSettings()
    return AppSettings(
        style = IslandStyle.entries.getOrElse(p.getInt("style", 0)) { d.style },
        motion = Motion.entries.getOrElse(p.getInt("motion", 0)) { d.motion },
        speed = p.getFloat("speed", d.speed),
        opacity = p.getFloat("opacity", d.opacity),
        corner = p.getFloat("corner", d.corner),
        accent = p.getInt("accent", d.accent),
        glow = p.getBoolean("glow", d.glow),
        showIdle = p.getBoolean("idle", d.showIdle),
        bubble = p.getBoolean("bubble", d.bubble),
        hideLandscape = p.getBoolean("hide_landscape", d.hideLandscape),
        haptics = p.getBoolean("haptics", d.haptics),
        tapOpensApp = p.getBoolean("tap_opens", d.tapOpensApp),
        lyrics = p.getBoolean("lyrics", d.lyrics),
        quickReply = p.getBoolean("quick_reply", d.quickReply),
        peekSeconds = p.getFloat("peek", d.peekSeconds),
        collapseSeconds = p.getFloat("collapse", d.collapseSeconds),
        disabledEvents = p.getStringSet("events_off", d.disabledEvents)!!.toSet(),
        blocked = p.getStringSet("blocked", d.blocked)!!.toSet(),
        pinned = p.getStringSet("pinned", d.pinned)!!.toSet(),
    )
}

fun saveSettings(context: Context, s: AppSettings) {
    prefs(context).edit()
        .putInt("style", s.style.ordinal)
        .putInt("motion", s.motion.ordinal)
        .putFloat("speed", s.speed)
        .putFloat("opacity", s.opacity)
        .putFloat("corner", s.corner)
        .putInt("accent", s.accent)
        .putBoolean("glow", s.glow)
        .putBoolean("idle", s.showIdle)
        .putBoolean("bubble", s.bubble)
        .putBoolean("hide_landscape", s.hideLandscape)
        .putBoolean("haptics", s.haptics)
        .putBoolean("tap_opens", s.tapOpensApp)
        .putBoolean("lyrics", s.lyrics)
        .putBoolean("quick_reply", s.quickReply)
        .putFloat("peek", s.peekSeconds)
        .putFloat("collapse", s.collapseSeconds)
        .putStringSet("events_off", s.disabledEvents)
        .putStringSet("blocked", s.blocked)
        .putStringSet("pinned", s.pinned)
        .apply()
}
