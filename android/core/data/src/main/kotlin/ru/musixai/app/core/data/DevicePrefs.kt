package ru.musixai.app.core.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemePref { System, Dark, Light }

/** How the listener left the library: the pinched density (2–4 columns), tiles or rows, the sort of each wall. */
data class LibraryLook(
    val albumCols: Int = 2,
    val artistCols: Int = 2,
    val albumRows: Boolean = false,
    val artistRows: Boolean = false,
    val albumSort: AlbumSort = AlbumSort.Plays,
    val artistSort: ArtistSort = ArtistSort.Plays,
)

/** Per-device preferences (not synced): the theme, the library's look, the media cache. */
@Singleton
class DevicePrefs @Inject constructor(@ApplicationContext private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("musix_device", Context.MODE_PRIVATE)
    private val _theme = MutableStateFlow(runCatching { ThemePref.valueOf(prefs.getString("theme", "System")!!) }.getOrDefault(ThemePref.System))
    val theme: StateFlow<ThemePref> = _theme

    fun setTheme(t: ThemePref) { prefs.edit().putString("theme", t.name).apply(); _theme.value = t }

    /** Read at once, so the library's first frame already has the density it was left with. */
    var libraryLook: LibraryLook
        get() {
            val d = LibraryLook()
            return LibraryLook(
                albumCols = prefs.getInt("library.albumCols", d.albumCols).coerceIn(2, 4),
                artistCols = prefs.getInt("library.artistCols", d.artistCols).coerceIn(2, 4),
                albumRows = prefs.getBoolean("library.albumRows", d.albumRows),
                artistRows = prefs.getBoolean("library.artistRows", d.artistRows),
                albumSort = AlbumSort.entries.find { it.name == prefs.getString("library.albumSort", null) } ?: d.albumSort,
                artistSort = ArtistSort.entries.find { it.name == prefs.getString("library.artistSort", null) } ?: d.artistSort,
            )
        }
        set(v) = prefs.edit()
            .putInt("library.albumCols", v.albumCols)
            .putInt("library.artistCols", v.artistCols)
            .putBoolean("library.albumRows", v.albumRows)
            .putBoolean("library.artistRows", v.artistRows)
            .putString("library.albumSort", v.albumSort.name)
            .putString("library.artistSort", v.artistSort.name)
            .apply()

    private val _shelfSeen = MutableStateFlow(prefs.getInt("library.shelfSeen", 0))

    /** The last shelf the listener has been to the library for. */
    val shelfSeen: StateFlow<Int> = _shelfSeen

    fun seeShelf(id: Int) {
        if (_shelfSeen.value == id) return
        prefs.edit().putInt("library.shelfSeen", id).apply()
        _shelfSeen.value = id
    }

    /** The last shelf that was looked through: it waits folded until the next one. */
    var shelfDone: Int
        get() = prefs.getInt("library.shelfDone", 0)
        set(v) = prefs.edit().putInt("library.shelfDone", v).apply()

    fun cacheBytes(): Long = listOf("media", "http", "image_cache").sumOf { d -> File(ctx.cacheDir, d).walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    /** The HTTP and image caches only: the media cache is Media3's SimpleCache and is cleared by the player. */
    fun clearCaches() { for (d in listOf("http", "image_cache")) File(ctx.cacheDir, d).deleteRecursively() }
}
