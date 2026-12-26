package com.kaiisenn.motionfluid

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.LruCache
import kotlin.math.max

/** Mengirim PendingIntent milik aplikasi lain; aman dipanggil walau sudah kedaluwarsa. */
fun sendPending(context: Context, intent: PendingIntent, fill: Intent? = null) {
    runCatching {
        if (Build.VERSION.SDK_INT >= 34) {
            val options = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
            )
            intent.send(context, 0, fill, null, null, null, options.toBundle())
        } else {
            intent.send(context, 0, fill)
        }
    }
}

class NotificationService : NotificationListenerService() {

    private val appIcons = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Kunci yang sudah pernah tampil, supaya notifikasi "alert sekali" tidak muncul berulang. */
    private val seen = LinkedHashSet<String>()

    /** Awal perekaman dan durasi penuh timer yang tidak disebutkan notifikasinya. */
    private val started = HashMap<String, Long>()
    private val totals = HashMap<String, Long>()

    override fun onListenerConnected() {
        instance = this
        runCatching { activeNotifications }.getOrNull()?.forEach { sbn ->
            safeItem(sbn)?.takeIf { it.ongoing && it.ttlMs == null }?.let(IslandStore::post)
        }
    }

    override fun onListenerDisconnected() {
        instance = null
        IslandStore.clearNotifications()
        requestRebind(ComponentName(this, NotificationService::class.java))
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val item = safeItem(sbn)
        if (item == null) {
            IslandStore.remove(sbn.key)
            return
        }
        val alertOnce = sbn.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0
        val repeated = !seen.add(sbn.key)
        if (seen.size > 64) seen.remove(seen.first())
        if (repeated && alertOnce && !item.ongoing) return
        IslandStore.post(item)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        seen.remove(sbn.key)
        started.remove(sbn.key)
        totals.remove(sbn.key)
        IslandStore.remove(sbn.key)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        appIcons.evictAll()
    }

    /** Notifikasi aneh dari satu aplikasi tidak boleh menjatuhkan layanan. */
    private fun safeItem(sbn: StatusBarNotification): IslandItem? = runCatching { toItem(sbn) }.getOrNull()

    private fun toItem(sbn: StatusBarNotification): IslandItem? {
        val n = sbn.notification
        if (sbn.packageName == packageName) return null
        if (sbn.packageName in loadSettings(this).blocked) return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (n.visibility == Notification.VISIBILITY_SECRET) return null

        val extras = n.extras
        val token: MediaSession.Token? = if (Build.VERSION.SDK_INT >= 33) {
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        } else {
            @Suppress("DEPRECATION") extras.getParcelable(Notification.EXTRA_MEDIA_SESSION)
        }
        val controller = token?.let { MediaController(this, it) }
        val meta = controller?.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val recording = if (sbn.isOngoing) recordingScene(sbn.packageName, title, text) else null
        if (title.isBlank() && text.isBlank() && recording == null) return null
        val paid = isPaymentDone(sbn.packageName, title, text)

        val playing = controller?.playbackState?.state == PlaybackState.STATE_PLAYING
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progress = if (max > 0) extras.getInt(Notification.EXTRA_PROGRESS, 0).toFloat() / max else null

        val priority = when {
            recording != null -> Priority.TIMER
            n.category == Notification.CATEGORY_CALL -> Priority.CALL
            n.category == Notification.CATEGORY_ALARM ||
                n.category == Notification.CATEGORY_STOPWATCH -> Priority.TIMER
            n.category == Notification.CATEGORY_NAVIGATION -> Priority.NAVIGATION
            token != null -> Priority.MEDIA
            progress != null -> Priority.PROGRESS
            n.category == Notification.CATEGORY_MESSAGE -> Priority.MESSAGE
            else -> Priority.OTHER
        }

        // Notifikasi senyap biasa (mis. "USB debugging aktif") tidak ditampilkan.
        if (priority <= Priority.MESSAGE) {
            val ranking = Ranking()
            if (currentRanking.getRanking(sbn.key, ranking) &&
                ranking.importance < NotificationManager.IMPORTANCE_DEFAULT
            ) return null
            if (sbn.isOngoing) return null
        }

        val ongoing = when (priority) {
            Priority.MEDIA -> true
            Priority.PROGRESS, Priority.CALL, Priority.TIMER, Priority.NAVIGATION -> sbn.isOngoing || recording != null
            else -> false
        }
        val kind = when (priority) {
            Priority.CALL -> Kind.CALL
            Priority.TIMER -> Kind.TIMER
            Priority.NAVIGATION -> Kind.NAVIGATION
            Priority.MEDIA -> Kind.MEDIA
            Priority.PROGRESS -> Kind.PROGRESS
            else -> Kind.NOTIFICATION
        }

        val chrono = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && n.`when` > 0
        val now = SystemClock.elapsedRealtime()
        val countDown = extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)
        var chronoBase = if (chrono) now + (n.`when` - System.currentTimeMillis()) else null
        // Banyak perekam tidak memakai chronometer: hitung sejak pertama terlihat.
        if (chronoBase == null && recording != null) chronoBase = started.getOrPut(sbn.key) { now }
        val total = if (kind == Kind.TIMER && countDown && chronoBase != null) {
            max(totals[sbn.key] ?: 0L, chronoBase - now).also { totals[sbn.key] = it }
        } else {
            null
        }
        // Ikon besar navigasi biasanya panah belokan; ikon aplikasi diganti panah gambar sendiri.
        val icon = when {
            recording != null -> null
            kind == Kind.NAVIGATION -> largeIcon(sbn)
            else -> iconFor(sbn)
        }
        val actions = actionsFor(n, kind)

