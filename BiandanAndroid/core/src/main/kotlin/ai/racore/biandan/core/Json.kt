package ai.racore.biandan.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** Swift: Core/JSONValue.swift. Lenient attribute readers over kotlinx JsonElement. */
object Jsons {
    fun parse(text: String): JsonElement? = try { Json.parseToJsonElement(text) } catch (e: Exception) { null }
    fun parseObject(text: String): JsonObject? = parse(text) as? JsonObject
}

fun JsonElement.intValue(): Int? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    if (p.isString) return p.content.trim().toIntOrNull()
    p.booleanOrNull?.let { return if (it) 1 else 0 }
    p.content.toLongOrNull()?.let { return it.toInt().takeIf { v -> v.toLong() == it } }
    val d = p.doubleOrNull ?: return null
    if (!d.isFinite() || d != Math.rint(d)) return null
    return d.toLong().toInt()
}

fun JsonElement.doubleValue(): Double? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return if (p.isString) p.content.trim().toDoubleOrNull() else p.doubleOrNull
}

fun JsonElement.stringValue(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content

/** Business ids may be numbers or numeric strings; normalized to decimal text. */
fun JsonElement.identifierString(): String? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    if (!p.isString) {
        p.content.toLongOrNull()?.let { return it.toString() }
        val d = p.doubleOrNull ?: return null
        return if (d == Math.rint(d) && d.isFinite()) d.toLong().toString() else null
    }
    val t = p.content.trim()
    t.toLongOrNull()?.let { return it.toString() }
    return t.ifEmpty { null }
}

/** Python `bool(value)`. */
fun JsonElement.isTruthy(): Boolean = when (this) {
    is JsonNull -> false
    is JsonArray -> isNotEmpty()
    is JsonObject -> isNotEmpty()
    is JsonPrimitive -> if (isString) content.isNotEmpty() else booleanOrNull ?: (doubleOrNull?.let { it != 0.0 } ?: false)
}

fun JsonObject.int(key: String): Int? = this[key]?.intValue()
fun JsonObject.double(key: String): Double? = this[key]?.doubleValue()
fun JsonObject.string(key: String): String? = this[key]?.stringValue()
fun JsonObject.identifier(key: String): String? = this[key]?.identifierString()
/** Swift: JSONValue.displayText. Short text for the inspector; strings stay as-is, empty strings show as "". */
fun JsonElement.displayText(): String = when (this) {
    is JsonNull -> "null"
    is JsonPrimitive -> if (isString) content.ifEmpty { "\"\"" } else content
    else -> toString()
}
