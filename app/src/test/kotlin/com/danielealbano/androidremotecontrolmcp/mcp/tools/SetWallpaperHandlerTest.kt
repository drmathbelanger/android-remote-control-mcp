package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.WallpaperImage
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.WallpaperSetter
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.WallpaperTarget
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("set_wallpaper")
class SetWallpaperHandlerTest {
    private lateinit var setter: WallpaperSetter
    private val image = WallpaperImage(1080, 2400, 523_000)

    @BeforeEach
    fun setUp() {
        setter = mockk()
    }

    private suspend fun text(arguments: JsonObject): String =
        (SetWallpaperHandler(setter).execute(arguments).content[0] as TextContent).text

    @Test
    fun `sets both wallpapers from a URL by default`() =
        runTest {
            coEvery { setter.setFromUrl("https://example.com/a.jpg", WallpaperTarget.BOTH) } returns image

            val text = text(buildJsonObject { put("url", "https://example.com/a.jpg") })

            assertEquals("Wallpaper set on the home and lock screens from a 1080x2400 image (523000 bytes)", text)
        }

    @Test
    fun `sets the lock screen wallpaper from a file`() =
        runTest {
            coEvery { setter.setFromFile("loc", "pics/a.png", WallpaperTarget.LOCK) } returns image
            val arguments =
                buildJsonObject {
                    put("location_id", "loc")
                    put("path", "pics/a.png")
                    put("target", "lock")
                }

            val text = text(arguments)

            assertEquals("Wallpaper set on the lock screen from a 1080x2400 image (523000 bytes)", text)
        }

    @Test
    fun `rejects both sources, no source, half a file source and an unknown target`() =
        runTest {
            val handler = SetWallpaperHandler(setter)
            val both =
                buildJsonObject {
                    put("url", "https://example.com/a.jpg")
                    put("location_id", "loc")
                    put("path", "a.png")
                }
            assertThrows<McpToolException.InvalidParams> { handler.execute(both) }
            assertThrows<McpToolException.InvalidParams> { handler.execute(null) }
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(buildJsonObject { put("location_id", "loc") })
            }
            val badTarget =
                buildJsonObject {
                    put("url", "https://example.com/a.jpg")
                    put("target", "car")
                }
            assertThrows<McpToolException.InvalidParams> { handler.execute(badTarget) }
            coVerify(exactly = 0) { setter.setFromUrl(any(), any()) }
            coVerify(exactly = 0) { setter.setFromFile(any(), any(), any()) }
        }

    @Test
    fun `passes download and permission failures through`() =
        runTest {
            coEvery { setter.setFromUrl(any(), any()) } throws McpToolException.ActionFailed("Download failed")
            coEvery { setter.setFromFile(any(), any(), any()) } throws McpToolException.PermissionDenied("policy")
            val handler = SetWallpaperHandler(setter)

            assertThrows<McpToolException.ActionFailed> {
                handler.execute(buildJsonObject { put("url", "https://example.com/a.jpg") })
            }
            assertThrows<McpToolException.PermissionDenied> {
                handler.execute(
                    buildJsonObject {
                        put("location_id", "loc")
                        put("path", "a.png")
                    },
                )
            }
        }
}
