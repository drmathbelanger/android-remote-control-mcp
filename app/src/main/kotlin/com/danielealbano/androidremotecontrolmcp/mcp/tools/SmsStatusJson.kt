package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.sms.SmsAppStatus
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsSendResult
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** The JSON of the sends' results and of `get_sms_app_status`: server-made, no device text in it but SIM names. */
internal object SmsStatusJson {
    /** [given] are the numbers as the agent gave them, in the order of the deliveries, shown instead of Android's. */
    fun sendResult(
        result: SmsSendResult,
        given: List<String>,
    ): JsonObject =
        buildJsonObject {
            put("subscription_id", result.subscriptionId)
            putJsonArray("results") {
                result.deliveries.forEachIndexed { index, delivery ->
                    addJsonObject {
                        put("number", given.getOrNull(index) ?: delivery.number)
                        put("status", delivery.status)
                        put("parts", delivery.parts)
                        delivery.error?.let { put("error", it) }
                        delivery.errorCode?.let { put("error_code", it) }
                    }
                }
            }
        }

    fun status(status: SmsAppStatus): JsonObject =
        buildJsonObject {
            put("default_sms_package", status.defaultSmsPackage)
            put("is_default", status.isDefault)
            put("role_available", status.roleAvailable)
            put("permissions", buildJsonObject { status.permissions.forEach { (name, granted) -> put(name, granted) } })
            put("can", capabilitiesOf(status))
            put("sims", simsOf(status))
        }

    // What the SMS tools can do with the current grants and role
    private fun capabilitiesOf(status: SmsAppStatus): JsonObject {
        val granted = status.permissions
        return buildJsonObject {
            put("read", granted["READ_SMS"] == true)
            put("send", granted["SEND_SMS"] == true)
            put("wait_for_sms", granted["RECEIVE_SMS"] == true)
            put("list_sims", granted["READ_PHONE_STATE"] == true)
            put("contact_names", granted["READ_CONTACTS"] == true)
            put("mark_read_and_delete", status.isDefault)
        }
    }

    private fun simsOf(status: SmsAppStatus): JsonElement =
        status.sims?.let { sims ->
            buildJsonArray {
                sims.forEach { sim ->
                    addJsonObject {
                        put("subscription_id", sim.subscriptionId)
                        put("sim_slot", sim.simSlot)
                        put("display_name", sim.displayName)
                        put("carrier_name", sim.carrierName)
                        put("default_for_sms", sim.defaultForSms)
                    }
                }
            }
        } ?: JsonNull
}
