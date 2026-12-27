package org.schabi.newpipe.local.playlist

/** All indices refer to the full playlist in display order, even while filtering. */
internal class PlaylistPlacement(size: Int, selected: Set<Int>) {
    private val moving: List<Int>
    val remaining: List<Int>

    init {
        val (picked, others) = (0 until size).partition(selected::contains)
        require(picked.isNotEmpty() && picked.size == selected.size)
        moving = picked
        remaining = others
    }

    // A group must fit in the list starting at the requested (one-based) position.
    fun offsetFor(position: String): Int? = position.trim().toIntOrNull()
        ?.takeIf { it in 1..remaining.size + 1 }?.minus(1)

    /** The insertion offset counts unselected tracks before the group. */
    fun order(offset: Int): List<Int> {
        require(offset in 0..remaining.size)
        return remaining.toMutableList().apply { addAll(offset, moving) }
    }

    companion object {
        /** Map each old slot to its new slot. Repeated stream IDs are distinct occurrences. */
        fun inverse(order: List<Int>): List<Int> {
            val inverse = MutableList(order.size) { 0 }
            order.forEachIndexed { index, old -> inverse[old] = index }
            return inverse
        }
    }
}
