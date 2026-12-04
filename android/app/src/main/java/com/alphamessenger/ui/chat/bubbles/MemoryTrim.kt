package com.alphamessenger.ui.chat.bubbles

import android.content.ComponentCallbacks2

/**
 * Gives decoded pictures and kept chat snapshots back to the system under memory
 * pressure only (not on every trip to the background, which would make chats reload):
 * half when memory is critical in use, nearly all when the process is next to be killed.
 */
object MemoryTrim {
    @Suppress("DEPRECATION")
    fun onTrim(level: Int) {
        val all = level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE
        val half = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL && level < ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        if (!all && !half) return
        listOf<android.util.LruCache<*, *>>(PosterBitmapCache, VideoThumbCache, MediaImageCache, DocumentThumbCache, ThumbBitmapCache)
            .forEach { if (all) it.evictAll() else it.trimToSize(it.maxSize() / 2) }
        com.alphamessenger.ui.chat.ConversationSnapshotCache.trim(if (all) 4 else 8)
        if (all) com.alphamessenger.ui.contacts.ContactInfoCache.trim()
    }
}
