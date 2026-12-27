package com.kormax.observemodedemo

import org.junit.Assert.assertEquals
import org.junit.Test

class FieldSessionsTest {
    private fun sessions(types: String): List<String> {
        val events = types.map { type ->
            PollingLoopEvent(
                timestamp = 0,
                type =
                    when (type) {
                        '+' -> PollingLoopEvent.ON
                        '-' -> PollingLoopEvent.OFF
                        else -> PollingLoopEvent.A
                    },
                data = byteArrayOf(),
                vendorSpecificGain = 0,
                delta = 0,
                at = 0,
            )
        }
        return splitIntoFieldSessions(events).map { session ->
            session.joinToString("") { event ->
                when (event.type) {
                    PollingLoopEvent.ON -> "+"
                    PollingLoopEvent.OFF -> "-"
                    else -> "a"
                }
            }
        }
    }

    @Test
    fun completeSessions() {
        assertEquals(listOf("+aa-", "+a-"), sessions("+aa-+a-"))
    }

    @Test
    fun noEvents() {
        assertEquals(emptyList<String>(), sessions(""))
    }

    @Test
    fun lostFieldOff() {
        assertEquals(listOf("+a", "+a-"), sessions("+a+a-"))
        assertEquals(listOf("+", "+a"), sessions("++a"))
    }

    @Test
    fun lostFieldOn() {
        assertEquals(listOf("+a-", "a-"), sessions("+a-a-"))
        assertEquals(listOf("+-", "-", "a"), sessions("+--a"))
    }

    @Test
    fun captureStartsOrEndsMidSession() {
        assertEquals(listOf("aa", "+aa"), sessions("aa+aa"))
        assertEquals(listOf("aa-", "+"), sessions("aa-+"))
    }
}
