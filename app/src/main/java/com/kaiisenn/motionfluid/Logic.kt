package com.kaiisenn.motionfluid

import kotlin.math.abs

/** Logika murni (tanpa Android) supaya bisa diuji di GitHub Actions. */

enum class Kind { NOTIFICATION, MEDIA, CALL, TIMER, STOPWATCH, PROGRESS, NAVIGATION, CHARGING, SYSTEM, TORCH, IDLE }

fun formatClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    val h = total / 3600
    val m = total / 60 % 60
    val s = total % 60
    fun two(v: Long) = v.toString().padStart(2, '0')
    return if (h > 0) "$h:${two(m)}:${two(s)}" else "$m:${two(s)}"
}

data class LyricLine(val timeMs: Long, val text: String)

private val lrcStamp = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

fun parseLrc(source: String): List<LyricLine> = source.lineSequence().flatMap { raw ->
    val stamps = lrcStamp.findAll(raw).toList()
    if (stamps.isEmpty()) return@flatMap emptySequence()
    val text = raw.substring(stamps.last().range.last + 1).trim()
    stamps.asSequence().map { m ->
        val (min, sec, frac) = m.destructured
        val millis = if (frac.isEmpty()) 0L else frac.padEnd(3, '0').toLong()
        LyricLine(min.toLong() * 60_000 + sec.toLong() * 1000 + millis, text)
    }
}.sortedBy { it.timeMs }.toList()

/** Indeks baris lirik yang sedang dinyanyikan, atau -1 sebelum baris pertama. */
fun lineAt(lines: List<LyricLine>, positionMs: Long): Int = lines.indexOfLast { it.timeMs <= positionMs }

enum class Swipe { NONE, LEFT, RIGHT, UP, DOWN }

fun classifySwipe(dx: Float, dy: Float, far: Float, near: Float): Swipe = when {
    abs(dx) > far && abs(dx) > abs(dy) -> if (dx < 0) Swipe.LEFT else Swipe.RIGHT
    abs(dy) > near && abs(dy) >= abs(dx) -> if (dy < 0) Swipe.UP else Swipe.DOWN
    else -> Swipe.NONE
}

/** Kapan item harus hilang dari island; null berarti bertahan sampai sumbernya selesai. */
fun deadline(stampMs: Long, ttlMs: Long?, ongoing: Boolean, peekMs: Long): Long? = when {
    ttlMs != null -> stampMs + ttlMs
    !ongoing -> stampMs + peekMs
    else -> null
}

/** Tampilan khusus di atas [Kind]. */
enum class Scene { PLAIN, VOICE, SCREEN_RECORD, SILENT, RING, DND, LOW_BATTERY, ACCESSORY, UNLOCK, CARD, PRIVACY }

/** Tinggi isi kartu terbuka dalam dp, di luar tinggi pil. */
fun expandedContentDp(kind: Kind, hasActions: Boolean, lyrics: Boolean, pinned: Boolean, scene: Scene = Scene.PLAIN): Int = when (scene) {
    Scene.UNLOCK -> 76
    Scene.CARD -> 100
    Scene.VOICE, Scene.SCREEN_RECORD, Scene.ACCESSORY, Scene.DND -> 60
    else -> when (kind) {
        Kind.MEDIA -> if (lyrics) 178 else 152
        Kind.CALL -> if (hasActions) 60 else 72
        Kind.NOTIFICATION, Kind.NAVIGATION -> if (hasActions) 112 else 72
        Kind.TIMER, Kind.STOPWATCH -> 60
        Kind.TORCH -> 112
        Kind.PROGRESS -> if (hasActions) 120 else 88
        Kind.CHARGING, Kind.SYSTEM -> 72
        Kind.IDLE -> if (pinned) 180 else 128
    }
}

/** Notifikasi perekam dikenali dari paket atau teksnya. */
fun recordingScene(packageName: String, title: String, text: String): Scene? {
    val pkg = packageName.lowercase()
    val words = "$title $text".lowercase()
    val screenWords = listOf("rekam layar", "merekam layar", "perekaman layar", "screen record", "recording screen")
    if (listOf("screenrecord", "screen_record").any { it in pkg } || screenWords.any { it in words }) return Scene.SCREEN_RECORD
    val voiceWords = listOf("rekaman suara", "merekam suara", "voice record", "recording audio")
    val voicePackages = listOf("soundrecorder", "voicerecorder", "audiorecorder", "voicenote")
    if (voicePackages.any { it in pkg } || voiceWords.any { it in words }) return Scene.VOICE
    return null
}

/** -1 belok kiri, 1 belok kanan, 0 lurus. */
fun navTurn(words: String): Int {
    val lower = words.lowercase()
    return when {
        Regex("\\b(kiri|left)\\b").containsMatchIn(lower) -> -1
        Regex("\\b(kanan|right)\\b").containsMatchIn(lower) -> 1
        else -> 0
    }
}

/** Jarak seperti "200 m" atau "1,2 km" dari teks navigasi. */
fun navDistance(words: String): String? =
    Regex("(?<![\\w.,])\\d+(?:[.,]\\d+)?\\s?(?:km|m|mi|ft)(?![\\w])", RegexOption.IGNORE_CASE).find(words)?.value

fun isAnswerLabel(label: String) = Regex("\\b(jawab|answer|angkat|terima|accept)\\b", RegexOption.IGNORE_CASE).containsMatchIn(label)

fun isEndLabel(label: String) =
    Regex("\\b(tolak|akhiri|tutup|decline|reject|hang ?up|end|stop|berhenti|hentikan|selesai|batal|cancel)\\b", RegexOption.IGNORE_CASE)
        .containsMatchIn(label)

private val walletPackages = listOf("id.dana", "ovo.id", "com.gojek.gopay", "com.gojek.app", "com.shopee.id", "com.telkom.mwallet")

/** Pembayaran sukses dari aplikasi dompet digital. */
fun isPaymentDone(packageName: String, title: String, text: String): Boolean {
    if (packageName !in walletPackages) return false
    val words = "$title $text".lowercase()
    return Regex("(pembayaran|bayar|transaksi|transfer|payment).*(berhasil|sukses|successful)|(berhasil|sukses) (bayar|membayar|transfer)")
        .containsMatchIn(words)
}

/** Warna paling hidup dari sampel piksel ARGB, untuk aksen dari sampul lagu. */
fun vividColor(pixels: IntArray): Int? {
    var best: Int? = null
    var bestScore = 0.12f
    for (p in pixels) {
        val r = p shr 16 and 0xFF
        val g = p shr 8 and 0xFF
        val b = p and 0xFF
        val max = maxOf(r, g, b)
        if (max == 0) continue
        val saturation = (max - minOf(r, g, b)) / max.toFloat()
        val score = saturation * (max / 255f)
        if (score > bestScore) {
            bestScore = score
            // Terangkan supaya terbaca di atas hitam.
            val lift = 255f / max
            best = (0xFF shl 24) or ((r * lift).toInt() shl 16) or ((g * lift).toInt() shl 8) or (b * lift).toInt()
        }
    }
    return best
}
