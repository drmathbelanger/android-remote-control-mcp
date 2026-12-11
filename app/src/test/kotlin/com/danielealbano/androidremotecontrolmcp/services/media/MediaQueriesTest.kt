package com.danielealbano.androidremotecontrolmcp.services.media

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Media queries")
class MediaQueriesTest {
    @Test
    fun `escapeLike escapes the wildcards and the escape character`() {
        assertEquals("50\\%\\_off\\\\x", escapeLike("50%_off\\x"))
        assertEquals("plain", escapeLike("plain"))
    }

    @Test
    fun `selection holds only the kinds when no filter is set`() {
        val selection = mediaSelection(MediaQuery(kinds = setOf(MediaKind.VIDEO, MediaKind.IMAGE)))

        assertEquals("media_type IN (?,?)", selection.sql)
        assertEquals(listOf("1", "3"), selection.args)
    }

    @Test
    fun `selection adds every filter with its argument in order`() {
        val query =
            MediaQuery(
                kinds = setOf(MediaKind.IMAGE),
                nameContains = "IMG_%",
                album = "Camera",
                takenAfterMs = 10L,
                takenBeforeMs = 20L,
                minSizeBytes = 100L,
                maxSizeBytes = 200L,
            )

        val selection = mediaSelection(query)

        assertEquals(
            "media_type IN (?) AND _display_name LIKE ? ESCAPE '\\' AND bucket_display_name = ? AND " +
                "datetaken >= ? AND datetaken <= ? AND _size >= ? AND _size <= ?",
            selection.sql,
        )
        assertEquals(listOf("1", "%IMG\\_\\%%", "Camera", "10", "20", "100", "200"), selection.args)
    }

    @Test
    fun `distance between two known points`() {
        val paris = MediaLocation(48.8566, 2.3522)
        val london = MediaLocation(51.5074, -0.1278)

        val meters = distanceMeters(paris, london)

        assertTrue(meters in 340_000.0..345_000.0, "was $meters")
        assertEquals(0.0, distanceMeters(paris, paris), 0.001)
    }

    @Test
    fun `a circle contains the points within its radius only`() {
        val circle = GeoCircle(45.4215, -75.6972, 1000.0)

        assertTrue(circle.contains(MediaLocation(45.4250, -75.6972)))
        assertFalse(circle.contains(MediaLocation(45.4400, -75.6972)))
    }

    @Test
    fun `parseIso6709 reads the point of video metadata`() {
        assertEquals(MediaLocation(37.4219, -122.084), parseIso6709("+37.4219-122.0840/"))
        assertEquals(MediaLocation(-33.8688, 151.2093), parseIso6709("-33.8688+151.2093+010.000/"))
        assertNull(parseIso6709("garbage"))
        assertNull(parseIso6709(null))
    }

    @Test
    fun `albums count items per kind and keep the newest date`() {
        val rows =
            sequenceOf(
                AlbumRow(1L, "Camera", "DCIM/Camera/", MediaKind.IMAGE, 100L),
                AlbumRow(2L, "betas", "Movies/", MediaKind.VIDEO, null),
                AlbumRow(1L, "Camera", "DCIM/Camera/", MediaKind.VIDEO, 300L),
                AlbumRow(1L, "Camera", "DCIM/Camera/", MediaKind.IMAGE, 200L),
            )

        val albums = aggregateAlbums(rows)

        assertEquals(listOf("betas", "Camera"), albums.map { it.name })
        val camera = albums[1]
        assertEquals(mapOf(MediaKind.IMAGE to 2, MediaKind.VIDEO to 1), camera.counts)
        assertEquals(300L, camera.latestTakenMs)
        assertNull(albums[0].latestTakenMs)
    }

    @Test
    fun `media kinds map to the MediaStore types`() {
        assertEquals(MediaKind.IMAGE, MediaKind.fromMediaStoreType(1))
        assertEquals(MediaKind.AUDIO, MediaKind.fromMediaStoreType(2))
        assertEquals(MediaKind.VIDEO, MediaKind.fromMediaStoreType(3))
        assertNull(MediaKind.fromMediaStoreType(0))
    }
}
