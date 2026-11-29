package ai.racore.biandan.core
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.util.Base64

/** Ported from Swift CoreTests.testNormalizeRecord, ConflictTests, RenewalTests; AttributeMatch cases follow Python `==` semantics. */
class RawRecordMergeTest {
    private fun json(s: String) = Jsons.parse(s)!!
    private fun obj(vararg p: Pair<String, Any?>) = buildJsonObject {
        for ((k, v) in p) when (v) { null -> put(k, JsonNull); is Boolean -> put(k, v); is Int -> put(k, v); is Double -> put(k, v); else -> put(k, v.toString()) }
    }

    // ---- RawRecord.normalize ----
    @Test fun normalizeWrappedFieldsKeepsMeta() {
        val r = RawRecord.normalize(json("""{"recordID":"abc","version":3,"createdTime":"2026-11-01T00:00:00Z","editedTime":1700000000,
            "fields":{"id1":{"value":12},"taskTitle":{"value":"x"},"plain":5}}"""), RecordKind.TASK)
        assertEquals("abc", r.cloudId); assertEquals(3, r.version)
        assertEquals("12", r.businessId)
        assertEquals("x", r.attributes!!.string("taskTitle"))
        assertEquals(5, r.attributes!!.int("plain"))      // unwrapped values stay as they are
        assertEquals("2026-11-01T00:00:00Z", r.createdTime)
        assertEquals("1700000000", r.editedTime)          // non-string -> display text
    }
    @Test fun normalizeIdShapesAndErrors() {
        val idOnly = RawRecord.normalize(json("""{"id":"r1"}"""), RecordKind.SHOW_TASK)
        assertNull(idOnly.attributes); assertNull(idOnly.businessId); assertNull(idOnly.createdTime)
        // recordID null falls back to id; numeric ids become decimal text; long string ids stay strings.
        assertEquals("7", RawRecord.normalize(json("""{"recordID":null,"id":7}"""), RecordKind.TASK).cloudId)
        assertEquals("012345678901234567890", RawRecord.normalize(json("""{"id":"012345678901234567890"}"""), RecordKind.TASK).cloudId)
        // attributes wins over fields.
        assertEquals("a", RawRecord.normalize(json("""{"id":"x","attributes":{"k":"a"},"fields":{"k":{"value":"b"}}}"""), RecordKind.TASK).attributes!!.string("k"))
        for (bad in listOf("""{"version":1}""", """{"id":""}""", """{"id":null}""", "[]", "3")) {
            try { RawRecord.normalize(json(bad), RecordKind.TASK); fail(bad) } catch (e: CloudException) { }
        }
        assertEquals("专注记录", RecordKind.TOMATO.title)
        assertEquals(listOf(RecordKind.FAVORITES, RecordKind.TASK, RecordKind.SHOW_TASK, RecordKind.TOMATO), RecordKind.pullOrder)
    }
    @Test fun displayText() {
        assertEquals("null", JsonNull.displayText()); assertEquals("true", JsonPrimitive(true).displayText())
        assertEquals("\"\"", JsonPrimitive("").displayText()); assertEquals("a", JsonPrimitive("a").displayText())
        assertEquals("[1]", buildJsonArray { add(JsonPrimitive(1)) }.displayText())
    }

