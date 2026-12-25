package org.ayasequart.sunshower.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrimThumbnailsTest {
    @Test
    fun fineReusesCoarseTilesAndResumesOnlyUnfinishedWork() {
        val cache = TrimThumbnails<String>(4)
        val times = longArrayOf(10, 20, 30)
        cache.put(10, "first", exact = false)
        cache.put(20, "second", exact = true)
        val requests = mutableListOf<Pair<List<Long>, List<Long>>>()
        fun request(refine: Boolean) {
            cache.request(times, refine) { fast, exact ->
                requests.add(fast.toList() to exact.toList())
            }
        }
        request(true)
        assertEquals(listOf(30L) to listOf(10L, 30L), requests.single())
        cache.put(30, "third", exact = false)
        request(false)
        assertEquals(1, requests.size)
        cache.put(10, "first refined", exact = true)
        request(true)
        assertEquals(emptyList<Long>() to listOf(30L), requests.last())
        cache.put(30, "third refined", exact = true)
        request(true)
        assertEquals(2, requests.size)
    }

    @Test
    fun keepsRecentlyDisplayedTilesAndClearsBetweenVideos() {
        val cache = TrimThumbnails<String>(2)
        cache.put(1, "a", exact = true)
        cache.put(2, "b", exact = false)
        assertEquals("a", cache[1])
        cache.put(3, "c", exact = true)
        assertNull(cache[2])
        assertEquals("a", cache[1])
        cache.clear()
        assertNull(cache[1])
        assertNull(cache[3])
    }
}
