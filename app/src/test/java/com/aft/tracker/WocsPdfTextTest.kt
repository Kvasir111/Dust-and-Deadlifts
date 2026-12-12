package com.aft.tracker

import org.junit.Assert.*
import org.junit.Test

class WocsPdfTextTest {
    @Test fun `search finds case insensitive matches across PDF pages with correct offsets`() {
        val pages = listOf("", "Locker layout and LOCKER inspection", "Morning routine")
        val result = WocsPdfText.search(pages, " locker ")
        assertEquals(listOf(1, 1), result.hits.map { it.page })
        assertEquals(listOf(0, 18), result.hits.map { it.offset })
        result.hits.forEach { assertEquals("locker", pages[it.page].substring(it.offset, it.offset + it.length).lowercase()) }
        assertFalse(result.capped)
        assertTrue(WocsPdfText.search(pages, "missing").hits.isEmpty())
    }
    @Test fun `empty and oversized queries are ignored and result counts are bounded`() {
        assertTrue(WocsPdfText.search(listOf("x"), " ").hits.isEmpty())
        assertTrue(WocsPdfText.search(listOf("x"), "x".repeat(201)).hits.isEmpty())
        val result = WocsPdfText.search(listOf("match ".repeat(120)), "match")
        assertEquals(100, result.hits.size)
        assertTrue(result.capped)
        assertFalse(WocsPdfText.search(listOf("match ".repeat(100)), "match").capped)
    }
    @Test fun `native text tools are limited to Android fifteen and above`() {
        assertFalse(WocsPdfText.supported(26))
        assertFalse(WocsPdfText.supported(34))
        assertTrue(WocsPdfText.supported(35))
        assertTrue(WocsPdfText.supported(37))
    }
}
