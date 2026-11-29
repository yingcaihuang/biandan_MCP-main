package ai.racore.biandan.core

import java.math.BigInteger
import java.security.MessageDigest

/** Swift: Core/BusinessID.swift. */
object BusinessId {
    const val MAX_SAFE: Long = 9_007_199_254_740_991L
    private val pattern = Regex("^[1-9][0-9]{0,15}$")

    fun isValid(value: String): Boolean {
        if (!pattern.matches(value)) return false
        val n = value.toLongOrNull() ?: return false
        return n <= MAX_SAFE
    }

    /** Microsecond timestamp, as Python `time.time_ns() // 1000`. */
    fun generate(nowMillis: Long): String = (nowMillis * 1000).toString()

    /** 2^51 + (first 8 bytes of SHA-256("task:date") big-endian, unsigned) mod 2^51. */
    fun occurrenceId(taskId: String, startDate: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$taskId:$startDate".toByteArray(Charsets.UTF_8))
        val value = BigInteger(1, digest.copyOfRange(0, 8))
        val base = BigInteger.ONE.shiftLeft(51)
        return base.add(value.mod(base)).toString()
    }

    fun detachedTaskId(occurrenceId: String): String = occurrenceId(occurrenceId, "detached")
}
