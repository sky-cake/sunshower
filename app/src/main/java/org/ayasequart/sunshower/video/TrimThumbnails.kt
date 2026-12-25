package org.ayasequart.sunshower.video

/** A small cache shared by the trim windows of one video. Times are absolute. */
internal class TrimThumbnails<T>(private val capacity: Int) {
    private class Tile<T>(val frame: T, val exact: Boolean)
    private val tiles = LinkedHashMap<Long, Tile<T>>(capacity, 0.75f, true)

    operator fun get(timeUs: Long): T? = tiles[timeUs]?.frame

    fun put(timeUs: Long, frame: T, exact: Boolean) {
        tiles[timeUs] = Tile(frame, exact)
        if (tiles.size > capacity) tiles.remove(tiles.keys.first())
    }

    fun clear() = tiles.clear()

    // Fill the whole strip with cheap keyframes first. Only refine close-up views
    // where multiple slots could otherwise show the same keyframe.
    fun request(times: LongArray, refine: Boolean, load: (LongArray, LongArray) -> Unit) {
        val missing = times.filter { tiles[it] == null }
        val approximate = if (refine) times.filter { tiles[it]?.exact != true } else emptyList()
        if (missing.isNotEmpty() || approximate.isNotEmpty()) {
            load(missing.toLongArray(), approximate.toLongArray())
        }
    }
}