    // ---- AttributeMatch ----
    @Test fun attributeMatchPythonSemantics() {
        // identity keys compare as text, whatever the wire type
        for (k in listOf("id1", "id2", "id3", "time")) assertTrue(AttributeMatch.matches(JsonPrimitive("42"), JsonPrimitive(42), k))
        assertTrue(AttributeMatch.matches(null, JsonNull, "id1"))      // both empty
        assertFalse(AttributeMatch.matches(JsonPrimitive("42"), JsonPrimitive(43), "id1"))
        // 1 == 1.0 == True, 0 == 0.0 == False
        assertTrue(AttributeMatch.matches(JsonPrimitive(1), JsonPrimitive(1.0), "x"))
        assertTrue(AttributeMatch.matches(JsonPrimitive(true), JsonPrimitive(1), "x"))
        assertTrue(AttributeMatch.matches(JsonPrimitive(0), JsonPrimitive(false), "x"))
        assertFalse(AttributeMatch.matches(JsonPrimitive(2), JsonPrimitive(true), "x"))
        // strings are never numbers
        assertFalse(AttributeMatch.matches(JsonPrimitive("1"), JsonPrimitive(1), "x"))
        assertFalse(AttributeMatch.matches(JsonPrimitive("1"), JsonPrimitive(true), "x"))
        // missing = null; only equals null
        assertTrue(AttributeMatch.matches(null, JsonNull, "x"))
        assertFalse(AttributeMatch.matches(null, JsonPrimitive(0), "x"))
        assertFalse(AttributeMatch.matches(JsonNull, JsonPrimitive(""), "x"))
        // arrays/objects compare structurally
        assertTrue(AttributeMatch.matches(buildJsonArray { add(JsonPrimitive("a")) }, buildJsonArray { add(JsonPrimitive("a")) }, "x"))
        assertFalse(AttributeMatch.matches(obj("a" to 1), obj("a" to 2), "x"))
    }

    // ---- ConflictMerge (Swift ConflictTests) ----
    @Test fun otherFieldChangedRetriesOurChange() {
        val r = ConflictMerge.resolve(obj("taskTitle" to "读书", "isImportant" to 0), obj("taskTitle" to "读书", "isImportant" to 1), obj("taskTitle" to "读两本书"))
        assertEquals(obj("taskTitle" to "读两本书"), r.remaining); assertTrue(r.conflicts.isEmpty())
    }
    @Test fun sameValueAlreadyWrittenWithBoolVsInt() {
        val r = ConflictMerge.resolve(obj("isUrgency" to 0), obj("isUrgency" to true), obj("isUrgency" to 1))
        assertTrue(r.remaining.isEmpty()); assertTrue(r.conflicts.isEmpty())
    }
    @Test fun sameFieldChangedElsewhereIsConflict() {
        val r = ConflictMerge.resolve(
            obj("taskTitle" to "读书", "startTime" to "2026-11-20"), obj("taskTitle" to "看电影", "startTime" to "2026-11-20"),
            obj("taskTitle" to "读两本书", "startTime" to "2026-11-21"))
        assertEquals(listOf("taskTitle"), r.conflicts)
        assertEquals(obj("startTime" to "2026-11-21"), r.remaining)
    }
    @Test fun missingFieldTreatedAsUntouched() {
        val r = ConflictMerge.resolve(JsonObject(emptyMap()), JsonObject(emptyMap()), obj("location" to "公司"))
        assertEquals(obj("location" to "公司"), r.remaining)
        val added = ConflictMerge.resolve(JsonObject(emptyMap()), obj("location" to "家"), obj("location" to "公司"))
        assertEquals(listOf("location"), added.conflicts)
        // latest has an explicit null where base had nothing: still untouched
        assertEquals(obj("location" to "公司"), ConflictMerge.resolve(JsonObject(emptyMap()), obj("location" to null), obj("location" to "公司")).remaining)
    }
    @Test fun messageDedupesLabels() {
        val text = ConflictMerge.message(RecordKind.TASK, listOf("latitude", "location", "taskTitle"))
        assertTrue(text.contains("已被其他设备修改"))
        assertTrue(text.contains("地点、标题"))
        assertTrue(text.startsWith("这条待办定义"))
        assertEquals("zzz", ConflictMerge.label("zzz"))
    }

