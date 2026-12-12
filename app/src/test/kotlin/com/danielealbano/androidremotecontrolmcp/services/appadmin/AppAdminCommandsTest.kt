package com.danielealbano.androidremotecontrolmcp.services.appadmin

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("App administration commands")
class AppAdminCommandsTest {
    @Test
    fun `install copies the APK to the shell folder, installs it and always deletes the copy`() {
        val command = AppAdminCommands.install("/storage/emulated/0/Android/data/x/cache/shell/arc-install-1.apk")

        assertEquals(
            "cp '/storage/emulated/0/Android/data/x/cache/shell/arc-install-1.apk' " +
                "'/data/local/tmp/arc-install-1.apk' && pm install -r '/data/local/tmp/arc-install-1.apk'; " +
                "status=\$?; rm -f '/data/local/tmp/arc-install-1.apk'; exit \$status",
            command,
        )
    }

    @Test
    fun `install quotes a path holding a quote`() {
        val command = AppAdminCommands.install("/scratch/it's.apk")

        assertEquals(
            "cp '/scratch/it'\\''s.apk' '/data/local/tmp/it'\\''s.apk' && " +
                "pm install -r '/data/local/tmp/it'\\''s.apk'; " +
                "status=\$?; rm -f '/data/local/tmp/it'\\''s.apk'; exit \$status",
            command,
        )
    }

    @Test
    fun `uninstall keeps data only when asked`() {
        assertEquals("pm uninstall 'com.example.app'", AppAdminCommands.uninstall("com.example.app", false))
        assertEquals("pm uninstall -k 'com.example.app'", AppAdminCommands.uninstall("com.example.app", true))
    }

    @Test
    fun `clear clears data, or only the cache under a timeout, for the user`() {
        assertEquals("pm clear --user 0 'com.example.app'", AppAdminCommands.clear("com.example.app", 0, false))
        assertEquals(
            "timeout 12 pm clear --user 10 --cache-only 'com.example.app'",
            AppAdminCommands.clear("com.example.app", 10, true),
        )
    }

    @Test
    fun `state commands name the user and the package`() {
        assertEquals("pm enable --user 0 'a.b'", AppAdminCommands.setEnabled("a.b", 0, true))
        assertEquals("pm disable-user --user 0 'a.b'", AppAdminCommands.setEnabled("a.b", 0, false))
        assertEquals("pm hide --user 0 'a.b'", AppAdminCommands.setHidden("a.b", 0, true))
        assertEquals("pm unhide --user 0 'a.b'", AppAdminCommands.setHidden("a.b", 0, false))
        assertEquals("pm suspend --user 0 'a.b'", AppAdminCommands.setSuspended("a.b", 0, true))
        assertEquals("pm unsuspend --user 0 'a.b'", AppAdminCommands.setSuspended("a.b", 0, false))
        assertEquals("am force-stop --user 0 'a.b'", AppAdminCommands.forceStop("a.b", 0))
    }

    @Test
    fun `access commands quote every value`() {
        val target = AppPermissionTarget("a.b", "android.permission.CAMERA")
        assertEquals(
            "pm grant --user 0 'a.b' 'android.permission.CAMERA'",
            AppAccessCommands.setPermission(target, 0, true),
        )
        assertEquals(
            "pm revoke --user 0 'a.b' 'android.permission.CAMERA'",
            AppAccessCommands.setPermission(target, 0, false),
        )
        assertEquals("appops get --user 0 'a.b'", AppAccessCommands.getAppOps("a.b", 0, null))
        assertEquals("appops get --user 0 'a.b' 'CAMERA'", AppAccessCommands.getAppOps("a.b", 0, "CAMERA"))
        assertEquals(
            "appops set --user 0 'a.b' 'RUN_IN_BACKGROUND' 'deny'",
            AppAccessCommands.setAppOp(AppOpChange("a.b", "RUN_IN_BACKGROUND", "deny"), 0),
        )
    }

    @Test
    fun `role and shortcut commands`() {
        assertEquals(
            "cmd role get-role-holders --user 0 'android.app.role.BROWSER'",
            AppAccessCommands.getRoleHolders("android.app.role.BROWSER", 0),
        )
        assertEquals(
            "cmd role add-role-holder --user 0 'android.app.role.BROWSER' 'a.b'",
            AppAccessCommands.addRoleHolder("android.app.role.BROWSER", "a.b", 0),
        )
        assertEquals(
            "cmd shortcut get-shortcuts --user 0 --flags 27 'a.b'",
            AppAccessCommands.getShortcuts("a.b", 0),
        )
    }
}
