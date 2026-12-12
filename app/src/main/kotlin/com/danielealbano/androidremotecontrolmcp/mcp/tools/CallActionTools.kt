package com.danielealbano.androidremotecontrolmcp.mcp.tools

/** The symbols Android keeps when it strips a dialed number: the rest (spaces, dashes, letters...) is dropped. */
private const val DIALABLE_SYMBOLS = "*#+N,;"

/** `place_call`, `answer_call`, `reject_call` and `end_call`: server-made results, each needing `confirm`. */
internal fun callActionTools(context: CallToolContext): List<CallTool> =
    listOf(placeTool(context), answerTool(context), rejectTool(context), endTool(context))

/**
 * The number goes to Android as given, unless Android would run it as an MMI or USSD code (see [isMmiCode]); a present
 * `account_id` is a positive integer compared as a `Long`.
 */
private fun placeTool(context: CallToolContext) =
    CallTool(CallToolNames.PLACE, CallToolDescriptions.place(context.prefix), CallToolSchemas.place) { arguments ->
        context.keyed(CallToolNames.PLACE, arguments) { values, markStarted ->
            val reader = ContactArgumentReader(values)
            context.requireConfirm(reader)
            val number = reader.requireString("number")
            if (number.isBlank()) ContactArgumentReader.invalid("number", "must not be blank")
            if (isMmiCode(number)) ContactArgumentReader.invalid("number", mmiRule(context.prefix))
            val accountId = if ("account_id" in values) reader.requireId("account_id") else null
            val speaker = reader.optionalBoolean("speaker") ?: false
            val status = context.unwrap(context.manager.placeCall(number, accountId, speaker, markStarted))
            McpToolUtils.textResult(CallToolJson.status(status, context.prefix).toString())
        }
    }

private fun answerTool(context: CallToolContext) =
    CallTool(CallToolNames.ANSWER, CallToolDescriptions.answer(context.prefix), CallToolSchemas.answer) {
        context.requireConfirm(ContactArgumentReader(context.strict(it)))
        val status = context.unwrap(context.manager.answer())
        McpToolUtils.textResult(CallToolJson.status(status, context.prefix).toString())
    }

private fun rejectTool(context: CallToolContext) =
    CallTool(CallToolNames.REJECT, CallToolDescriptions.reject(), CallToolSchemas.reject) {
        context.requireConfirm(ContactArgumentReader(context.strict(it)))
        val status = context.unwrap(context.manager.reject())
        McpToolUtils.textResult(CallToolJson.status(status, context.prefix).toString())
    }

private fun endTool(context: CallToolContext) =
    CallTool(CallToolNames.END, CallToolDescriptions.end(context.prefix), CallToolSchemas.end) {
        context.requireConfirm(ContactArgumentReader(context.strict(it)))
        val status = context.unwrap(context.manager.end())
        McpToolUtils.textResult(CallToolJson.status(status, context.prefix).toString())
    }

/**
 * Whether Android would run [number] as an MMI or USSD code instead of calling it (3GPP TS 22.030, as Android's MMI
 * parser reads it): once stripped to its dialable characters, its network part, before the first pause (`,`) or wait
 * (`;`), starts with `*` or `#`, or ends with `#`. Post-dial tones after a pause, such as `+15555550100,1234#`, stay
 * a call.
 */
private fun isMmiCode(number: String): Boolean {
    val dialed = number.filter { it.isDigit() || it in DIALABLE_SYMBOLS }
    val network = dialed.substringBefore(',').substringBefore(';')
    return network.startsWith('*') || network.startsWith('#') || network.endsWith('#')
}

private fun mmiRule(prefix: String): String =
    "USSD and MMI codes (starting with * or #, or ending with #) are refused: send a USSD code with " +
        "${prefix}${TelephonyToolNames.SEND_USSD}"
