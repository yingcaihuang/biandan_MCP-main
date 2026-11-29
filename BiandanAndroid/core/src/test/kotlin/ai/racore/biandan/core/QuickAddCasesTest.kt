package ai.racore.biandan.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Runs tools/quickadd-cases.json (hand-ported from QuickAddParsingTests / QuickAddTests). */
class QuickAddCasesTest {
    private fun time(s: String) = LocalTime.parse(s)

    @Test fun cases() {
        val text = javaClass.getResourceAsStream("/quickadd-cases.json")!!.readBytes().toString(Charsets.UTF_8)
        val root = Json.parseToJsonElement(text).jsonObject
        val today = LocalDate.parse(root["today"]!!.let { (it as JsonPrimitive).content })!!
        val cases = root["cases"]!!.jsonArray.map { it.jsonObject }
        for (c in cases) {
            val name = c.str("name")!!
            val lists = c["lists"]!!.jsonArray.map { it.jsonArray.strings().let { p -> ListRef(p[0], p[1]) } }
            val weekStart = (c["weekStart"] as JsonPrimitive).content.toInt()
            val d = QuickAddParser.parse(c.str("text")!!, today, weekStart, lists)
            val expect = c["expect"]!!.jsonObject
            for ((key, value) in expect) {
                val label = "$name [$key]"
                val isNull = value is JsonNull
                val s = (value as? JsonPrimitive)?.content
                when (key) {
                    "title" -> assertEquals(label, s, d.title)
                    "dateSet" -> assertEquals(label, value.let { (it as JsonPrimitive).boolean }, d.dateSet)
                    "date" -> assertEquals(label, if (isNull) null else LocalDate.parse(s), d.date)
                    "startTime" -> assertEquals(label, if (isNull) null else time(s!!), d.startTime)
                    "endTime" -> assertEquals(label, if (isNull) null else time(s!!), d.endTime)
                    "listId" -> assertEquals(label, s.takeUnless { isNull }, d.listId)
                    "important" -> assertEquals(label, if (isNull) null else (value as JsonPrimitive).boolean, d.important)
                    "urgent" -> assertEquals(label, if (isNull) null else (value as JsonPrimitive).boolean, d.urgent)
                    "habit" -> assertEquals(label, (value as JsonPrimitive).boolean, d.habit)
                    "repeatText" -> assertEquals(label, s, d.repeatText)
                    "repeatMode" -> assertEquals(label, s.takeUnless { isNull }, d.repeatRule?.mode?.modeName)
                    "repeatUnit" -> assertEquals(label, s, d.repeatRule?.unit?.modeName)
                    "repeatInterval" -> assertEquals(label, s!!.toInt(), d.repeatRule?.interval)
                    "repeatDates" -> assertEquals(label, value.jsonArray.strings(), d.repeatRule?.dates)
                    "repeatFilter" -> assertEquals(label, s, d.repeatRule?.dayFilter?.modeName)
                    "repeatDuration" -> assertEquals(label, s!!.toInt(), d.repeatRule?.durationDays)
                    else -> error("unknown expectation key $key in $name")
                }
            }
        }
        println("QUICKADD cases: ${cases.size}/${cases.size}")
    }
}
