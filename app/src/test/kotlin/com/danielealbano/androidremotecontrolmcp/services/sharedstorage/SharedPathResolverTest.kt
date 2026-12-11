package com.danielealbano.androidremotecontrolmcp.services.sharedstorage

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files

@DisplayName("SharedPathResolver")
class SharedPathResolverTest {
    @TempDir
    lateinit var tempDir: File

    private lateinit var volume: File
    private lateinit var privateData: File
    private val resolver = SharedPathResolver()

    @BeforeEach
    fun setUp() {
        volume = File(tempDir, "storage/emulated/0").apply { mkdirs() }
        privateData = File(tempDir, "data/data/app").apply { mkdirs() }
        File(privateData, "secret.txt").writeText("secret")
        File(volume, "Download").mkdirs()
        File(volume, "Download/a.txt").writeText("a")
    }

    private val volumeReal: File
        get() = volume.toPath().toRealPath().toFile()

    private fun resolve(path: String): ResolvedSharedPath = resolver.resolve(path, listOf(volume))

    @Test
    fun `resolves an existing file inside the volume`() {
        val resolved = resolve("${volume.path}/Download/a.txt")

        assertEquals(File(volumeReal, "Download/a.txt"), resolved.file)
        assertEquals(volumeReal, resolved.root)
        assertFalse(resolved.isVolumeRoot)
    }

    @Test
    fun `resolves a path that does not exist yet below an existing folder`() {
        val resolved = resolve("${volume.path}/Download/new/b.txt")

        assertEquals(File(volumeReal, "Download/new/b.txt"), resolved.file)
    }

    @Test
    fun `collapses dot segments and repeated slashes`() {
        val resolved = resolve("${volume.path}/./Download//a.txt")

        assertEquals(File(volumeReal, "Download/a.txt"), resolved.file)
    }

    @Test
    fun `the volume root resolves as the volume root`() {
        assertTrue(resolve(volume.path).isVolumeRoot)
    }

    @Test
    fun `refuses a relative path`() {
        assertThrows<McpToolException.InvalidParams> { resolve("Download/a.txt") }
    }

    @Test
    fun `refuses an empty path`() {
        assertThrows<McpToolException.InvalidParams> { resolve("") }
    }

    @Test
    fun `refuses a parent segment even when it would stay inside the volume`() {
        val error =
            assertThrows<McpToolException.InvalidParams> {
                resolve("${volume.path}/Download/../Download/a.txt")
            }

        assertTrue(error.message.orEmpty().contains(".."))
    }

    @Test
    fun `refuses a parent segment leading to the private data`() {
        assertThrows<McpToolException.InvalidParams> { resolve("${volume.path}/../../../data/data/app/secret.txt") }
    }

    @Test
    fun `refuses a NUL character`() {
        assertThrows<McpToolException.InvalidParams> { resolve("${volume.path}/a\u0000.txt") }
    }

    @Test
    fun `refuses a path longer than the limit`() {
        assertThrows<McpToolException.InvalidParams> { resolve("${volume.path}/${"x".repeat(5000)}") }
    }

    @Test
    fun `refuses an absolute path outside every volume`() {
        assertThrows<McpToolException.PermissionDenied> { resolve("${privateData.path}/secret.txt") }
    }

    @Test
    fun `refuses a symbolic link to a private file`() {
        Files.createSymbolicLink(File(volume, "link.txt").toPath(), File(privateData, "secret.txt").toPath())

        assertThrows<McpToolException.PermissionDenied> { resolve("${volume.path}/link.txt") }
    }

    @Test
    fun `refuses a path through a symbolic link to a private folder`() {
        Files.createSymbolicLink(File(volume, "escape").toPath(), privateData.toPath())

        assertThrows<McpToolException.PermissionDenied> { resolve("${volume.path}/escape/secret.txt") }
        assertThrows<McpToolException.PermissionDenied> { resolve("${volume.path}/escape/new.txt") }
    }

    @Test
    fun `follows a symbolic link that stays inside the volume`() {
        Files.createSymbolicLink(File(volume, "shortcut").toPath(), File(volume, "Download").toPath())

        val resolved = resolve("${volume.path}/shortcut/a.txt")

        assertEquals(File(volumeReal, "Download/a.txt"), resolved.file)
    }

    @Test
    fun `refuses a broken symbolic link`() {
        Files.createSymbolicLink(File(volume, "broken").toPath(), File(tempDir, "missing/target").toPath())

        assertThrows<McpToolException.PermissionDenied> { resolve("${volume.path}/broken") }
    }

    @Test
    fun `refuses the private folders of apps in any case`() {
        File(volume, "Android/data/com.example").mkdirs()

        assertThrows<McpToolException.PermissionDenied> { resolve("${volume.path}/Android/data/com.example") }
        assertThrows<McpToolException.PermissionDenied> { resolve("${volume.path}/android/OBB/x") }
        assertThrows<McpToolException.PermissionDenied> { resolve("${volume.path}/ANDROID/Data") }
    }

    @Test
    fun `allows the shared media folder of apps`() {
        val resolved = resolve("${volume.path}/Android/media/com.example/a.jpg")

        assertEquals(File(volumeReal, "Android/media/com.example/a.jpg"), resolved.file)
    }

    @Test
    fun `refuses a sibling folder whose name only starts like the volume`() {
        val sibling = File(tempDir, "storage/emulated/0x").apply { mkdirs() }

        assertThrows<McpToolException.PermissionDenied> { resolve("${sibling.path}/a.txt") }
    }

    @Test
    fun `refuses everything when no volume is mounted`() {
        assertThrows<McpToolException.PermissionDenied> {
            resolver.resolve("${volume.path}/Download/a.txt", emptyList())
        }
    }
}
