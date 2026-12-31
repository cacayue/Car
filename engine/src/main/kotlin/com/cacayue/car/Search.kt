package com.cacayue.car

val requiredSlots = List(10) { 5 }

sealed interface Search {
    data class Win(val moves: List<Int>): Search
    data object Impossible: Search
    data object Unknown: Search
}

// A search is local to one board. Empty bay numbers and absolute arrival times
// never break ties: matching uses relative arrival order only.
private data class Position(
    val cells: List<Int>,
    val lengths: List<Int>,
    val waiting: List<Pair<Int, Int>>
)

fun State.solve(budget: Int): Search {
    val dead = hashSetOf<Position>()
    var remaining = budget
    fun visit(s: State): Search {
        if (s.result == Result.WIN) return Search.Win(emptyList())
        if (s.result == Result.JAM) return Search.Impossible
        val key = Position(s.cells, s.lanes.map { it.size },
            s.parked.filterNotNull().sortedBy { it.order }.map { it.color to it.seats })
        if (key in dead) return Search.Impossible
        if (remaining-- <= 0) return Search.Unknown
        val choices = s.actions.map { it to s.step(it)!!.next }
            .sortedBy { (_, child) -> child.parked.count { it != null } }
        for ((lane, child) in choices) {
            when (val solution = visit(child)) {
                is Search.Win -> return Search.Win(listOf(lane) + solution.moves)
                Search.Unknown -> return Search.Unknown
                Search.Impossible -> continue
            }
        }
        dead += key
        return Search.Impossible
    }
    return visit(this)
}
