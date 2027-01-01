package com.cacayue.car

import kotlin.random.Random

// 忽略列号与搭档编号，比较每条队列内的颜色、座位和先后次序。
fun Level.queueSet() = lanes.map { q -> q.map { it.color to it.seats } }.groupingBy { it }.eachCount()

fun Level.opening() = lanes.map { q ->
    q.size to q.take(visibleCars(q.size)).map { Triple(it.color,it.seats,it.partner) }
}

fun Choice.prefix():List<Int> {
    val cursor=IntArray(board.lanes.size)
    return moves.take(minOf(manual,14)).map { i ->
        val mate=board.lanes[i][cursor[i]++].partner
        if (mate!=null) cursor[mate]++
        minOf(i,mate ?: i)
    }
}

// 记录胜路中每手入场的车。只交换单车的目标列，双车保持左右顺序。
private fun Choice.dispatches():List<List<Car>> {
    val cursor=IntArray(board.lanes.size)
    return moves.map { i ->
        val car=board.lanes[i][cursor[i]++]
        val mate=car.partner
        if (mate==null) listOf(car) else listOf(car,board.lanes[mate][cursor[mate]++])
    }
}

fun List<Choice>.diversify(seed:Int):List<Choice> {
    val rng=Random(seed)
    val selected=mutableListOf(first())
    for (index in 1 until layoutFiles.size) {
        val base=this[index % size]
        val level=base.board
        val turns=base.dispatches()
        val singles=turns.indices.filter { i ->
            val c=turns[i].singleOrNull()
            c!=null && i<base.manual && (level.id!=1 || c.lane>=2)
        }
        val used=selected.map { it.moves.first() }
        val attempts=if (level.id==1) 40000 else 1500
        val choice=(1..attempts).firstNotNullOfOrNull { attempt ->
            val order=level.lanes.indices.toMutableList()
            if (level.id==1) order.subList(2,order.size).shuffle(rng) else order.shuffle(rng)
            val dest=order.indices.map { order.indexOf(it) }
            if (attempt<=250 && dest[base.moves.first()] in used && level.id!=1) return@firstNotNullOfOrNull null
            if (turns.any { pair -> pair.size==2 && pair.map { dest[it.lane] }.sorted().let { it[1]!=it[0]+1 } })
                return@firstNotNullOfOrNull null
            val path=base.moves.toMutableList()
            if (level.id==1) {
                // 保留教学两列，把其余列前段的车按原出场顺序重新分流。
                for (i in singles.take(rng.nextInt(5,18))) path[i]=rng.nextInt(2,5)
            } else {
                val a=singles.random(rng)
                val b=singles.random(rng)
                if (path[a]==path[b]) return@firstNotNullOfOrNull null
                path[a]=path[b].also { path[b]=path[a] }
            }
            val queues=order.map { mutableListOf<Car>() }
            for ((i,group) in turns.withIndex()) for (car in group) {
                val lane=dest[if (group.size==1) path[i] else car.lane]
                queues[lane].add(car.copy(lane=lane,index=queues[lane].size,partner=car.partner?.let { dest[it] }))
            }
            val board=level.copy(lanes=queues)
            val moves=path.map { dest[it] }
            if (board.colorViolation()!=null || queues.any { it.size<4 }) return@firstNotNullOfOrNull null
            if (selected.any { it.board.opening()==board.opening() || it.board.queueSet()==board.queueSet() })
                return@firstNotNullOfOrNull null
            if (!board.canReplay(moves)) return@firstNotNullOfOrNull null
            val candidate=board.quality(moves) ?: return@firstNotNullOfOrNull null
            if (selected.any { it.prefix()==candidate.prefix() }) return@firstNotNullOfOrNull null
            if (board.qualify(2000,moves)==null) return@firstNotNullOfOrNull null
            candidate
        }
        selected+=requireNotNull(choice) { "关${level.id} 布局$index 无合格变局" }
    }
    return selected
}
