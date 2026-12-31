package ru.musixai.app.feature.library

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import ru.musixai.app.core.data.ShelfRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The shelf's covers ahead of the library (the owner, 2026-12-31: on the first visit they stood see-through
 * until they loaded). A shelf that comes — from the phone's own copy at the start, from the server later —
 * has its five covers fetched at once, in the size the shelf draws them.
 */
@Singleton
class ShelfWarmup @Inject constructor(@ApplicationContext private val ctx: Context, private val shelves: ShelfRepository) {
    suspend fun follow() = shelves.shelf.filterNotNull().distinctUntilChangedBy { s -> s.albums.map { it.image?.id } }.collect { s ->
        val loader = SingletonImageLoader.get(ctx)
        for (url in s.coverUrls(ctx.resources.displayMetrics.density)) loader.enqueue(ImageRequest.Builder(ctx).data(url).build())
    }
}
