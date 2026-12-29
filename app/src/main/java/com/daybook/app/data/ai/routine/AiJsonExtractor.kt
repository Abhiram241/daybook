package com.daybook.app.data.ai.routine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** Pulls the first JSON object out of a model reply that may be fenced or wrapped in prose. */
object AiJsonExtractor {
    private val json = Json { isLenient = true }
    private val fence = Regex("```(?:json|JSON)?\\s*([\\s\\S]*?)```")
    private const val MAX_STARTS = 50

    fun extractObject(text: String): JsonObject? {
        val cleaned = text.removePrefix("﻿").trim()
        if (cleaned.isEmpty()) return null
        parseObject(cleaned)?.let { return it }
        for (m in fence.findAll(cleaned)) {
            val body = m.groupValues[1].trim()
            parseObject(body)?.let { return it }
            balancedScan(body)?.let { return it }
        }
        return balancedScan(cleaned)
    }

    private fun parseObject(s: String): JsonObject? =
        runCatching { json.parseToJsonElement(s) as? JsonObject }.getOrNull()

    /** Tries each '{' as a start; end found by a scanner that respects strings and escapes. */
    private fun balancedScan(s: String): JsonObject? {
        var from = 0
        var tries = 0
        while (tries < MAX_STARTS) {
            val start = s.indexOf('{', from)
            if (start < 0) return null
            tries++
            val end = matchingBrace(s, start)
            if (end > start) parseObject(s.substring(start, end + 1))?.let { return it }
            from = start + 1
        }
        return null
    }

    private fun matchingBrace(s: String, start: Int): Int {
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until s.length) {
            val c = s[i]
            if (inString) {
                when {
                    escape -> escape = false
                    c == '\\' -> escape = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) return i }
            }
        }
        return -1
    }
}
