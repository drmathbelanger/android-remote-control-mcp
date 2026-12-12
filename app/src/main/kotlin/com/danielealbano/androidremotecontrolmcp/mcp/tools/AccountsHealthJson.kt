package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyToolGate
import com.danielealbano.androidremotecontrolmcp.services.accounts.DeviceAccount
import com.danielealbano.androidremotecontrolmcp.services.accounts.ElevatedAccount
import com.danielealbano.androidremotecontrolmcp.services.health.HealthConnectGateway
import com.danielealbano.androidremotecontrolmcp.services.health.HealthDayTotals
import com.danielealbano.androidremotecontrolmcp.services.health.HealthMetricValue
import com.danielealbano.androidremotecontrolmcp.services.health.HealthReadQuery
import com.danielealbano.androidremotecontrolmcp.services.health.HealthRecordPage
import com.danielealbano.androidremotecontrolmcp.services.health.HealthRecordType
import com.danielealbano.androidremotecontrolmcp.services.health.HealthTimes
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.ZoneId

/** The accounts read with the elevated shell, and whether the dump they come from was cut. */
internal class ElevatedAccounts(
    val accounts: List<ElevatedAccount>,
    val truncated: Boolean,
)

/** One account as `list_accounts` returns it. */
private class AccountRow(
    val type: String,
    val name: String,
    val visibleToApp: Boolean,
    val userId: Int?,
)

/**
 * The JSON of the accounts & health tools. With Privacy Mode on, account names and the free texts of health records
 * (titles and notes) go through the gate in one batch per result, as in the contacts tools; measured health values
 * are no Privacy Mode category and are returned as read. With Privacy Mode off everything is returned as read.
 */
internal object AccountsHealthJson {
    suspend fun accounts(
        visible: List<DeviceAccount>,
        elevated: ElevatedAccounts?,
        gate: PrivacyToolGate,
        privacyEnabled: Boolean,
    ): JsonObject {
        val rows = accountRows(visible, elevated?.accounts)
        val batch = ContactPrivacyBatch(privacyEnabled)
        val names = rows.map { batch.accountName(it.name) }
        batch.resolve(gate)
        return buildJsonObject {
            putJsonArray("accounts") {
                rows.forEachIndexed { index, row ->
                    addJsonObject {
                        put("type", row.type)
                        put("name", names[index]())
                        put("visible_to_app", row.visibleToApp)
                        put("user_id", row.userId)
                    }
                }
            }
            put("hidden_accounts_included", elevated != null)
            put("elevated_output_truncated", elevated?.truncated ?: false)
        }
    }

    /** A page of records, after the type and the period read (in [zone]) that a next page must repeat. */
    suspend fun records(
        query: HealthReadQuery,
        page: HealthRecordPage,
        zone: ZoneId,
        gate: PrivacyToolGate,
        privacyEnabled: Boolean,
    ): JsonObject {
        val batch = ContactPrivacyBatch(privacyEnabled)
        val texts =
            page.records.map { record ->
                record.texts.mapValues { (field, value) ->
                    batch.register(value, ContactValuePrivacy(textField = field))
                }
            }
        batch.resolve(gate)
        return buildJsonObject {
            put("type", query.type.key)
            put("start_time", HealthTimes.format(query.start, null, zone))
            put("end_time", HealthTimes.format(query.end, null, zone))
            putJsonArray("records") {
                page.records.forEachIndexed { index, record ->
                    addJsonObject {
                        put("id", record.id)
                        put("source", record.source)
                        record.times.forEach { (field, time) -> put(field, time) }
                        record.values.forEach { (field, value) -> put(field, value) }
                        texts[index].forEach { (field, value) -> put(field, value()) }
                    }
                }
            }
            put("next_page_token", page.nextPageToken?.toString())
        }
    }

    fun totals(
        type: HealthRecordType,
        period: AggregationPeriod,
        values: List<HealthMetricValue>,
    ): JsonObject =
        buildJsonObject {
            putPeriod(type, period, "none")
            putJsonObject("totals") { putMetrics(values) }
        }

    fun days(
        type: HealthRecordType,
        period: AggregationPeriod,
        days: List<HealthDayTotals>,
    ): JsonObject =
        buildJsonObject {
            putPeriod(type, period, "day")
            putJsonArray("days") {
                days.forEach { day ->
                    addJsonObject {
                        put("date", day.date.toString())
                        putMetrics(day.values)
                    }
                }
            }
        }

    /** Each type with its permission, whether it is granted, its fields and its metrics. */
    fun types(health: HealthConnectGateway): JsonObject =
        buildJsonObject {
            putJsonArray("types") {
                HealthRecordType.entries.forEach { type ->
                    addJsonObject {
                        put("type", type.key)
                        put("permission", type.permission)
                        put("granted", health.isGranted(type.permission))
                        putJsonArray("fields") { type.fields.forEach { add(it) } }
                        putJsonArray("metrics") { type.metrics.forEach { add(it) } }
                    }
                }
            }
        }

    private fun JsonObjectBuilder.putPeriod(
        type: HealthRecordType,
        period: AggregationPeriod,
        groupBy: String,
    ) {
        put("type", type.key)
        put("start_date", period.firstDay.toString())
        put("end_date", period.lastDay.toString())
        put("time_zone", period.zone.id)
        put("group_by", groupBy)
    }

    private fun JsonObjectBuilder.putMetrics(values: List<HealthMetricValue>) {
        values.forEach { put(it.key, it.value) }
    }

    /**
     * The visible accounts alone, or, with the [elevated] dump, every account it lists (each marked visible when this
     * app sees an account of the same type and name) then the visible ones the dump did not list.
     */
    private fun accountRows(
        visible: List<DeviceAccount>,
        elevated: List<ElevatedAccount>?,
    ): List<AccountRow> {
        if (elevated == null) return visible.map { AccountRow(it.type, it.name, visibleToApp = true, userId = null) }
        val visibleKeys = visible.mapTo(HashSet()) { it.type to it.name }
        val dumpedKeys = elevated.mapTo(HashSet()) { it.type to it.name }
        return elevated.map { AccountRow(it.type, it.name, (it.type to it.name) in visibleKeys, it.userId) } +
            visible
                .filter { (it.type to it.name) !in dumpedKeys }
                .map { AccountRow(it.type, it.name, visibleToApp = true, userId = null) }
    }
}
