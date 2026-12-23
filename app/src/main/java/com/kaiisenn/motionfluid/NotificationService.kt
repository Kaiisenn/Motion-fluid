package com.kaiisenn.motionfluid

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.LruCache

class NotificationService : NotificationListenerService() {

    private val appIcons = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Kunci yang sudah pernah tampil, supaya notifikasi "alert sekali" tidak muncul berulang. */
    private val seen = LinkedHashSet<String>()

    override fun onListenerConnected() {
        instance = this
        runCatching { activeNotifications }.getOrNull()?.forEach { sbn ->
            toItem(sbn)?.takeIf { it.ongoing }?.let(IslandStore::post)
        }
    }

    override fun onListenerDisconnected() {
        instance = null
        IslandStore.clearNotifications()
        requestRebind(ComponentName(this, NotificationService::class.java))
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val item = toItem(sbn)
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
        IslandStore.remove(sbn.key)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        appIcons.evictAll()
    }

    private fun toItem(sbn: StatusBarNotification): IslandItem? {
        val n = sbn.notification
        if (sbn.packageName == packageName) return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (n.visibility == Notification.VISIBILITY_SECRET) return null

        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return null

        val token: MediaSession.Token? = if (Build.VERSION.SDK_INT >= 33) {
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        } else {
            @Suppress("DEPRECATION") extras.getParcelable(Notification.EXTRA_MEDIA_SESSION)
        }
        val playing = token != null &&
            MediaController(this, token).playbackState?.state == PlaybackState.STATE_PLAYING
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progress = if (max > 0) extras.getInt(Notification.EXTRA_PROGRESS, 0).toFloat() / max else null

        val priority = when {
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
            Priority.MEDIA -> playing
            Priority.PROGRESS -> sbn.isOngoing
            Priority.CALL, Priority.TIMER, Priority.NAVIGATION -> sbn.isOngoing
            else -> false
        }

        return IslandItem(
            key = sbn.key,
            title = title.take(80),
            text = text.take(160),
            priority = priority,
            ongoing = ongoing,
            clearable = sbn.isClearable,
            icon = iconFor(sbn),
            contentIntent = n.contentIntent,
            mediaToken = token,
            playing = playing,
            progress = progress?.coerceIn(0f, 1f),
            fromNotification = true,
        )
    }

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
