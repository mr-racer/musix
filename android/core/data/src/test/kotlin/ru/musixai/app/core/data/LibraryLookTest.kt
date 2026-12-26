package ru.musixai.app.core.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LibraryLookTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test fun theLibraryOpensAsItWasLeft() {
        assertEquals(LibraryLook(), DevicePrefs(ctx).libraryLook)
        val left = LibraryLook(albumCols = 4, artistCols = 3, artistRows = true, albumSort = AlbumSort.Year, artistSort = ArtistSort.Country)
        DevicePrefs(ctx).libraryLook = left
        assertEquals(left, DevicePrefs(ctx).libraryLook)
    }

    @Test fun anUnknownSortOrDensityFallsBack() {
        ctx.getSharedPreferences("musix_device", Context.MODE_PRIVATE).edit()
            .putInt("library.albumCols", 9).putString("library.albumSort", "Mood").commit()
        assertEquals(LibraryLook(albumCols = 4), DevicePrefs(ctx).libraryLook)
    }
}
