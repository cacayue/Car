package car

import com.cacayue.car.*

private class DispatchPlan(val s: Spec, reversal: Boolean) {
    val fork = s.mechanism == "M05"
    val linked = s.linked && !fixed(s.id)
    val twin = s.mechanism == "M08"
    val relay = s.mechanism in listOf("M07", "M11")
    val gate = if (relay || fork) 1 else 4
    val route = Stream(s,33)
    val main = 1 + route.draw(if (linked) 2 else 3)
    val others = route.mix((0..4).filter { it != main && (!linked || it != main+1) })
    private val branch = Stream(s, 54)
    private val splitRelay = relay && linked && !reversal && branch.draw(5) != 0
    private val relief = main+1
    val transfer = others.first()
    val depth = s.variation()?.number("depth") ?: if (fork) 3 else 1 + route.draw(3)
    val waiting = route.mix(listOf(5,6,3))


    fun open(board: Layout) = with(board) {
        val lane = main
        val colors = when {
            fork -> waiting
            twin -> listOf(3, 3, 5, 6)
            else -> waiting + if (relay) 4 else waiting.first { it != 3 }
        }
        var i = 0
        while (i < colors.size) {
            if (linked && !relay && i == 0) {
                add(lane, colors[0], 4, lane+1)
                add(lane+1, colors[1], if (twin) 7 else 4, lane)
                i += 2
            } else {
                add(lane, colors[i], if (twin && i == 1) 7 else 4)
                i++
            }
            if (i == depth || (i == 2 && depth == 1 && linked && !relay)) add(lane, 0, if (fork) 12 else 4 + route.draw(3))
        }
        if (!fork) add(lane, gate, if (relay) 4 else 8)

        if (fork) add(transfer,4,4)
        if (relay) {
            add(main,5,4,if (linked) main+1 else null)
            if (linked) add(main+1, 0, 12, main) else add(main,0,12)
        }
    }

    fun connect(board: Layout, release: Int): Boolean = with(board) {
        // 外沿车分散至两路；先压住支路，绿车腾位后才可切换。
        val rimCars = if (relay || fork) 2 else 3
        val switch = minOf(release,rimCars)
        for (i in 0..rimCars) {
            if (i == switch && !fork) {
                add(transfer,6,4)
            }
            if (i < rimCars) {
                val lane = when {
                    splitRelay && branch.draw(2) == 0 -> relief
                    i >= switch && !fork && route.draw(2)==0 -> transfer
                    else -> main
                }
                add(lane,0,12)
            }
        }
        val rim = split(0, if (fork) 8 else 5)
        val yellow = ArrayDeque(split(1, 5))
        val pink = ArrayDeque(split(2, 5))
        val quota = minOf(6, pink.size - if (fork) 2 else 0, yellow.size - (rim.size+2)/3)
        if (quota < 1) return false
        if (fork) repeat(2) { add(transfer,2,pink.removeFirst()) }
        var pairs = 0
        fun feed() {
            add(transfer,1,yellow.removeFirst())
            add(transfer,2,pink.removeFirst())
            pairs++
        }
        for ((i,seats) in rim.withIndex()) {
            if (i % 3 == 0) add(main,1,yellow.removeFirst())
            add(main,0,seats)
            if (i % 2 == 0 && pairs < quota) feed()
        }
        while (pairs < quota) feed()
        add(main,5,4)
        // 两列交错接力，尾段不能把同色余量全部堆在同一列。
        var index = 0
        while (pink.isNotEmpty() || yellow.isNotEmpty()) {
            val first = if (index % 2 == 0) transfer else main
            val other = if (first == main) transfer else main
            if (pink.isNotEmpty()) add(first, 2, pink.removeFirst())
            if (yellow.isNotEmpty()) add(other, 1, yellow.removeFirst())
            index++
        }

        val tails = route.mix((3..6).flatMap { c -> split(c).map { c to it } })
            .sortedBy { if (it.first == gate) 1 else 0 }
        val lanes = others.filter { it != transfer } + main + if (linked) listOf(main+1) else emptyList()
        for ((color, seats) in tails) {
            val lane = if (s.windowColor != null && color == gate) main else lanes.filter { queues[it].lastOrNull()?.color != color && (color != gate || queues[it].any { car -> car.partner == null }) }
                .minByOrNull { queues[it].size } ?: lanes.minBy { queues[it].size }
            add(lane, color, seats)
        }
        true
    }
}

fun construct(s: Spec, reversal: Boolean = false): Draft? {
    if (skeleton(s) == "HOUSE") return fixedAsset(s)
    val plan = DispatchPlan(s,reversal)
    val board = Layout(s,18,listOf("深蓝","黄","粉","叶绿","米白","紫","蓝"))
    if (!paintRegions(board)) return null
    val variation = Stream(s,52)
    val release = if (reversal || plan.fork || plan.relay || variation.draw(4)==0) 3 else variation.draw(3)
    if (s.windowColor != null) {
        val first = requireNotNull(s.windowColor)
        for (x in 7..10) {
            board.paint(x,3,first)
            board.paint(x,4,3-first)
        }
    } else if (release < 3) {
        // 先抹去原窗，再按计划把四个紫格移至更早可达的通道。
        for (x in 6..11) if (board.grid[5*18+x] == 5) board.paint(x,5, if (x < 9) 1 else 2)
        for (x in 7..10) board.paint(x,3,5)
    }
    if (reversal) {
        val x = if (s.attempt % 2 == 0) 3 else 11
        for (j in x until x+4) board.paint(j,8,6)
    }
    plan.open(board)
    if (s.windowColor != null) {
        val index = board.moves.size
        board.add(plan.main,1,4)
        board.add(plan.transfer,2,4)
        if (!plan.connect(board,3)) return null
        return board.finishWindows(index)
    }
    if (!plan.connect(board,release)) return null
    if (!reversal) board.interleave(variation)
    return board.finish()?.let(::arrangeCapacity)
}

// 不改变车列依赖。只有两种次序都合法且收格和候车完全等效时才可交换。
private fun Layout.interleave(stream: Stream) {
    val level = Level(s.id,size,size,5,palette,grid,queues)
    var state = level.start()
    for (i in 0 until minOf(moves.lastIndex,12)) {
        val current = moves[i]
        val n = (i+1..minOf(moves.lastIndex,i+4)).firstOrNull { moves[it] != current }
        if (n != null && stream.draw(2) == 0) {
            val segment = moves.subList(i,n+1)
            val other = segment.last()
            fun follow(path: List<Int>): State? {
                var at = state
                for (lane in path) at = at.step(lane)?.next ?: return null
                return at
            }
            val old = follow(segment)
            val changed = follow(listOf(other) + segment.dropLast(1))
            if (old != null && old == changed) {
                segment.removeAt(segment.lastIndex)
                segment.add(0,other)
            }
        }
        state = state.step(moves[i])?.next ?: return
    }
}
