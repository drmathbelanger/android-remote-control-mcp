package com.danielealbano.androidremotecontrolmcp.integration

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ALL_TOOL_CATEGORIES
import com.danielealbano.androidremotecontrolmcp.services.accounts.DeviceAccountsReader
import com.danielealbano.androidremotecontrolmcp.services.appadmin.ApkStager
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppPackageInfo
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppShortcuts
import com.danielealbano.androidremotecontrolmcp.services.appadmin.PackageDialogs
import com.danielealbano.androidremotecontrolmcp.services.calls.CallPartyResolver
import com.danielealbano.androidremotecontrolmcp.services.health.HealthConnectGateway
import com.danielealbano.androidremotecontrolmcp.services.mcp.AccountsHealthToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.AppAdminToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.AudioToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.ConnectivityToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.DeviceFamilyToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.DeviceSettingsToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.DeviceStatusToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.DisplayCaptureDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.DisplayLockDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.DisplayToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.FilesMediaToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.KeysAutomationToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.RemindersToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.ScheduledActionToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.SmsToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.TelephonyToolDeps
import com.danielealbano.androidremotecontrolmcp.services.reminders.AgentNotificationPoster
import com.danielealbano.androidremotecontrolmcp.services.reminders.ClockApp
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderClock
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderManager
import com.danielealbano.androidremotecontrolmcp.services.reminders.RemindersRearmer
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionManager
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledToolDirectory
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsMessaging
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsRepository
import com.danielealbano.androidremotecontrolmcp.services.telephony.BlockedNumberStore
import com.danielealbano.androidremotecontrolmcp.services.telephony.CallCompanion
import com.danielealbano.androidremotecontrolmcp.services.telephony.CallLogWriter
import com.danielealbano.androidremotecontrolmcp.services.telephony.InCallAudioPlatform
import com.danielealbano.androidremotecontrolmcp.services.telephony.UssdSender
import com.danielealbano.androidremotecontrolmcp.services.telephony.VoicemailStore
import io.mockk.every
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.client.Client
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

/**
 * The mocked services of the device tool families, for the integration wiring ([deviceFamilyToolDeps]) and the
 * family integration tests, which stub what their call needs.
 */
class DeviceFamilyMocks {
    /** The elevated shell every family that runs elevated commands shares, as in production. */
    val elevated: ElevatedCommandRunner = mockk()

    val display =
        DisplayToolDeps(
            mockk(relaxed = true),
            mockk(relaxed = true),
            elevated,
            DisplayLockDeps(
                mockk(relaxed = true),
                mockk(relaxed = true),
                mockk(relaxed = true),
                mockk(relaxed = true),
            ),
            DisplayCaptureDeps(
                mockk(relaxed = true),
                mockk(relaxed = true),
                mockk(relaxed = true),
                mockk(relaxed = true),
            ),
        )

    val keysAutomation =
        KeysAutomationToolDeps(
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            elevated,
        )

    val deviceSettings =
        DeviceSettingsToolDeps(
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
        )

    val filesMedia =
        FilesMediaToolDeps(
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
        )

    val deviceStatus =
        DeviceStatusToolDeps(
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            elevated,
            mockk(relaxed = true),
        )

    val connectivity =
        ConnectivityToolDeps(
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            elevated,
            mockk(relaxed = true),
        )

    val audio = AudioToolDeps(mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true))

    val accountsReader: DeviceAccountsReader = mockk(relaxed = true)
    val healthConnect: HealthConnectGateway = mockk(relaxed = true)

    val callLogWriter: CallLogWriter = mockk(relaxed = true)
    val ussdSender: UssdSender = mockk(relaxed = true)
    val inCallAudio: InCallAudioPlatform = mockk(relaxed = true)
    val callCompanion: CallCompanion = mockk(relaxed = true)
    val blockedNumbers: BlockedNumberStore = mockk(relaxed = true)
    val voicemails: VoicemailStore = mockk(relaxed = true)

    val smsRepository: SmsRepository = mockk(relaxed = true)
    val smsMessaging: SmsMessaging = mockk(relaxed = true)
    val apkStager: ApkStager = mockk(relaxUnitFun = true)
    val packageDialogs: PackageDialogs = mockk(relaxed = true)
    val appPackageInfo: AppPackageInfo =
        mockk(relaxed = true) {
            every { ownPackageName } returns OWN_PACKAGE
            every { userId } returns 0
        }
    val appShortcuts: AppShortcuts = mockk(relaxed = true)
    val notificationPoster: AgentNotificationPoster = mockk(relaxed = true)
    val reminderManager: ReminderManager = mockk(relaxed = true)
    val clockApp: ClockApp = mockk(relaxed = true)
    val reminderClock: ReminderClock = ReminderClock { NOW_MS }
    val scheduledActions: ScheduledActionManager = mockk(relaxed = true)
    val scheduledToolDirectory: ScheduledToolDirectory = mockk(relaxed = true)
    val remindersRearmer: RemindersRearmer = mockk(relaxed = true)

    companion object {
        /** The package name the app administration tools see as this app's own. */
        const val OWN_PACKAGE = "com.danielealbano.androidremotecontrolmcp"

        /** The wall clock the reminders and scheduling tools see, in epoch milliseconds. */
        const val NOW_MS = 1_765_000_000_000L
    }
}

