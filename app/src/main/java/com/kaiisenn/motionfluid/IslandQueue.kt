package com.kaiisenn.motionfluid

/** Urutan antrean island. Murni Kotlin supaya bisa diuji tanpa perangkat. */
object Priority {
    const val OTHER = 1
    const val MESSAGE = 2
    const val PROGRESS = 3
    const val MEDIA = 4
    const val NAVIGATION = 5
    const val TIMER = 6
    const val CALL = 7

    /** Peringatan singkat boleh menyela aktivitas berjalan, kecuali panggilan. */
    fun rank(priority: Int, ongoing: Boolean): Int = when {
        priority == CALL -> 100
        ongoing -> priority
        else -> priority + 10
    }
}

const val MAX_QUEUE = 16

fun <T> upsert(list: List<T>, item: T, key: (T) -> String, rank: (T) -> Int): List<T> =
    (listOf(item) + list.filterNot { key(it) == key(item) })
        .sortedByDescending(rank) // stabil: yang terbaru menang bila rank sama
        .take(MAX_QUEUE)
