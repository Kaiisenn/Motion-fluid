package com.kaiisenn.motionfluid

import android.app.PendingIntent
import android.graphics.Bitmap
import android.media.session.MediaSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

data class IslandItem(
    val key: String,
    val title: String,
    val text: String,
    val priority: Int,
    val ongoing: Boolean,
    val clearable: Boolean = true,
    val icon: Bitmap? = null,
    val contentIntent: PendingIntent? = null,
    val mediaToken: MediaSession.Token? = null,
    val playing: Boolean = false,
    val progress: Float? = null,
    val fromNotification: Boolean = false,
    val stamp: Long = System.nanoTime(),
)

object IslandStore {
    private val state = MutableStateFlow<List<IslandItem>>(emptyList())
    val items: StateFlow<List<IslandItem>> = state

    fun post(item: IslandItem) = state.update { list ->
        upsert(list, item, { it.key }, { Priority.rank(it.priority, it.ongoing) })
    }

    fun remove(key: String) = state.update { list -> list.filterNot { it.key == key } }

    fun clearTransient() = state.update { list -> list.filter { it.ongoing } }

    fun clearNotifications() = state.update { list -> list.filterNot { it.fromNotification } }
}