/** The device tool families' dependencies over [deps]: its [MockDependencies.families] and the shared wiring. */
fun deviceFamilyToolDeps(deps: MockDependencies): DeviceFamilyToolDeps {
    val f = deps.families
    return DeviceFamilyToolDeps(
        display = f.display,
        keysAutomation = f.keysAutomation,
        deviceSettings = f.deviceSettings,
        appAdmin =
            AppAdminToolDeps(
                f.elevated,
                f.apkStager,
                f.packageDialogs,
                f.appPackageInfo,
                f.appShortcuts,
                deps.privacyToolGate,
            ),
        sms =
            SmsToolDeps(
                f.smsRepository,
                f.smsMessaging,
                deps.idempotencyStore,
                deps.privacyModeManager,
                CallPartyResolver(deps.contactsManager, deps.privacyModeManager, deps.privacyToolGate),
                deps.fileOperationProvider,
            ),
        filesMedia = f.filesMedia,
        reminders =
            RemindersToolDeps(
                f.notificationPoster,
                f.reminderManager,
                f.clockApp,
                deps.placeholderSubstitutor,
                f.reminderClock,
                ScheduledActionToolDeps(f.scheduledActions, f.scheduledToolDirectory, f.remindersRearmer),
            ),
        deviceStatus = f.deviceStatus,
        telephony =
            TelephonyToolDeps(
                McpIntegrationTestHelper.callsToolDeps(deps),
                f.callLogWriter,
                f.ussdSender,
                f.inCallAudio,
                f.callCompanion,
                f.blockedNumbers,
                f.voicemails,
            ),
        connectivity = f.connectivity,
        accountsHealth =
            AccountsHealthToolDeps(f.accountsReader, f.healthConnect, f.elevated, deps.privacyModeManager),
        audio = f.audio,
    )
}

/** The tool names (without prefix) of the Settings, MCP Tools category headed by [header]. */
fun categoryToolNames(header: Int): List<String> {
    val category = ALL_TOOL_CATEGORIES.single { it.header == header }
    return category.tools.map { it.toolName }
}

