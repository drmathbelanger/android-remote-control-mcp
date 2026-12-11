package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.media.MediaAlbum
import com.danielealbano.androidremotecontrolmcp.services.media.MediaDeleteOutcome
import com.danielealbano.androidremotecontrolmcp.services.media.MediaDetails
import com.danielealbano.androidremotecontrolmcp.services.media.MediaItem
import com.danielealbano.androidremotecontrolmcp.services.media.MediaKind
import com.danielealbano.androidremotecontrolmcp.services.media.MediaLibrary
import com.danielealbano.androidremotecontrolmcp.services.media.MediaLocationStatus
import com.danielealbano.androidremotecontrolmcp.services.media.MediaQuery
import com.danielealbano.androidremotecontrolmcp.services.media.MediaSearchResult
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedStorageAccess
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private const val PACKAGE = "com.example.app"
private const val AUDIO = "audio"
private const val LAT = "near_latitude"
private const val LON = "near_longitude"

private fun item(
    id: Long,
    kind: MediaKind = MediaKind.IMAGE,
): MediaItem =
    MediaItem(
        id = id,
        kind = kind,
        uri = "content://media/external_primary/images/media/$id",
        displayName = "IMG_$id.jpg",
        mimeType = "image/jpeg",
        sizeBytes = 1000L,
        dateTakenMs = 1_700_000_000_000L,
        dateModifiedMs = null,
        width = 4000,
        height = 3000,
        durationMs = null,
        album = "Camera",
        relativePath = "DCIM/Camera/",
        volume = "external_primary",
    )

@DisplayName("Gallery tools")
class FilesMediaGalleryToolsTest {
    private val library = mockk<MediaLibrary>()

    @BeforeEach
    fun setUp() {
        every { library.readableKinds() } returns MediaKind.entries.toSet()
        every { library.canReadLocation() } returns true
    }

    @Nested
    @DisplayName("search_media")
    inner class SearchTests {
        private val query = slot<MediaQuery>()
        private val handler = SearchMediaHandler(library, PACKAGE)

        @BeforeEach
        fun setUp() {
            coEvery { library.search(capture(query)) } returns MediaSearchResult(listOf(item(7)), true, false)
        }

        @Test
        fun `passes every filter and returns the items`() =
            runTest {
                val arguments =
                    toolArgs(
                        "media_type" to "image",
                        "name" to "IMG",
                        "album" to "Camera",
                        "taken_after" to "2026-07-01T00:00:00Z",
                        "taken_before" to "2026-07-02T00:00:00+02:00",
                        "min_size" to 10,
                        "limit" to 5,
                    )

                val json = handler.execute(arguments).untrustedJson()

                assertEquals(setOf(MediaKind.IMAGE), query.captured.kinds)
                assertEquals("IMG", query.captured.nameContains)
                assertEquals(1_782_864_000_000L, query.captured.takenAfterMs)
                assertEquals(1_782_943_200_000L, query.captured.takenBeforeMs)
                assertEquals(10L, query.captured.minSizeBytes)
                assertEquals(5, query.captured.limit)
                assertNull(query.captured.near)
                assertEquals(7, json.getValue("items").jsonArray[0].jsonObject["id"]?.jsonPrimitive?.int)
            }

        @Test
        fun `passes the circle of a search near a point`() =
            runTest {
                handler.execute(toolArgs("near_latitude" to 45.42, "near_longitude" to -75.69, "radius_meters" to 500))

                assertEquals(500.0, query.captured.near?.radiusMeters)
                assertEquals(MediaKind.entries.toSet(), query.captured.kinds)
            }

        @Test
        fun `refuses invalid arguments`() =
            runTest {
                listOf(
                    toolArgs("media_type" to "document"),
                    toolArgs("taken_after" to "yesterday"),
                    toolArgs("near_latitude" to 45.0, "near_longitude" to 10.0),
                    toolArgs("near_latitude" to 91.0, "near_longitude" to 10.0, "radius_meters" to 5),
                    toolArgs("near_latitude" to 1.0, "near_longitude" to 1.0, "radius_meters" to 0),
                    toolArgs(LAT to 1.0, LON to 1.0, "radius_meters" to 5, "media_type" to AUDIO),
                    toolArgs("limit" to 201),
                ).forEach { arguments ->
                    assertThrows<McpToolException.InvalidParams>("$arguments") { handler.execute(arguments) }
                }
                coVerify(exactly = 0) { library.search(any()) }
            }

        @Test
        fun `a search near a point needs ACCESS_MEDIA_LOCATION`() =
            runTest {
                every { library.canReadLocation() } returns false

                val error =
                    assertThrows<McpToolException.PermissionDenied> {
                        handler.execute(toolArgs("near_latitude" to 1.0, "near_longitude" to 1.0, "radius_meters" to 5))
                    }

                val grant = "pm grant $PACKAGE android.permission.ACCESS_MEDIA_LOCATION"
                assertTrue(error.message.orEmpty().contains(grant))
            }

        @Test
        fun `a kind the app may not read is refused with the grant command`() =
            runTest {
                every { library.readableKinds() } returns setOf(MediaKind.IMAGE)

                val error =
                    assertThrows<McpToolException.PermissionDenied> {
                        handler.execute(toolArgs("media_type" to "video"))
                    }

                assertTrue(error.message.orEmpty().contains("android.permission.READ_MEDIA_VIDEO"))
            }

        @Test
        fun `a search of any kind skips the unreadable kinds and says so`() =
            runTest {
                every { library.readableKinds() } returns setOf(MediaKind.IMAGE, MediaKind.VIDEO)

                val json = handler.execute(null).untrustedJson()

                assertEquals(setOf(MediaKind.IMAGE, MediaKind.VIDEO), query.captured.kinds)
                assertEquals(JsonArray(listOf(JsonPrimitive("audio"))), json["skipped_types"])
            }
    }

