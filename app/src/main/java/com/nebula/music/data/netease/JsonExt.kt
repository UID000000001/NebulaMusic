package com.nebula.music.data.netease

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/* Tiny null-safe helpers for walking loosely-typed NetEase JSON without reflection. */

fun JsonElement?.obj(): JsonObject? = this as? JsonObject
fun JsonElement?.arr(): JsonArray? = this as? JsonArray
fun JsonObject?.o(key: String): JsonObject? = this?.get(key) as? JsonObject
fun JsonObject?.a(key: String): JsonArray? = this?.get(key) as? JsonArray

fun JsonObject?.str(key: String): String? {
    val p = this?.get(key) as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return p.content
}

fun JsonObject?.long(key: String, def: Long = 0L): Long {
    val p = this?.get(key) as? JsonPrimitive ?: return def
    return p.longOrNull ?: p.doubleOrNull?.toLong() ?: p.content.toLongOrNull() ?: def
}

fun JsonObject?.int(key: String, def: Int = 0): Int = long(key, def.toLong()).toInt()

fun JsonObject?.bool(key: String): Boolean = (this?.get(key) as? JsonPrimitive)?.booleanOrNull ?: false

fun JsonArray?.objects(): List<JsonObject> = this?.mapNotNull { it as? JsonObject } ?: emptyList()
