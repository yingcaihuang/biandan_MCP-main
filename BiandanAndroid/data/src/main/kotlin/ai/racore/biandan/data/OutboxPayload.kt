package ai.racore.biandan.data
import ai.racore.biandan.core.Jsons
import ai.racore.biandan.core.RecordKind
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
/**
 * `outbox.payload` formats (JSON object text):
 * - create: the attributes to create.
 * - update: `{"changes": {...}, "base": {...}}`; `base` holds the values the user saw for the changed keys,
 *   which is what [ai.racore.biandan.core.ConflictMerge] needs after a 409.
 * - delete: `{}`.
 */
object OutboxPayload {
    const val CREATE = "create"
    const val UPDATE = "update"
    const val DELETE = "delete"
    fun create(kind: RecordKind, localId: String, attributes: JsonObject, now: Long) =
        OutboxEntity(kind = kind.wire, cloudId = localId, op = CREATE, payload = attributes.toString(), createdAt = now)
    fun update(kind: RecordKind, cloudId: String, version: Int?, oldRaw: String, changes: Map<String, JsonElement>, now: Long): OutboxEntity {
        val old = Jsons.parseObject(oldRaw) ?: JsonObject(emptyMap())
        val payload = buildJsonObject {
            put("changes", JsonObject(changes))
            put("base", JsonObject(changes.keys.mapNotNull { k -> old[k]?.let { k to it } }.toMap()))
        }
        return OutboxEntity(kind = kind.wire, cloudId = cloudId, op = UPDATE, payload = payload.toString(), createdAt = now, baseVersion = version)
    }
    fun delete(kind: RecordKind, cloudId: String, version: Int?, now: Long) =
        OutboxEntity(kind = kind.wire, cloudId = cloudId, op = DELETE, payload = "{}", createdAt = now, baseVersion = version)
    class Update(val changes: JsonObject, val base: JsonObject)
    fun parseUpdate(payload: String): Update {
        val o = Jsons.parseObject(payload) ?: JsonObject(emptyMap())
        return Update(o["changes"] as? JsonObject ?: JsonObject(emptyMap()), o["base"] as? JsonObject ?: JsonObject(emptyMap()))
    }
    fun parseAttributes(payload: String): JsonObject = Jsons.parseObject(payload) ?: JsonObject(emptyMap())
}
