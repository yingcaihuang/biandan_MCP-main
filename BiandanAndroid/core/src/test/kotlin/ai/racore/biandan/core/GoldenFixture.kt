package ai.racore.biandan.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** Loads golden.json (copied from BiandanMac/Tests/BiandanMacTests/Fixtures) from test resources. */
object GoldenFixture {
    private val root: JsonObject by lazy {
        val text = GoldenFixture::class.java.getResourceAsStream("/golden.json")!!.readBytes().toString(Charsets.UTF_8)
        Json.parseToJsonElement(text).jsonObject
    }

    fun cases(key: String): List<JsonObject> {
        val list = root[key]!!.jsonArray.map { it.jsonObject }
        check(list.isNotEmpty()) { "golden key $key is empty" }
        return list
    }

    fun raw(key: String): JsonElement = root[key]!!
    val keys: Set<String> get() = root.keys
}

fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
fun JsonArray.strings(): List<String> = map { (it as JsonPrimitive).content }
