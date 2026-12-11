package com.danielealbano.androidremotecontrolmcp.services.tasker

import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("TaskerClientImpl")
class TaskerClientImplTest {
    private val packageManager = mockk<PackageManager>()
    private val resolver = mockk<ContentResolver>()
    private val context = mockk<Context>()
    private val client = TaskerClientImpl(context)

    @BeforeEach
    fun setUp() {
        mockkStatic(Uri::class, PackageManager.PackageInfoFlags::class)
        every { Uri.parse(any()) } returns mockk()
        every { PackageManager.PackageInfoFlags.of(any()) } returns mockk()
        every { context.packageManager } returns packageManager
        every { context.contentResolver } returns resolver
        every { context.packageName } returns "com.example.app"
        installed(MARKET, DIRECT)
        every { context.checkSelfPermission(TaskerClientImpl.PERMISSION_RUN_TASKS) } returns
            PackageManager.PERMISSION_GRANTED
        preferences(enabled = "true", externalAccess = "true")
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class, PackageManager.PackageInfoFlags::class)
    }

    private fun installed(vararg packages: String) {
        every { packageManager.getPackageInfo(any<String>(), any<PackageManager.PackageInfoFlags>()) } answers {
            if (firstArg<String>() in packages) PackageInfo() else throw PackageManager.NameNotFoundException()
        }
    }

    private fun preferences(
        enabled: String,
        externalAccess: String,
    ) {
        listOf("enabled" to enabled, "ext_access" to externalAccess).forEach { (column, value) ->
            val cursor = mockk<Cursor>(relaxUnitFun = true)
            every { cursor.moveToFirst() } returns true
            every { cursor.getString(0) } returns value
            every {
                resolver.query(any(), match<Array<String>> { it.toList() == listOf(column) }, any(), any(), any())
            } returns cursor
        }
    }

    @Test
    @DisplayName("is ready, on the Play Store package when both are installed")
    fun readyOnMarketPackage() {
        assertEquals(TaskerStatus(TaskerState.READY, MARKET), client.status())
        assertEquals("com.example.app", client.appPackageName)
    }

    @Test
    @DisplayName("finds the direct-purchase package alone")
    fun directPackage() {
        installed(DIRECT)

        assertEquals(TaskerStatus(TaskerState.READY, DIRECT), client.status())
    }

    @Test
    @DisplayName("says Tasker is not installed")
    fun notInstalled() {
        installed()

        assertEquals(TaskerStatus(TaskerState.NOT_INSTALLED, null), client.status())
    }

    @Test
    @DisplayName("says the permission is missing before reading Tasker's preferences")
    fun permissionMissing() {
        every { context.checkSelfPermission(TaskerClientImpl.PERMISSION_RUN_TASKS) } returns
            PackageManager.PERMISSION_DENIED

        assertEquals(TaskerStatus(TaskerState.PERMISSION_MISSING, MARKET), client.status())
    }

    @Test
    @DisplayName("says Tasker is off, then that external access is off")
    fun disabledThenExternalAccessOff() {
        preferences(enabled = "false", externalAccess = "true")
        assertEquals(TaskerState.DISABLED, client.status().state)

        preferences(enabled = "true", externalAccess = "false")
        assertEquals(TaskerState.EXTERNAL_ACCESS_OFF, client.status().state)
    }

    @Test
    @DisplayName("reads a preference Tasker does not answer as off")
    fun unansweredPreferenceIsOff() {
        every { resolver.query(any(), any(), any(), any(), any()) } returns null

        assertEquals(TaskerState.DISABLED, client.status().state)
    }

    @Test
    @DisplayName("lists the tasks with their projects")
    fun listsTasks() {
        val cursor = mockk<Cursor>(relaxUnitFun = true)
        every { cursor.getColumnIndex("name") } returns 0
        every { cursor.getColumnIndex("project_name") } returns 1
        every { cursor.moveToNext() } returnsMany listOf(true, true, true, false)
        every { cursor.getString(0) } returnsMany listOf("Lights", null, "Loose")
        every { cursor.getString(1) } returnsMany listOf("Home", null)
        every { resolver.query(any(), null, any(), any(), any()) } returns cursor

        assertEquals(listOf(TaskerTask("Lights", "Home"), TaskerTask("Loose", null)), client.listTasks())
    }

    @Test
    @DisplayName("gives no list when Tasker's provider gives no answer or fails")
    fun noList() {
        every { resolver.query(any(), null, any(), any(), any()) } returns null
        assertNull(client.listTasks())

        every { resolver.query(any(), null, any(), any(), any()) } throws SecurityException("no")
        assertNull(client.listTasks())
    }

    private companion object {
        const val MARKET = "net.dinglisch.android.taskerm"
        const val DIRECT = "net.dinglisch.android.tasker"
    }
}
