package com.kaiisenn.motionfluid

import android.app.PendingIntent
import android.graphics.Bitmap
import android.media.session.MediaSession
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Tombol di kartu island. [reply] berarti tombol menerima teks balasan. */
class IslandAction(val label: String, val reply: Boolean = false, val run: (String?) -> Unit)

data class IslandItem(
    val key: String,
    val title: String,
    val text: String,
    val priority: Int,
    val ongoing: Boolean,
    val kind: Kind = Kind.NOTIFICATION,
    val clearable: Boolean = true,
    val icon: Bitmap? = null,
    val contentIntent: PendingIntent? = null,
    val mediaToken: MediaSession.Token? = null,
    val playing: Boolean = false,
    val progress: Float? = null,
    val fromNotification: Boolean = false,
    val actions: List<IslandAction> = emptyList(),
    /** Acuan waktu berjalan dalam skala elapsedRealtime. */
    val chronoBase: Long? = null,
    val chronoDown: Boolean = false,
    /** Waktu yang dibekukan saat jeda. */
    val frozenMs: Long? = null,
    val level: Int? = null,
    val accent: Int? = null,
    val glyph: Glyph? = null,
    val ttlMs: Long? = null,
    val stamp: Long = SystemClock.elapsedRealtime(),
    val scene: Scene = Scene.PLAIN,
    /** Terbuka sendiri saat pertama muncul (panggilan masuk, buka kunci, dan sejenisnya). */
    val autoExpand: Boolean = false,
    /** Durasi penuh timer, untuk cincin sisa waktu. */
    val totalMs: Long? = null,
)

enum class Glyph { BOLT, BATTERY, HEADPHONES, BELL, BELL_OFF, VIBRATE, PLANE, MOON, WIFI, TORCH, UNLOCK, TIMER, STOPWATCH, PHONE, NAV, DOWNLOAD, MUSIC, HOME, PALETTE, SPARK, MORE, PLAY, PAUSE, PREV, NEXT, CLOSE, SPEAKER, CAMERA, MIC, CHECK, EARBUDS, TURN_LEFT, TURN_RIGHT, STRAIGHT }

object IslandStore {
    private val state = MutableStateFlow<List<IslandItem>>(emptyList())
    val items: StateFlow<List<IslandItem>> = state

    /** Aktivitas yang sengaja digeser pengguna: jangan muncul lagi sampai judulnya berganti. */
    private val hidden = HashMap<String, String>()

    fun post(item: IslandItem) {
        if (hidden[item.key] == item.title) return
        hidden.remove(item.key)
        state.update { list -> upsert(list, item, { it.key }, { Priority.rank(it.priority, it.ongoing) }) }
    }

    /** Sumbernya selesai. */
    fun remove(key: String) {
        hidden.remove(key)
        expire(key)
    }

    fun expire(key: String) = state.update { list -> list.filterNot { it.key == key } }

    fun dismiss(item: IslandItem) {
        if (item.ongoing) hidden[item.key] = item.title
        expire(item.key)
    }

    fun clearTransient() = state.update { list -> list.filter { it.ongoing && it.ttlMs == null } }

    fun clearNotifications() = state.update { list -> list.filterNot { it.fromNotification } }
}