        return IslandItem(
            key = sbn.key,
            title = title.take(80),
            text = text.take(160),
            priority = priority,
            ongoing = ongoing,
            kind = kind,
            clearable = sbn.isClearable,
            icon = icon,
            contentIntent = n.contentIntent,
            mediaToken = token,
            playing = playing,
            progress = progress?.coerceIn(0f, 1f),
            fromNotification = true,
            actions = actions,
            chronoBase = chronoBase,
            chronoDown = countDown,
            totalMs = total,
            scene = recording ?: if (paid) Scene.CARD else Scene.PLAIN,
            // Panggilan berdering dan pembayaran terbuka sendiri.
            autoExpand = paid || (kind == Kind.CALL && actions.any { isAnswerLabel(it.label) }),
            accent = when {
                recording != null -> 0xFFFF6B6B.toInt()
                kind == Kind.MEDIA -> icon?.let(::accentOf)
                else -> null
            },
            glyph = when (kind) {
                Kind.CALL -> Glyph.PHONE
                Kind.NAVIGATION -> Glyph.NAV
                Kind.TIMER -> Glyph.TIMER
                else -> null
            },
            // Musik yang dijeda tetap ada sebentar, lalu menghilang.
            ttlMs = if (kind == Kind.MEDIA && !playing) 30_000L else if (paid) 3_500L else null,
        )
    }

    private fun actionsFor(n: Notification, kind: Kind): List<IslandAction> {
        val result = ArrayList<IslandAction>()
        if (kind == Kind.MEDIA) return result
        if (kind == Kind.CALL) {
            // CallStyle menyimpan tombolnya di extras.
            listOf("android.answerIntent" to "Jawab", "android.declineIntent" to "Tolak", "android.hangUpIntent" to "Akhiri")
                .forEach { (key, label) ->
                    @Suppress("DEPRECATION")
                    val intent: PendingIntent? = n.extras.getParcelable(key)
                    if (intent != null) result += IslandAction(label) { sendPending(this, intent) }
                }
            if (result.isNotEmpty()) return result
        }
        n.actions?.forEach { action ->
            val intent = action.actionIntent ?: return@forEach
            val label = action.title?.toString().orEmpty()
            if (label.isBlank() || result.size >= 3) return@forEach
            val input: RemoteInput? = action.remoteInputs?.firstOrNull { it.allowFreeFormInput }
            result += if (input != null) {
                IslandAction(label, reply = true) { reply ->
                    if (reply != null) {
                        val fill = Intent()
                        RemoteInput.addResultsToIntent(
                            arrayOf(input), fill,
                            Bundle().apply { putCharSequence(input.resultKey, reply) },
                        )
                        sendPending(this, intent, fill)
                    }
                }
            } else {
                IslandAction(label) { sendPending(this, intent) }
            }
        }
        return result
    }

    private fun accentOf(bitmap: Bitmap): Int? = runCatching {
        val small = Bitmap.createScaledBitmap(bitmap, 12, 12, true)
        val pixels = IntArray(144)
        small.getPixels(pixels, 0, 12, 0, 0, 12, 12)
        vividColor(pixels)
    }.getOrNull()

    private fun largeIcon(sbn: StatusBarNotification): Bitmap? = runCatching {
        sbn.notification.getLargeIcon()?.loadDrawable(this)?.toBitmap(256)
    }.getOrNull()

    private fun iconFor(sbn: StatusBarNotification): Bitmap? = runCatching {
        sbn.notification.getLargeIcon()?.loadDrawable(this)?.let { return@runCatching it.toBitmap(256) }
        appIcons.get(sbn.packageName) ?: packageManager.getApplicationIcon(sbn.packageName)
            .toBitmap(96)
            .also { appIcons.put(sbn.packageName, it) }
    }.getOrNull()

    private fun Drawable.toBitmap(limit: Int): Bitmap {
        val w = intrinsicWidth.takeIf { it > 0 } ?: limit
        val h = intrinsicHeight.takeIf { it > 0 } ?: limit
        val scale = minOf(1f, limit.toFloat() / maxOf(w, h))
        val bitmap = Bitmap.createBitmap(
            (w * scale).toInt().coerceAtLeast(1),
            (h * scale).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        setBounds(0, 0, bitmap.width, bitmap.height)
        draw(Canvas(bitmap))
        return bitmap
    }

    companion object {
        private var instance: NotificationService? = null

        fun dismiss(key: String) {
            runCatching { instance?.cancelNotification(key) }
        }
    }
}
