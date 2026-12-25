package com.castlite.phone.media

import com.castlite.phone.data.Playlists
import com.castlite.phone.data.WatchHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LibraryAndShelfTest {
    @get:Rule val folder = TemporaryFolder()

    private fun item(id: Long, name: String, dir: String) = LibraryItem(id, "content://v/$id", name, dir, MediaKind.VIDEO, "video/mp4", 1, 0, 0)
    private fun media(n: Int) = CastMedia("id$n", "content://v/$n", "Film $n.mp4", "film$n.mp4", "video/mp4", 100, 600_000)

    @Test fun foldersAndSearch() {
        val all = listOf(item(1, "Beach.mp4", "Camera"), item(2, "Party 2024.mp4", "Camera"), item(3, "Party.mkv", "Download"))
        assertEquals(listOf(LibraryFilter.Folder("Camera", 2), LibraryFilter.Folder("Download", 1)), LibraryFilter.folders(all))
        assertEquals(listOf(3L), LibraryFilter.apply(all, "Download", "").map { it.id })
        assertEquals(listOf(2L, 3L), LibraryFilter.apply(all, null, " PARTY ").map { it.id })
        assertEquals("every word counts, in any order", listOf(2L), LibraryFilter.apply(all, null, "2024 camera").map { it.id })
    }

    @Test fun playlistsSurviveARestart() {
        val file = File(folder.root, "playlists.json")
        Playlists.init(file)
        Playlists.save("Movie night", listOf(media(1), media(2)))
        Playlists.save("  ", listOf(media(3)))
        Playlists.save("movie NIGHT", listOf(media(4))) // same name: replaced, not doubled
        Playlists.init(file)
        assertEquals(listOf("Movie night" to 1, "Playlist 2" to 1), Playlists.items.value.map { it.name to it.items.size })
        Playlists.delete(Playlists.items.value.first().id)
        assertEquals(listOf("Playlist 2"), Playlists.items.value.map { it.name })
        file.writeText("{broken")
        Playlists.init(file)
        assertTrue(Playlists.items.value.isEmpty())
    }

    @Test fun continueWatchingKeepsTheLatestTwelve() {
        WatchHistory.init(File(folder.root, "watching.json"))
        for (n in 1..15) WatchHistory.update(media(n), 60_000, 600_000, n * 1_000L)
        WatchHistory.update(media(10), 300_000, 600_000, 99_000)
        val list = WatchHistory.items.value
        assertEquals(12, list.size)
        assertEquals("Film 10.mp4", list.first().media.displayName)
        assertEquals(0.5f, list.first().progress)
        WatchHistory.remove("content://v/10")
        assertEquals("Film 15.mp4", WatchHistory.items.value.first().media.displayName)
    }
}
