package com.cacayue.car

data class Car(val lane:Int, val index:Int, val color:Int, val seats:Int, val order:Int = 0, val partner:Int? = null)
data class Level(val id:Int, val width:Int, val height:Int, val slots:Int, val colors:List<String>,
                 val cells:List<Int>, val lanes:List<List<Car>>) {
    val total = cells.count { it >= 0 }
    fun start() = State(this, cells, lanes, List(slots){ null }, 0)
}
enum class Result { PLAY, WIN, JAM }
data class State(val level:Level, val cells:List<Int>, val lanes:List<List<Car>>,
                 val parked:List<Car?>, val steps:Int) {
    private val free = parked.count { it == null }
    val actions = lanes.indices.filter { i ->
        val head = lanes[i].firstOrNull() ?: return@filter false
        val other = head.partner
        if (other == null) free > 0 else free >= 2 && lanes[other].firstOrNull()?.partner == i
    }
    val result = when {
        actions.isNotEmpty() -> Result.PLAY
        cells.all { it < 0 } && parked.all { it == null } && lanes.all { it.isEmpty() } -> Result.WIN
        else -> Result.JAM
    }
}
sealed interface Event {
    data class Enter(val slot:Int,val car:Car):Event
    data class Pick(val slot:Int,val car:Car,val cell:Int):Event
    data class Leave(val slot:Int,val car:Car):Event
    data class End(val result:Result):Event
}
data class Turn(val next:State,val events:List<Event>)

// 从边缘入队等价于在矩阵外补一圈；只有空格继续传播。
private fun exposed(cells:List<Int>, w:Int):BooleanArray {
    val seen = BooleanArray(cells.size)
    val queue = ArrayDeque<Int>()
    fun visit(i:Int) {
        if (seen[i]) return
        seen[i] = true
        if (cells[i] < 0) queue.addLast(i)
    }
    for (i in cells.indices)
        if (i < w || i >= cells.size-w || i%w == 0 || i%w == w-1) visit(i)
    while (queue.isNotEmpty()) {
        val i = queue.removeFirst()
        if (i >= w) visit(i-w)
        if (i+w < cells.size) visit(i+w)
        if (i%w > 0) visit(i-1)
        if (i%w < w-1) visit(i+1)
    }
    return seen
}

fun State.exposedColors():Set<Int> {
    val open=exposed(cells,level.width)
    return cells.indices.filter { open[it] && cells[it]>=0 }.map { cells[it] }.toSet()
}

fun visibleCars(size:Int) = (size-3).coerceIn(1,5)

fun State.step(lane:Int):Turn? {
    if (lane !in actions) return null
    val grid = cells.toMutableList()
    val queues = lanes.toMutableList()
    val bays = parked.toMutableList()
    val events = mutableListOf<Event>()
    val partner = queues[lane].first().partner ?: lane
    for (i in minOf(lane,partner)..maxOf(lane,partner)) {
        val slot = bays.indexOf(null)
        val head = queues[i].first().copy(order = steps*2+events.size+1)
        queues[i] = queues[i].drop(1)
        bays[slot] = head
        events += Event.Enter(slot,head)
    }
    while (true) {
        val open = exposed(grid,level.width)
        val first = IntArray(level.colors.size) { -1 }
        for (i in grid.indices.reversed()) if (open[i] && grid[i]>=0) first[grid[i]] = i
        val pos = bays.indices.filter { bays[it]?.let { c -> c.seats>0 && first[c.color]>=0 } == true }
            .minByOrNull { bays[it]!!.order } ?: break
        val car = bays[pos]!!
        val cell = first[car.color]
        grid[cell] = -1
        val after = car.copy(seats = car.seats-1)
        events += Event.Pick(pos,after,cell)
        bays[pos] = after
        if (after.seats > 0) continue
        if (after.partner != null) {
            val mate = bays.indexOfFirst { it?.lane == after.partner && it.partner == after.lane }
            val other = bays[mate]!!
            if (other.seats > 0) continue
            events += Event.Leave(mate,other)
            bays[mate] = null
        }
        events += Event.Leave(pos,after)
        bays[pos] = null
    }
    val next = State(level,grid,queues,bays,steps+1)
    if (next.result != Result.PLAY) events += Event.End(next.result)
    return Turn(next,events)
}

fun Level.replay(moves:List<Int>) = moves.fold(start()) { state,lane ->
    requireNotNull(state.step(lane)) { "第 ${state.steps+1} 步车道不存在、已空或本局已结束" }.next
}
