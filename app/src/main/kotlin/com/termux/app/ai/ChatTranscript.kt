package com.termux.app.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Serialises a conversation to the JSON format the export writes.
 *
 * Kept as a pure function, free of Android types, for two reasons. The format is a contract: once a
 * user has a script that reads these files, changing a field breaks their work, so every rule here is
 * pinned by a test. And it is the one part of exporting that can be verified at all in this project —
 * the system file picker cannot be driven without a device.
 *
 * Design decisions worth stating, because each is a choice a reader might otherwise reverse:
 *
 * - **A schema string with a version.** The file is meant to outlive this app version.
 * - **Untruncated tool text.** [TurnStep.fullArguments] and [TurnStep.fullResult] are used, never the
 *   one-line [TurnStep.detail]. The panel truncates its rows for reasons of space; a truncated export
 *   would carry that loss into the only copy the user keeps.
 * - **Reasoning text and counts.** [TurnBlock.Reasoning] carries the full chain of thought, so the export
 *   records it alongside how long the model spent on it. A message built before reasoning was retained
 *   has only the counts, and still exports those.
 * - **No system prompt.** It embeds a live terminal snapshot: noise for a transcript, and it can carry
 *   paths the user did not mean to hand to whatever they send the file to.
 * - **No credential.** [meta]'s endpoint is written; the API key is not part of this type at all.
 */
object ChatTranscript {

    /** Identifies the format and its version. Bump the suffix on any breaking change. */
    const val SCHEMA = "termux-assistant-transcript/1"

    /**
     * Everything about the conversation that is not a message.
     *
     * @param exportedAtMs wall-clock time, used for the timestamp field.
     * @param model the model the request was addressed to.
     * @param endpoint the endpoint the request went to. Never the key.
     */
    data class Meta(
        val exportedAtMs: Long,
        val model: String,
        val endpoint: String,
    )

    /**
     * Builds the document.
     *
     * @param messages the panel's transcript, in order.
     * @param meta conversation metadata.
     * @param indent spaces per level; 2 by default so the file is diffable and readable by eye.
     */
    fun toJson(
        messages: List<TurnMessage>,
        meta: Meta,
        indent: Int = 2,
    ): String {
        val array = JSONArray()
        messages.forEach { array.put(messageToJson(it)) }

        // Built with separate statements rather than a `put` chain. Under Robolectric the org.json
        // implementation returns null from `put`, so chaining throws an NPE in tests while working on a
        // device — a difference worth not depending on either way.
        val root = JSONObject()
        root.put("schema", SCHEMA)
        root.put("exportedAt", formatTimestamp(meta.exportedAtMs))
        root.put("model", meta.model)
        root.put("endpoint", meta.endpoint)
        // Redundant with messages.length, and written anyway: a consumer should be able to state the
        // count without parsing the array, and a truncated file then shows up as a mismatch.
        root.put("messageCount", messages.size)
        root.put("messages", array)

        // Pretty-printed by hand instead of `toString(indent)`.
        //
        // `JSONObject.toString(int)` is not implemented by the org.json build that unit tests run
        // against — it throws inside `toString(...)`, which is also why the one existing caller wraps it
        // in runCatching. Depending on it here would mean the export format could only be verified on a
        // device. The indent parameter is honoured explicitly so the output is identical either way.
        return if (indent <= 0) root.toString() else prettyPrint(root, root.toString(), indent)
    }

    /**
     * Re-indents a compact JSON string.
     *
     * A string-level reformat rather than a recursive walk: it is a handful of lines, it cannot disagree
     * with the value it is given, and it keeps the nesting logic out of the schema code. String literals
     * are tracked so a `{` inside a value or a `\/`-escaped quote cannot be mistaken for structure.
     */
    private fun prettyPrint(root: JSONObject, compact: String, indent: Int): String {
        val step = " ".repeat(indent)
        val out = StringBuilder(compact.length + compact.length / 4)
        var depth = 0
        var inString = false
        var escaped = false

        for (ch in compact) {
            if (inString) {
                out.append(ch)
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    ch == '"' -> inString = false
                }
                continue
            }
            when (ch) {
                '"' -> {
                    inString = true
                    out.append(ch)
                }
                '{', '[' -> {
                    out.append(ch)
                    depth++
                    out.append('\n').append(step.repeat(depth))
                }
                '}', ']' -> {
                    depth--
                    out.append('\n').append(step.repeat(depth)).append(ch)
                }
                ',' -> out.append(ch).append('\n').append(step.repeat(depth))
                // The space after a key's colon is already present in the compact form.
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

    private fun messageToJson(message: TurnMessage): JSONObject {
        val obj = JSONObject()
        obj.put("role", message.role)
        obj.put("text", message.text)

        // Omitted rather than written as zeroes or null: a reader should be able to tell "the model did
        // not reason" from "it reasoned and we recorded nothing", and only the absent field says that.
        if (message.reasoningChars > 0) {
            val reasoning = JSONObject()
            reasoning.put("chars", message.reasoningChars)
            reasoning.put("durationMs", message.reasoningMs)
            // The text itself, when the turn retained it. Absent for older messages, which recorded only
            // how much thinking there was.
            val text = message.blocks
                .filterIsInstance<TurnBlock.Reasoning>()
                .joinToString("\n\n") { it.text }
            if (text.isNotBlank()) reasoning.put("text", text)
            obj.put("reasoning", reasoning)
        }

        if (message.steps.isNotEmpty()) {
            val steps = JSONArray()
            message.steps.forEach { steps.put(stepToJson(it)) }
            obj.put("steps", steps)
        }

        return obj
    }

    private fun stepToJson(step: TurnStep): JSONObject {
        val obj = JSONObject()
        obj.put("label", step.label)
        // The short form the row shows, kept alongside the full text so a reader can render a summary
        // without re-implementing the panel's truncation.
        obj.put("summary", step.detail)
        obj.put("finished", step.finished)
        obj.put("isError", step.isError)
        obj.put("arguments", step.fullArguments)
        obj.put("result", step.fullResult)
        return obj
    }

    /**
     * Formats an instant as an ISO-8601 UTC timestamp.
     *
     * Hand-rolled rather than `SimpleDateFormat`, which is neither thread-safe nor timezone-explicit
     * unless carefully configured. A transcript timestamp is unambiguous only if it says UTC.
     */
    internal fun formatTimestamp(epochMs: Long): String {
        val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        calendar.timeInMillis = epochMs
        return buildString {
            append(calendar.get(java.util.Calendar.YEAR))
            append('-')
            append(pad(calendar.get(java.util.Calendar.MONTH) + 1))
            append('-')
            append(pad(calendar.get(java.util.Calendar.DAY_OF_MONTH)))
            append('T')
            append(pad(calendar.get(java.util.Calendar.HOUR_OF_DAY)))
            append(':')
            append(pad(calendar.get(java.util.Calendar.MINUTE)))
            append(':')
            append(pad(calendar.get(java.util.Calendar.SECOND)))
            append('Z')
        }
    }

    private fun pad(value: Int): String = if (value < 10) "0$value" else value.toString()
}