    @Nested
    @DisplayName("get_media_details")
    inner class DetailsTests {
        private val handler = GetMediaDetailsHandler(library, PACKAGE)

        @Test
        fun `returns the item, its metadata and the hidden location hint`() =
            runTest {
                coEvery { library.details(7) } returns
                    MediaDetails(item(7), null, MediaLocationStatus.HIDDEN, mapOf("model" to "Pixel 10"))

                val json = handler.execute(toolArgs("id" to 7)).untrustedJson()

                assertEquals("hidden", json["location_status"]?.jsonPrimitive?.content)
                val hint = json["location_hint"]?.jsonPrimitive?.content.orEmpty()
                assertTrue(hint.contains("ACCESS_MEDIA_LOCATION"))
                assertEquals("Pixel 10", json.getValue("metadata").jsonObject["model"]?.jsonPrimitive?.content)
            }

        @Test
        fun `an unknown id fails and a non positive id is refused`() =
            runTest {
                coEvery { library.details(8) } returns null

                assertThrows<McpToolException.ActionFailed> { handler.execute(toolArgs("id" to 8)) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(toolArgs("id" to 0)) }
            }
    }

    @Nested
    @DisplayName("list_media_albums")
    inner class AlbumTests {
        @Test
        fun `lists the albums with their counts`() =
            runTest {
                val counts = mapOf(MediaKind.IMAGE to 3, MediaKind.VIDEO to 1)
                val album = MediaAlbum(5L, "Camera", "DCIM/Camera/", counts, 9L)
                coEvery { library.albums(MediaKind.entries.toSet()) } returns listOf(album)

                val json = ListMediaAlbumsHandler(library, PACKAGE).execute(null).untrustedJson()
                val first = json.getValue("albums").jsonArray[0].jsonObject

                assertEquals("Camera", first["name"]?.jsonPrimitive?.content)
                assertEquals(4, first["count"]?.jsonPrimitive?.int)
                assertEquals(3, first["image_count"]?.jsonPrimitive?.int)
                assertEquals(0, first["audio_count"]?.jsonPrimitive?.int)
            }
    }

    @Nested
    @DisplayName("delete_media")
    inner class DeleteTests {
        private val access = mockk<SharedStorageAccess>()
        private val handler = DeleteMediaHandler(library, access)

        @BeforeEach
        fun setUp() {
            every { access.isAllFilesAccessGranted() } returns true
            every { access.packageName } returns PACKAGE
        }

        @Test
        fun `deletes the given ids once each, and nothing else`() =
            runTest {
                coEvery { library.delete(3) } returns MediaDeleteOutcome.DELETED
                coEvery { library.delete(4) } returns MediaDeleteOutcome.NOT_FOUND
                val ids = buildJsonObject { put("ids", JsonArray(listOf(3, 4, 3).map { JsonPrimitive(it) })) }

                val result = handler.execute(ids)

                coVerify(exactly = 1) { library.delete(3) }
                coVerify(exactly = 1) { library.delete(4) }
                coVerify(exactly = 2) { library.delete(any()) }
                assertTrue(result.firstText().contains("\"deleted\":1"))
                assertTrue(result.firstText().contains("not_found"))
            }

        @Test
        fun `without All files access it refuses and deletes nothing`() =
            runTest {
                every { access.isAllFilesAccessGranted() } returns false
                val ids = buildJsonObject { put("ids", JsonArray(listOf(JsonPrimitive(3)))) }

                val error = assertThrows<McpToolException.PermissionDenied> { handler.execute(ids) }

                assertTrue(error.message.orEmpty().contains("MANAGE_EXTERNAL_STORAGE"))
                coVerify(exactly = 0) { library.delete(any()) }
            }

        @Test
        fun `refuses ids that are missing, empty, too many or not positive integers`() =
            runTest {
                listOf(
                    buildJsonObject {},
                    buildJsonObject { put("ids", JsonArray(emptyList())) },
                    buildJsonObject { put("ids", JsonArray((1..101).map { JsonPrimitive(it) })) },
                    buildJsonObject { put("ids", JsonArray(listOf(JsonPrimitive(-1)))) },
                    buildJsonObject { put("ids", JsonArray(listOf(JsonPrimitive("3")))) },
                    buildJsonObject { put("ids", JsonArray(listOf(JsonPrimitive(1.5)))) },
                ).forEach { arguments ->
                    assertThrows<McpToolException.InvalidParams>("$arguments") { handler.execute(arguments) }
                }
                coVerify(exactly = 0) { library.delete(any()) }
            }
    }
}