/** The tools of the device tool families, without prefix: every tool after the 93 core tools. */
val DEVICE_FAMILY_TOOL_NAMES: Set<String> =
    setOf(
        // Display & power
        "wake_screen",
        "sleep_screen",
        "get_screen_power_state",
        "lock_screen",
        "dismiss_keyguard",
        "unlock_with_pin",
        "get_display_settings",
        "set_screen_timeout",
        "set_auto_rotate",
        "set_rotation",
        "set_brightness",
        "set_dark_mode",
        "set_keep_screen_on",
        "save_screenshot",
        "start_screen_recording",
        "stop_screen_recording",
        "get_screen_recording_state",
        // Keys & input methods
        "press_key_code",
        "list_key_codes",
        "list_input_methods",
        "set_input_method",
        "set_input_method_enabled",
        "show_input_method_picker",
        // Automation
        "run_tasker_task",
        "list_tasker_tasks",
        "start_voice_assistant",
        // Device settings
        "get_setting",
        "list_settings",
        "put_setting",
        "delete_setting",
        "set_flashlight",
        "get_flashlight_state",
        "set_wallpaper",
        "list_ringtones",
        "get_default_ringtone",
        "set_default_ringtone",
        // App administration
        "install_app",
        "uninstall_app",
        "get_app_details",
        "clear_app_data",
        "clear_app_cache",
        "set_app_enabled",
        "set_app_hidden",
        "set_app_suspended",
        "force_stop_app",
        "grant_app_permission",
        "revoke_app_permission",
        "get_app_ops",
        "set_app_op",
        "get_app_usage_stats",
        "get_default_apps",
        "set_default_app",
        "list_app_shortcuts",
        "launch_app_shortcut",
        // SMS & MMS
        "list_sms_threads",
        "search_sms",
        "get_sms",
        "send_sms",
        "wait_for_sms",
        "search_mms",
        "get_mms",
        "send_mms",
        "mark_sms_read",
        "delete_sms",
        "delete_mms",
        "get_sms_app_status",
        // Storage & media
        "get_all_files_access_status",
        "list_path",
        "stat_path",
        "read_path",
        "write_path",
        "append_path",
        "copy_path",
        "move_path",
        "delete_path",
        "make_directory",
        "search_paths",
        "search_media",
        "get_media_details",
        "list_media_albums",
        "delete_media",
        "print_file",
        "list_media_routes",
        "select_media_route",
        "open_cast_settings",
        // Reminders & scheduling
        "post_notification",
        "cancel_posted_notification",
        "list_posted_notifications",
        "create_reminder",
        "list_reminders",
        "cancel_reminder",
        "set_alarm",
        "set_timer",
        "show_alarms",
        "dismiss_alarm",
        "snooze_alarm",
        "get_next_alarm",
        "schedule_action",
        "list_scheduled_actions",
        "cancel_scheduled_action",
        "get_scheduled_action_result",
        // Device status & diagnostics
        "get_device_info",
        "get_battery_status",
        "get_storage_status",
        "get_memory_status",
        "get_thermal_status",
        "list_sensors",
        "read_sensor",
        "get_step_count",
        "reboot_device",
        "shutdown_device",
        "read_logcat",
        "dumpsys",
        "list_dumpsys_services",
        // Calls (advanced)
        "add_call_log_entry",
        "delete_call_log_entries",
        "send_ussd",
        "get_call_audio_state",
        "set_call_speakerphone",
        "set_call_muted",
        "send_dtmf",
        "list_blocked_numbers",
        "block_number",
        "unblock_number",
        "list_voicemails",
        "get_voicemail",
        "delete_voicemail",
        "get_voicemail_number",
        // Connectivity
        "get_network_state",
        "test_network_speed",
        "set_wifi_enabled",
        "scan_wifi_networks",
        "list_saved_wifi_networks",
        "connect_wifi",
        "disconnect_wifi",
        "forget_wifi_network",
        "set_bluetooth_enabled",
        "list_bluetooth_devices",
        "connect_bluetooth_device",
        "disconnect_bluetooth_device",
        "set_mobile_data_enabled",
        "set_airplane_mode",
        "set_hotspot_enabled",
        "set_nfc_enabled",
        "set_location_enabled",
        // Accounts & health
        "list_accounts",
        "get_health_connect_status",
        "list_health_record_types",
        "read_health_records",
        "aggregate_health_data",
        "open_health_permissions",
        // Audio & media
        "get_audio_state",
        "set_volume",
        "adjust_volume",
        "set_ringer_mode",
        "get_do_not_disturb",
        "set_do_not_disturb",
        "list_media_sessions",
        "media_control",
        "play_audio",
        "stop_audio",
        "get_audio_playback_state",
        "speak_text",
        "stop_speaking",
        "list_tts_voices",
        "start_audio_recording",
        "stop_audio_recording",
        "get_audio_recording_state",
        "vibrate",
        "cancel_vibration",
    )

/** The checks every device family integration test makes on its Settings, MCP Tools categories. */
object DeviceFamilyAssertions {
    /** Every tool of the categories headed by [headers] is listed, with the default prefix. */
    suspend fun assertCategoriesListed(
        client: Client,
        vararg headers: Int,
    ) {
        val tools = client.listTools().tools
        val listed = tools.map { it.name }.toSet()
        val expected = headers.flatMap { categoryToolNames(it) }
        assertTrue(expected.isNotEmpty())
        expected.forEach { assertTrue("android_$it" in listed, "android_$it is not listed in $listed") }
    }

    /** The tool [toolName], disabled in Settings, MCP Tools, is not listed and a call to it fails. */
    suspend fun assertDisabledToolRefused(
        toolName: String,
        arguments: Map<String, Any?>,
    ) {
        val perms = ToolPermissionsConfig(disabledTools = setOf(toolName))
        McpIntegrationTestHelper.withTestApplication(perms = perms) { client, _ ->
            val listed = client.listTools().tools.map { it.name }
            assertFalse("android_$toolName" in listed, "android_$toolName is listed while disabled")

            val result = client.callTool(name = "android_$toolName", arguments = arguments)

            assertEquals(true, result.isError, "a call to the disabled android_$toolName must fail")
        }
    }
}
