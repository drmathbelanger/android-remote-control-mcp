package com.danielealbano.androidremotecontrolmcp.mcp.tools

import androidx.annotation.StringRes
import com.danielealbano.androidremotecontrolmcp.R

// The MCP tools as Settings, MCP Tools lists them, with their names in the user's language, which the tool-call
// overlay shows too

internal data class ParamEntry(
    val paramName: String,
    @StringRes val displayName: Int,
)

internal data class ToolEntry(
    val toolName: String,
    @StringRes val displayName: Int,
    val params: List<ParamEntry> = emptyList(),
)

internal data class ToolCategory(
    @StringRes val header: Int,
    val tools: List<ToolEntry>,
)

/** The name Settings, MCP Tools shows for the tool [toolName], or null for a tool it does not list. */
@StringRes
internal fun toolDisplayNameRes(toolName: String): Int? = TOOL_DISPLAY_NAMES[toolName]

private val TOOL_DISPLAY_NAMES: Map<String, Int> by lazy {
    ALL_TOOL_CATEGORIES.flatMap { it.tools }.associate { it.toolName to it.displayName }
}

internal val ALL_TOOL_CATEGORIES: List<ToolCategory> =
    listOf(
        ToolCategory(
            R.string.mcp_tools_category_screen,
            listOf(
                ToolEntry(
                    "get_screen_state",
                    R.string.mcp_tool_get_screen_state,
                    listOf(ParamEntry("include_screenshot", R.string.mcp_tool_param_include_screenshot)),
                ),
                ToolEntry("get_node_screenshots", R.string.mcp_tool_get_node_screenshots),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_system,
            listOf(
                ToolEntry("press_back", R.string.mcp_tool_press_back),
                ToolEntry("press_home", R.string.mcp_tool_press_home),
                ToolEntry("press_recents", R.string.mcp_tool_press_recents),
                ToolEntry("open_notifications", R.string.mcp_tool_open_notifications),
                ToolEntry("open_quick_settings", R.string.mcp_tool_open_quick_settings),
                ToolEntry("dismiss_keyboard", R.string.mcp_tool_dismiss_keyboard),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_touch,
            listOf(
                ToolEntry("tap", R.string.mcp_tool_tap),
                ToolEntry("long_press", R.string.mcp_tool_long_press),
                ToolEntry("double_tap", R.string.mcp_tool_double_tap),
                ToolEntry("swipe", R.string.mcp_tool_swipe),
                ToolEntry("scroll", R.string.mcp_tool_scroll),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_gestures,
            listOf(
                ToolEntry("pinch", R.string.mcp_tool_pinch),
                ToolEntry("custom_gesture", R.string.mcp_tool_custom_gesture),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_node_actions,
            listOf(
                ToolEntry("find_nodes", R.string.mcp_tool_find_nodes),
                ToolEntry("click_node", R.string.mcp_tool_click_node),
                ToolEntry("long_click_node", R.string.mcp_tool_long_click_node),
                ToolEntry("perform_node_action", R.string.mcp_tool_perform_node_action),
                ToolEntry("tap_node", R.string.mcp_tool_tap_node),
                ToolEntry("scroll_to_node", R.string.mcp_tool_scroll_to_node),
                ToolEntry("scroll_node", R.string.mcp_tool_scroll_node),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_text_input,
            listOf(
                ToolEntry("type_append_text", R.string.mcp_tool_type_append_text),
                ToolEntry("type_insert_text", R.string.mcp_tool_type_insert_text),
                ToolEntry("type_replace_text", R.string.mcp_tool_type_replace_text),
                ToolEntry("type_clear_text", R.string.mcp_tool_type_clear_text),
                ToolEntry("press_key", R.string.mcp_tool_press_key),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_utility,
            listOf(
                ToolEntry("get_clipboard", R.string.mcp_tool_get_clipboard),
                ToolEntry("set_clipboard", R.string.mcp_tool_set_clipboard),
                ToolEntry("wait_for_node", R.string.mcp_tool_wait_for_node),
                ToolEntry("wait_for_idle", R.string.mcp_tool_wait_for_idle),
                ToolEntry("get_node_details", R.string.mcp_tool_get_node_details),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_file_operations,
            listOf(
                ToolEntry("list_storage_locations", R.string.mcp_tool_list_storage_locations),
                ToolEntry("list_files", R.string.mcp_tool_list_files),
                ToolEntry("read_file", R.string.mcp_tool_read_file),
                ToolEntry("write_file", R.string.mcp_tool_write_file),
                ToolEntry("append_file", R.string.mcp_tool_append_file),
                ToolEntry("file_replace", R.string.mcp_tool_file_replace),
                ToolEntry("download_from_url", R.string.mcp_tool_download_from_url),
                ToolEntry("delete_file", R.string.mcp_tool_delete_file),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_storage_media,
            listOf(
                ToolEntry("get_all_files_access_status", R.string.mcp_tool_get_all_files_access_status),
                ToolEntry("list_path", R.string.mcp_tool_list_path),
                ToolEntry("stat_path", R.string.mcp_tool_stat_path),
                ToolEntry("read_path", R.string.mcp_tool_read_path),
                ToolEntry("write_path", R.string.mcp_tool_write_path),
                ToolEntry("append_path", R.string.mcp_tool_append_path),
                ToolEntry("copy_path", R.string.mcp_tool_copy_path),
                ToolEntry("move_path", R.string.mcp_tool_move_path),
                ToolEntry("delete_path", R.string.mcp_tool_delete_path),
                ToolEntry("make_directory", R.string.mcp_tool_make_directory),
                ToolEntry("search_paths", R.string.mcp_tool_search_paths),
                ToolEntry("search_media", R.string.mcp_tool_search_media),
                ToolEntry("get_media_details", R.string.mcp_tool_get_media_details),
                ToolEntry("list_media_albums", R.string.mcp_tool_list_media_albums),
                ToolEntry("delete_media", R.string.mcp_tool_delete_media),
                ToolEntry("print_file", R.string.mcp_tool_print_file),
                ToolEntry("list_media_routes", R.string.mcp_tool_list_media_routes),
                ToolEntry("select_media_route", R.string.mcp_tool_select_media_route),
                ToolEntry("open_cast_settings", R.string.mcp_tool_open_cast_settings),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_app_management,
            listOf(
                ToolEntry("open_app", R.string.mcp_tool_open_app),
                ToolEntry("list_apps", R.string.mcp_tool_list_apps),
                ToolEntry("close_app", R.string.mcp_tool_close_app),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_app_administration,
            listOf(
                ToolEntry("install_app", R.string.mcp_tool_install_app),
                ToolEntry("uninstall_app", R.string.mcp_tool_uninstall_app),
                ToolEntry("get_app_details", R.string.mcp_tool_get_app_details),
                ToolEntry("clear_app_data", R.string.mcp_tool_clear_app_data),
                ToolEntry("clear_app_cache", R.string.mcp_tool_clear_app_cache),
                ToolEntry("set_app_enabled", R.string.mcp_tool_set_app_enabled),
                ToolEntry("set_app_hidden", R.string.mcp_tool_set_app_hidden),
                ToolEntry("set_app_suspended", R.string.mcp_tool_set_app_suspended),
                ToolEntry("force_stop_app", R.string.mcp_tool_force_stop_app),
                ToolEntry("grant_app_permission", R.string.mcp_tool_grant_app_permission),
                ToolEntry("revoke_app_permission", R.string.mcp_tool_revoke_app_permission),
                ToolEntry("get_app_ops", R.string.mcp_tool_get_app_ops),
                ToolEntry("set_app_op", R.string.mcp_tool_set_app_op),
                ToolEntry("get_app_usage_stats", R.string.mcp_tool_get_app_usage_stats),
                ToolEntry("get_default_apps", R.string.mcp_tool_get_default_apps),
                ToolEntry("set_default_app", R.string.mcp_tool_set_default_app),
                ToolEntry("list_app_shortcuts", R.string.mcp_tool_list_app_shortcuts),
                ToolEntry("launch_app_shortcut", R.string.mcp_tool_launch_app_shortcut),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_camera,
            listOf(
                ToolEntry("list_cameras", R.string.mcp_tool_list_cameras),
                ToolEntry("list_camera_photo_resolutions", R.string.mcp_tool_list_camera_photo_resolutions),
                ToolEntry("list_camera_video_resolutions", R.string.mcp_tool_list_camera_video_resolutions),
                ToolEntry("take_camera_photo", R.string.mcp_tool_take_camera_photo),
                ToolEntry("save_camera_photo", R.string.mcp_tool_save_camera_photo),
                ToolEntry(
                    "save_camera_video",
                    R.string.mcp_tool_save_camera_video,
                    listOf(ParamEntry("audio", R.string.mcp_tool_param_audio)),
                ),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_intent,
            listOf(
                ToolEntry("send_intent", R.string.mcp_tool_send_intent),
                ToolEntry("open_uri", R.string.mcp_tool_open_uri),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_notifications,
            listOf(
                ToolEntry("notification_list", R.string.mcp_tool_notification_list),
                ToolEntry("notification_open", R.string.mcp_tool_notification_open),
                ToolEntry("notification_dismiss", R.string.mcp_tool_notification_dismiss),
                ToolEntry("notification_snooze", R.string.mcp_tool_notification_snooze),
                ToolEntry("notification_action", R.string.mcp_tool_notification_action),
                ToolEntry("notification_reply", R.string.mcp_tool_notification_reply),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_location,
            listOf(
                ToolEntry(
                    "get_location",
                    R.string.mcp_tool_get_location,
                    listOf(ParamEntry("fresh_fix", R.string.mcp_tool_param_fresh_fix)),
                ),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_connectivity,
            listOf(
                ToolEntry("get_network_state", R.string.mcp_tool_get_network_state),
                ToolEntry("test_network_speed", R.string.mcp_tool_test_network_speed),
                ToolEntry("set_wifi_enabled", R.string.mcp_tool_set_wifi_enabled),
                ToolEntry("scan_wifi_networks", R.string.mcp_tool_scan_wifi_networks),
                ToolEntry("list_saved_wifi_networks", R.string.mcp_tool_list_saved_wifi_networks),
                ToolEntry("connect_wifi", R.string.mcp_tool_connect_wifi),
                ToolEntry("disconnect_wifi", R.string.mcp_tool_disconnect_wifi),
                ToolEntry("forget_wifi_network", R.string.mcp_tool_forget_wifi_network),
                ToolEntry("set_bluetooth_enabled", R.string.mcp_tool_set_bluetooth_enabled),
                ToolEntry("list_bluetooth_devices", R.string.mcp_tool_list_bluetooth_devices),
                ToolEntry("connect_bluetooth_device", R.string.mcp_tool_connect_bluetooth_device),
                ToolEntry("disconnect_bluetooth_device", R.string.mcp_tool_disconnect_bluetooth_device),
                ToolEntry("set_mobile_data_enabled", R.string.mcp_tool_set_mobile_data_enabled),
                ToolEntry("set_airplane_mode", R.string.mcp_tool_set_airplane_mode),
                ToolEntry("set_hotspot_enabled", R.string.mcp_tool_set_hotspot_enabled),
                ToolEntry("set_nfc_enabled", R.string.mcp_tool_set_nfc_enabled),
                ToolEntry("set_location_enabled", R.string.mcp_tool_set_location_enabled),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_sharing,
            listOf(
                ToolEntry("get_shared_content", R.string.mcp_tool_get_shared_content),
                ToolEntry("share_file_via_web", R.string.mcp_tool_share_file_via_web),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_shell,
            listOf(
                ToolEntry("shell_exec", R.string.mcp_tool_shell_exec),
                ToolEntry("shell_start", R.string.mcp_tool_shell_start),
                ToolEntry("shell_output", R.string.mcp_tool_shell_output),
                ToolEntry("shell_kill", R.string.mcp_tool_shell_kill),
                ToolEntry("shell_list", R.string.mcp_tool_shell_list),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_contacts,
            listOf(
                ToolEntry("list_contact_accounts", R.string.mcp_tool_list_contact_accounts),
                ToolEntry("search_contacts", R.string.mcp_tool_search_contacts),
                ToolEntry("get_contact", R.string.mcp_tool_get_contact),
                ToolEntry("create_contact", R.string.mcp_tool_create_contact),
                ToolEntry("update_contact", R.string.mcp_tool_update_contact),
                ToolEntry("delete_contact", R.string.mcp_tool_delete_contact),
                ToolEntry("list_contact_groups", R.string.mcp_tool_list_contact_groups),
                ToolEntry("create_contact_group", R.string.mcp_tool_create_contact_group),
                ToolEntry("rename_contact_group", R.string.mcp_tool_rename_contact_group),
                ToolEntry("delete_contact_group", R.string.mcp_tool_delete_contact_group),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_calls,
            listOf(
                ToolEntry("list_phone_accounts", R.string.mcp_tool_list_phone_accounts),
                ToolEntry("get_sim_phone_numbers", R.string.mcp_tool_get_sim_phone_numbers),
                ToolEntry("get_call_state", R.string.mcp_tool_get_call_state),
                ToolEntry("place_call", R.string.mcp_tool_place_call),
                ToolEntry("answer_call", R.string.mcp_tool_answer_call),
                ToolEntry("reject_call", R.string.mcp_tool_reject_call),
                ToolEntry("end_call", R.string.mcp_tool_end_call),
                ToolEntry("search_call_log", R.string.mcp_tool_search_call_log),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_calls_advanced,
            listOf(
                ToolEntry("add_call_log_entry", R.string.mcp_tool_add_call_log_entry),
                ToolEntry("delete_call_log_entries", R.string.mcp_tool_delete_call_log_entries),
                ToolEntry("send_ussd", R.string.mcp_tool_send_ussd),
                ToolEntry("get_call_audio_state", R.string.mcp_tool_get_call_audio_state),
                ToolEntry("set_call_speakerphone", R.string.mcp_tool_set_call_speakerphone),
                ToolEntry("set_call_muted", R.string.mcp_tool_set_call_muted),
                ToolEntry("send_dtmf", R.string.mcp_tool_send_dtmf),
                ToolEntry("list_blocked_numbers", R.string.mcp_tool_list_blocked_numbers),
                ToolEntry("block_number", R.string.mcp_tool_block_number),
                ToolEntry("unblock_number", R.string.mcp_tool_unblock_number),
                ToolEntry("list_voicemails", R.string.mcp_tool_list_voicemails),
                ToolEntry("get_voicemail", R.string.mcp_tool_get_voicemail),
                ToolEntry("delete_voicemail", R.string.mcp_tool_delete_voicemail),
                ToolEntry("get_voicemail_number", R.string.mcp_tool_get_voicemail_number),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_sms,
            listOf(
                ToolEntry("list_sms_threads", R.string.mcp_tool_list_sms_threads),
                ToolEntry("search_sms", R.string.mcp_tool_search_sms),
                ToolEntry("get_sms", R.string.mcp_tool_get_sms),
                ToolEntry("send_sms", R.string.mcp_tool_send_sms),
                ToolEntry("wait_for_sms", R.string.mcp_tool_wait_for_sms),
                ToolEntry("search_mms", R.string.mcp_tool_search_mms),
                ToolEntry("get_mms", R.string.mcp_tool_get_mms),
                ToolEntry("send_mms", R.string.mcp_tool_send_mms),
                ToolEntry("mark_sms_read", R.string.mcp_tool_mark_sms_read),
                ToolEntry("delete_sms", R.string.mcp_tool_delete_sms),
                ToolEntry("delete_mms", R.string.mcp_tool_delete_mms),
                ToolEntry("get_sms_app_status", R.string.mcp_tool_get_sms_app_status),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_calendar,
            listOf(
                ToolEntry("list_calendars", R.string.mcp_tool_list_calendars),
                ToolEntry("create_calendar", R.string.mcp_tool_create_calendar),
                ToolEntry("update_calendar", R.string.mcp_tool_update_calendar),
                ToolEntry("delete_calendar", R.string.mcp_tool_delete_calendar),
                ToolEntry("search_calendar_events", R.string.mcp_tool_search_calendar_events),
                ToolEntry("get_calendar_event", R.string.mcp_tool_get_calendar_event),
                ToolEntry("create_calendar_event", R.string.mcp_tool_create_calendar_event),
                ToolEntry("update_calendar_event", R.string.mcp_tool_update_calendar_event),
                ToolEntry("delete_calendar_event", R.string.mcp_tool_delete_calendar_event),
                ToolEntry("respond_to_calendar_event", R.string.mcp_tool_respond_to_calendar_event),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_display_power,
            listOf(
                ToolEntry("wake_screen", R.string.mcp_tool_wake_screen),
                ToolEntry("sleep_screen", R.string.mcp_tool_sleep_screen),
                ToolEntry("get_screen_power_state", R.string.mcp_tool_get_screen_power_state),
                ToolEntry("lock_screen", R.string.mcp_tool_lock_screen),
                ToolEntry("dismiss_keyguard", R.string.mcp_tool_dismiss_keyguard),
                ToolEntry("unlock_with_pin", R.string.mcp_tool_unlock_with_pin),
                ToolEntry("get_display_settings", R.string.mcp_tool_get_display_settings),
                ToolEntry("set_screen_timeout", R.string.mcp_tool_set_screen_timeout),
                ToolEntry("set_auto_rotate", R.string.mcp_tool_set_auto_rotate),
                ToolEntry("set_rotation", R.string.mcp_tool_set_rotation),
                ToolEntry("set_brightness", R.string.mcp_tool_set_brightness),
                ToolEntry("set_dark_mode", R.string.mcp_tool_set_dark_mode),
                ToolEntry("set_keep_screen_on", R.string.mcp_tool_set_keep_screen_on),
                ToolEntry("save_screenshot", R.string.mcp_tool_save_screenshot),
                ToolEntry("start_screen_recording", R.string.mcp_tool_start_screen_recording),
                ToolEntry("stop_screen_recording", R.string.mcp_tool_stop_screen_recording),
                ToolEntry("get_screen_recording_state", R.string.mcp_tool_get_screen_recording_state),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_keys_input,
            listOf(
                ToolEntry("press_key_code", R.string.mcp_tool_press_key_code),
                ToolEntry("list_key_codes", R.string.mcp_tool_list_key_codes),
                ToolEntry("list_input_methods", R.string.mcp_tool_list_input_methods),
                ToolEntry("set_input_method", R.string.mcp_tool_set_input_method),
                ToolEntry("set_input_method_enabled", R.string.mcp_tool_set_input_method_enabled),
                ToolEntry("show_input_method_picker", R.string.mcp_tool_show_input_method_picker),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_automation,
            listOf(
                ToolEntry("run_tasker_task", R.string.mcp_tool_run_tasker_task),
                ToolEntry("list_tasker_tasks", R.string.mcp_tool_list_tasker_tasks),
                ToolEntry("start_voice_assistant", R.string.mcp_tool_start_voice_assistant),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_device_settings,
            listOf(
                ToolEntry("get_setting", R.string.mcp_tool_get_setting),
                ToolEntry("list_settings", R.string.mcp_tool_list_settings),
                ToolEntry("put_setting", R.string.mcp_tool_put_setting),
                ToolEntry("delete_setting", R.string.mcp_tool_delete_setting),
                ToolEntry("set_flashlight", R.string.mcp_tool_set_flashlight),
                ToolEntry("get_flashlight_state", R.string.mcp_tool_get_flashlight_state),
                ToolEntry("set_wallpaper", R.string.mcp_tool_set_wallpaper),
                ToolEntry("list_ringtones", R.string.mcp_tool_list_ringtones),
                ToolEntry("get_default_ringtone", R.string.mcp_tool_get_default_ringtone),
                ToolEntry("set_default_ringtone", R.string.mcp_tool_set_default_ringtone),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_audio,
            listOf(
                ToolEntry("get_audio_state", R.string.mcp_tool_get_audio_state),
                ToolEntry("set_volume", R.string.mcp_tool_set_volume),
                ToolEntry("adjust_volume", R.string.mcp_tool_adjust_volume),
                ToolEntry("set_ringer_mode", R.string.mcp_tool_set_ringer_mode),
                ToolEntry("get_do_not_disturb", R.string.mcp_tool_get_do_not_disturb),
                ToolEntry("set_do_not_disturb", R.string.mcp_tool_set_do_not_disturb),
                ToolEntry("list_media_sessions", R.string.mcp_tool_list_media_sessions),
                ToolEntry("media_control", R.string.mcp_tool_media_control),
                ToolEntry("play_audio", R.string.mcp_tool_play_audio),
                ToolEntry("stop_audio", R.string.mcp_tool_stop_audio),
                ToolEntry("get_audio_playback_state", R.string.mcp_tool_get_audio_playback_state),
                ToolEntry("speak_text", R.string.mcp_tool_speak_text),
                ToolEntry("stop_speaking", R.string.mcp_tool_stop_speaking),
                ToolEntry("list_tts_voices", R.string.mcp_tool_list_tts_voices),
                ToolEntry("start_audio_recording", R.string.mcp_tool_start_audio_recording),
                ToolEntry("stop_audio_recording", R.string.mcp_tool_stop_audio_recording),
                ToolEntry("get_audio_recording_state", R.string.mcp_tool_get_audio_recording_state),
                ToolEntry("vibrate", R.string.mcp_tool_vibrate),
                ToolEntry("cancel_vibration", R.string.mcp_tool_cancel_vibration),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_reminders,
            listOf(
                ToolEntry("post_notification", R.string.mcp_tool_post_notification),
                ToolEntry("cancel_posted_notification", R.string.mcp_tool_cancel_posted_notification),
                ToolEntry("list_posted_notifications", R.string.mcp_tool_list_posted_notifications),
                ToolEntry("create_reminder", R.string.mcp_tool_create_reminder),
                ToolEntry("list_reminders", R.string.mcp_tool_list_reminders),
                ToolEntry("cancel_reminder", R.string.mcp_tool_cancel_reminder),
                ToolEntry("set_alarm", R.string.mcp_tool_set_alarm),
                ToolEntry("set_timer", R.string.mcp_tool_set_timer),
                ToolEntry("show_alarms", R.string.mcp_tool_show_alarms),
                ToolEntry("dismiss_alarm", R.string.mcp_tool_dismiss_alarm),
                ToolEntry("snooze_alarm", R.string.mcp_tool_snooze_alarm),
                ToolEntry("get_next_alarm", R.string.mcp_tool_get_next_alarm),
                ToolEntry("schedule_action", R.string.mcp_tool_schedule_action),
                ToolEntry("list_scheduled_actions", R.string.mcp_tool_list_scheduled_actions),
                ToolEntry("cancel_scheduled_action", R.string.mcp_tool_cancel_scheduled_action),
                ToolEntry("get_scheduled_action_result", R.string.mcp_tool_get_scheduled_action_result),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_device_status,
            listOf(
                ToolEntry("get_device_info", R.string.mcp_tool_get_device_info),
                ToolEntry("get_battery_status", R.string.mcp_tool_get_battery_status),
                ToolEntry("get_storage_status", R.string.mcp_tool_get_storage_status),
                ToolEntry("get_memory_status", R.string.mcp_tool_get_memory_status),
                ToolEntry("get_thermal_status", R.string.mcp_tool_get_thermal_status),
                ToolEntry("list_sensors", R.string.mcp_tool_list_sensors),
                ToolEntry("read_sensor", R.string.mcp_tool_read_sensor),
                ToolEntry("get_step_count", R.string.mcp_tool_get_step_count),
                ToolEntry("reboot_device", R.string.mcp_tool_reboot_device),
                ToolEntry("shutdown_device", R.string.mcp_tool_shutdown_device),
                ToolEntry("read_logcat", R.string.mcp_tool_read_logcat),
                ToolEntry("dumpsys", R.string.mcp_tool_dumpsys),
                ToolEntry("list_dumpsys_services", R.string.mcp_tool_list_dumpsys_services),
            ),
        ),
        ToolCategory(
            R.string.mcp_tools_category_accounts_health,
            listOf(
                ToolEntry(
                    "list_accounts",
                    R.string.mcp_tool_list_accounts,
                    listOf(ParamEntry("include_hidden", R.string.mcp_tool_param_include_hidden)),
                ),
                ToolEntry("get_health_connect_status", R.string.mcp_tool_get_health_connect_status),
                ToolEntry("list_health_record_types", R.string.mcp_tool_list_health_record_types),
                ToolEntry("read_health_records", R.string.mcp_tool_read_health_records),
                ToolEntry("aggregate_health_data", R.string.mcp_tool_aggregate_health_data),
                ToolEntry("open_health_permissions", R.string.mcp_tool_open_health_permissions),
            ),
        ),
    )