    // ---- RenewalStatus / RenewalText (Swift RenewalTests) ----
    private fun b64(text: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(text.toByteArray())
    private val shanghai = ZoneId.of("Asia/Shanghai")
    private fun ms(iso: String) = java.time.Instant.parse(iso).toEpochMilli()

    @Test fun jwtExpiry() {
        val token = b64("""{"alg":"none"}""") + "." + b64("""{"sub":"x","exp":1800000000}""") + ".sig"
        assertEquals(1_800_000_000_000L, RenewalStatus.jwtExpiry(token))
        assertNull(RenewalStatus.jwtExpiry("opaque-refresh-token")); assertNull(RenewalStatus.jwtExpiry("a.b")); assertNull(RenewalStatus.jwtExpiry(null))
        assertNull(RenewalStatus.jwtExpiry(b64("{}") + "." + b64("""{"sub":"x"}""") + ".sig"))
    }
    @Test fun reloginUsesEarlierLimit() {
        val issued = ms("2026-11-20T14:45:02Z")
        var status = RenewalStatus(refreshIssuedAt = issued)
        assertEquals(RenewalStatus.Limit.REFRESH_ESTIMATE, status.reloginLimit?.limit)
        assertEquals(issued + 180 * 86_400_000L, status.reloginBy)
        assertEquals(180, status.daysUntilRelogin(issued, shanghai))
        status = status.copy(deviceGrantExpiry = ms("2027-01-01T00:00:00Z"))
        assertEquals(RenewalStatus.Limit.DEVICE_GRANT, status.reloginLimit?.limit)
        status = status.copy(deviceGrantExpiry = ms("2028-01-01T00:00:00Z"))
        assertEquals(RenewalStatus.Limit.REFRESH_ESTIMATE, status.reloginLimit?.limit)
        assertNull(RenewalStatus().reloginLimit); assertNull(RenewalStatus().daysUntilRelogin(issued))
    }
    @Test fun nextRenewalText() {
        val now = ms("2026-11-20T14:00:00Z")
        assertEquals("下次访问云端时续期", RenewalText.nextRenewal(null, now))
        val soon = RenewalStatus(nextRenewalAt = now + (29.5 * 60_000).toLong())
        assertEquals("约 30 分钟后（22:29）", RenewalText.nextRenewal(soon, now, shanghai))
        assertEquals("30 分钟后", RenewalText.nextRenewalShort(soon, now))
        assertEquals("1 小时 5 分后", RenewalText.nextRenewalShort(RenewalStatus(nextRenewalAt = now + 65 * 60_000L), now))
        assertEquals("2 小时后", RenewalText.nextRenewalShort(RenewalStatus(nextRenewalAt = now + 120 * 60_000L), now))
        assertEquals("下次访问云端时续期", RenewalText.nextRenewal(RenewalStatus(nextRenewalAt = now - 10_000), now))
        assertEquals("访问云端时", RenewalText.nextRenewalShort(null, now))
        assertEquals("22:29 前用刷新令牌自动换新", RenewalText.nextRenewalNote(soon, shanghai))
        assertEquals("启动后首次访问云端时用刷新令牌换新", RenewalText.nextRenewalNote(null))
    }
    @Test fun reloginTexts() {
        assertEquals("通常 180 天", RenewalText.reloginValue(null)); assertEquals("179 天后", RenewalText.reloginValue(179))
        assertEquals("今天", RenewalText.reloginValue(0)); assertEquals("已到期", RenewalText.reloginValue(-3))
        assertEquals("自动续期 · 剩 179 天" to RenewalSeverity.OK, RenewalText.cardStatus(179))
        assertEquals("剩 10 天需重新登录" to RenewalSeverity.WARNING, RenewalText.cardStatus(10))
        assertEquals("需要重新登录" to RenewalSeverity.EXPIRED, RenewalText.cardStatus(0))
        assertEquals("华为账号 · 自动续期" to RenewalSeverity.OK, RenewalText.cardStatus(null))
        assertNull(RenewalText.tint(30)); assertEquals(RenewalSeverity.WARNING, RenewalText.tint(14)); assertEquals(RenewalSeverity.EXPIRED, RenewalText.tint(0))
        val issued = ms("2026-11-20T14:45:02Z")
        val st = RenewalStatus(refreshIssuedAt = issued)
        assertEquals("剩 180 天 · 约 2027/5/19", RenewalText.reloginLine(st, issued, shanghai))
        assertEquals("通常 180 天后", RenewalText.reloginLine(null, issued))
        assertEquals("需要重新登录", RenewalText.reloginLine(st, issued + 181 * 86_400_000L, shanghai))
        assertEquals("约 2027/5/19 · 按 180 天估算，改密码会提前失效", RenewalText.reloginNote(st, shanghai))
        assertEquals("2028/1/1 · 设备凭据到期", RenewalText.reloginNote(RenewalStatus(deviceGrantExpiry = ms("2028-01-01T00:00:00Z")), shanghai))
        assertEquals("改密码或撤销授权会提前失效", RenewalText.reloginNote(null))
    }
}
