package ai.racore.biandan.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Swift: BiandanMac/Tests/BiandanMacTests/GoldenTests.swift. One class per fixture key. */

class GoldenOccurrenceIdsTest {
    @Test fun occurrenceIds() {
        val cases = GoldenFixture.cases("occurrence_ids")
        for (c in cases) {
            val task = c.str("task_id")!!
            val start = c.str("start")!!
            assertEquals("$task:$start", c.str("id"), BusinessId.occurrenceId(task, start))
        }
        println("GOLDEN occurrence_ids: ${cases.size}/${cases.size}")
    }
}

class GoldenContentDecodeTest {
    @Test fun contentDecode() {
        val cases = GoldenFixture.cases("content_decode")
        for (c in cases) {
            val raw = c.str("raw")!!
            val d = TaskContent.decode(raw)
            assertEquals(raw, c.str("remark"), d.remark)
            assertEquals(raw, c.arr("subtasks")?.strings() ?: emptyList<String>(), d.subtasks)
            assertEquals(raw, c.arr("attachments")?.strings() ?: emptyList<String>(), d.attachments)
        }
        println("GOLDEN content_decode: ${cases.size}/${cases.size}")
    }
}

class GoldenContentEncodeTest {
    @Test fun contentEncode() {
        val cases = GoldenFixture.cases("content_encode")
        for (c in cases) {
            val content = TaskContent(c.str("remark")!!, c.arr("subtasks")!!.strings(), c.arr("attachments")!!.strings())
            assertEquals(c.str("js"), content.encoded())
            assertEquals(content, TaskContent.decode(c.str("python")!!))
            assertEquals(content, TaskContent.decode(content.encoded()))
        }
        println("GOLDEN content_encode: ${cases.size}/${cases.size}")
    }
}

class GoldenRulesTest {
    private fun rule(d: JsonObject): RepeatRule {
        val mode = LoopSet.entries.firstOrNull { it != LoopSet.NONE && it.modeName == d.str("mode") } ?: LoopSet.NONE
        val unit = d.str("unit")?.let { n -> LoopUnitKind.entries.firstOrNull { it.modeName == n } }
        val filter = d.str("day_filter")?.let { n -> DayFilter.entries.firstOrNull { it.modeName == n } }
        return RepeatRule(mode, unit, d.int("interval"), d.arr("dates")?.strings(), filter, d.int("duration_days"))
    }

    @Test fun ruleEncoding() {
        val cases = GoldenFixture.cases("rules")
        for (c in cases) {
            val input = c["rule"]!!.jsonObject
            val expected = c["encoded"] as? JsonObject
            if (expected != null) {
                val e = rule(input).encode()
                assertEquals("$input", expected.int("loopSet"), e.loopSet)
                assertEquals("$input", expected.int("loopUnit"), e.loopUnit)
                assertEquals("$input", expected.int("loopBaseNumber"), e.loopBaseNumber)
                assertEquals("$input", expected.string("loopDate"), e.loopDate)
                assertEquals("$input", expected.int("duration"), e.duration)
            } else {
                try { rule(input).encode(); fail("expected error for $input") } catch (_: RecurrenceError) { }
            }
        }
        println("GOLDEN rules: ${cases.size}/${cases.size}")
    }
}

class GoldenRecurrenceTest {
    @Test fun recurrenceWindows() {
        val cases = GoldenFixture.cases("recurrence")
        for (c in cases) {
            val name = c.str("name")!!
            val input = RecurrenceInput(TaskDef(RawRecord(RecordKind.TASK, "golden", 1, c["row"]!!.jsonObject)))
            val fromDate = c.str("from_date")?.let { LocalDate.parse(it) }
            val weekStart = c.int("week_start") ?: 0
            val makeup = (c["china_makeup"] as? JsonPrimitive)?.content == "true"
            val allowEmpty = (c["allow_empty"] as? JsonPrimitive)?.content == "true"
            val run = { Recurrence.windows(input, weekStart, makeup, fromDate, allowEmpty) }
            val expected = c["windows"] as? JsonArray
            if (expected != null) {
                val actual = run().map { listOf(it.start.iso, it.end.iso, it.validStartTime, it.validEndTime) }
                val want = expected.map { w -> listOf("startTime", "endTime", "validStartTime", "validEndTime").map { w.jsonObject.str(it) ?: "" } }
                assertEquals("$name count", want.size, actual.size)
                assertEquals(name, want, actual)
            } else {
                try { run(); fail("expected error for $name") } catch (_: RecurrenceError) { }
            }
        }
        println("GOLDEN recurrence: ${cases.size}/${cases.size}")
    }
}

class GoldenProgressTest {
    @Test fun occurrenceProgress() {
        val cases = GoldenFixture.cases("progress")
        for (c in cases) {
            val unit = c.int("unitTimeNumber")!!
            val count = c.int("completedCount")!!
            val finish = c.int("isFinish")!!
            val attrs = JsonObject(mapOf(
                "id2" to JsonPrimitive(1), "id1" to JsonPrimitive(1), "completedCount" to JsonPrimitive(count),
                "isFinish" to JsonPrimitive(finish), "recentFinishedTime" to JsonPrimitive("2026-11-20 10:00:00"),
            ))
            val o = Occurrence(RawRecord(RecordKind.SHOW_TASK, "o", 1, attrs))
            val p = o.progress(TaskGoal.fromUnitTimeNumber(unit))
            val label = "unit=$unit count=$count"
            assertEquals(label, c.int("completed_count"), p.completedCount)
            assertEquals(label, c.int("target_count"), p.targetCount)
            assertEquals(label, c.arr("completed_subtask_indices")!!.map { (it as JsonPrimitive).content.toInt() }, p.completedSubtaskIndices)
            assertEquals(label, c.str("status"), o.status.wire)
        }
        println("GOLDEN progress: ${cases.size}/${cases.size}")
    }
}

class GoldenFormTest {
    @Test fun formEncoding() {
        val cases = GoldenFixture.cases("form")
        for (c in cases) {
            val pairs = c.arr("pairs")!!.map { it.jsonArray.strings().let { p -> p[0] to p[1] } }
            assertEquals(c.str("encoded"), FormEncoding.encode(pairs))
        }
        println("GOLDEN form: ${cases.size}/${cases.size}")
    }
}

class GoldenPkceTest {
    @Test fun pkceChallenge() {
        val cases = GoldenFixture.cases("pkce")
        for (c in cases) assertEquals(c.str("challenge"), Pkce.challenge(c.str("verifier")!!))
        println("GOLDEN pkce: ${cases.size}/${cases.size}")
    }
}

/**
 * `source` is provenance metadata (name of the Python reference zip the fixture was generated from).
 * The Swift GoldenTests do not assert on it either; here we only check it exists and that no unexpected key is untested.
 */
class GoldenSourceTest {
    @Test fun sourceIsProvenanceAndAllKeysCovered() {
        val source = GoldenFixture.raw("source") as JsonPrimitive
        assertTrue(source.isString && source.content.isNotEmpty())
        val covered = setOf("content_decode", "content_encode", "form", "occurrence_ids", "pkce", "progress", "recurrence", "rules", "source")
        assertEquals(covered, GoldenFixture.keys)
        println("GOLDEN source: provenance only (${source.content})")
    }
}

private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intValue()
private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
