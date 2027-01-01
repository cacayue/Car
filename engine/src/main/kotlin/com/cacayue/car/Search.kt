package com.cacayue.car

val requiredSlots = List(levelCount) { 5 }

sealed interface Search {
    data class Win(val moves: List<Int>): Search
    data object Impossible: Search
    data object Unknown: Search
}

// A search is local to one board. Empty bay numbers and absolute arrival times
// never break ties: matching uses relative arrival order only.
data class Position(
    val cells: List<Int>,
    val lengths: List<Int>,
    val waiting: List<Triple<Int, Int, Boolean>>
)

fun State.position() = Position(cells, lanes.map { it.size },
    parked.filterNotNull().sortedBy { it.order }.map { Triple(it.color,it.seats,it.partner!=null) })

fun State.solve(budget: Int): Search {
    val dead = hashSetOf<Position>()
    var remaining = budget
    fun visit(s: State): Search {
        if (s.result == Result.WIN) return Search.Win(emptyList())
        if (s.result == Result.JAM) return Search.Impossible
        val key = s.position()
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

// 手机和生产员都以同一预算、同一稳定局面判断手动操作的终点。
fun State.autoFinish():Search.Win? {
    if (result!=Result.PLAY || cells.asSequence().filter { it>=0 }.distinct().take(3).count()>2) return null
    return solve(2000) as? Search.Win
}
