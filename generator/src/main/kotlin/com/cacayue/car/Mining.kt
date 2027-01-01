package com.cacayue.car

import kotlin.random.Random
import kotlin.math.abs

// 保留花的剪影。四邻域逐层剥离，双瓣共用外沿，内部两色各占半个花心。
private fun Level.petals():List<Int> {
    if (id==1) return cells.mapIndexed { i,c -> if (i/width==17 && c==1) 3 else c }
    val inside = cells.indices.filter { cells[it]>=0 }.toMutableSet()
    val grid = MutableList(cells.size) { -1 }
    var depth = 0
    while (inside.size>(if (id==3) 40 else 36)) {
        val layer = inside.filter { i ->
            i%width==0 || i%width==width-1 || i-1 !in inside || i+1 !in inside ||
                i-width !in inside || i+width !in inside
        }
        if (inside.size-layer.size<16) break
        for (i in layer) {
            val x = 2*(i%width)-width+1
            val y = 2*(i/width)-height+1
            val petal = if (id%2==0) x*y>0 else abs(x)>abs(y)
            grid[i] = when {
                depth==0 -> 0
                id in 3..4 -> depth
                depth%3==0 && id>=5 -> 0
                petal.xor(depth%2==0) -> 1
                else -> 2
            }
        }
        inside.removeAll(layer.toSet())
        depth++
    }
    for (i in inside) grid[i] = if ((i%width<width/2).xor(id%2==0)) 3 else 4
    return grid
}

private fun split(total:Int,rng:Random):List<Int> {
    var n = total
    return buildList {
        while (n>0) {
            val seats = if (n<8) n else rng.nextInt(4,minOf(9,n-4)+1)
            add(seats)
            n -= seats
        }
    }
}

fun Level.mine(seed:Int):Level? {
    val rng = Random(seed)
    val grid = petals()
    val supply = (if(id==1) colors.indices else 0..4).map { c ->
        val n = grid.count { it==c }
        val fixed = when {
            id>=7 && c>=3 -> listOf(4,4)
            id==3 && c==2 -> listOf(10,10)
            id in 3..4 && c<=1 -> List(n/4) { 4 }
            id in 3..4 && c>=3 -> listOf(4,4,5,n-13)
            id==1 -> when(c) {
                1 -> listOf(6,9,7)
                2 -> List(5) { 4 }
                3 -> List(n/12-1) { 12 }
                4 -> listOf(8,8)
                5 -> List(9) { 4 }
                6 -> listOf(8)
                else -> emptyList()
            }
            else -> emptyList()
        }
        val rest = n-fixed.sum()
        if (rest<0 || rest in 1..3) return null
        (fixed+split(rest,rng)).mapIndexed { i,seats -> Car(c,i,c,seats) }
    }
    val gate = when(id) { 1 -> 0; 3,4 -> 1; 10 -> 2; else -> rng.nextInt(1,4) }
    val columns = List(5) { mutableListOf<Car>() }
    fun assemble() = copy(cells=grid,lanes=columns.mapIndexed { i,q ->
        q.mapIndexed { j,car -> car.copy(lane=i,index=j) }
    })
    // 用按颜色分组的库存模拟出车，再按原相对顺序分配到五列。
    var s = copy(cells=grid,lanes=supply).start()
    fun dispatch(color:Int,lane:Int) {
        columns[lane] += s.lanes[color].first()
        s = s.step(color)!!.next
    }
    val prefix = if (id==1) listOf(1,6,4,1,4,0) else listOf(3,4,3,4).shuffled(rng)+0
    for (color in prefix) dispatch(color,gate)
    if (id==1) {
        // 屋檐先于墙面。右侧分路穿过屋顶后才能接到第一辆黄车。
        columns[1] += s.lanes[5].first()
        columns[1] += s.lanes[1].first()
        columns[0] += s.lanes[1].last()
        // 用白色窗格分隔屋顶车，黄车只穿插在后段，保留开局的车位压力。
        val roof = s.lanes[5].drop(1).shuffled(rng)
        val windows = s.lanes[2].shuffled(rng)
        if (windows.size < 4) return null
        for (i in 0..2) {
            columns[i+2] += roof.slice(3*i..3*i+2)
            columns[i+2].add(i,windows[i])
        }
        columns[2].add(3,windows[3])
        val rest = (roof.drop(9)+windows.drop(4)+s.lanes[0]+s.lanes[6]).shuffled(rng)
        for ((i,car) in rest.withIndex()) columns[2+i%3] += car
        val yellow = s.lanes[3].toMutableList()
        val gaps = columns.flatMapIndexed { i,q ->
            val first = when(i) { 0 -> 6; 1 -> 2; else -> 4 }
            (first..q.size).map { i to it }
        }.shuffled(rng).take((yellow.size+1)/2).sortedByDescending { it.second }
        for ((i,j) in gaps) repeat(minOf(2,yellow.size)) { columns[i].add(j,yellow.removeFirst()) }
        if (yellow.isNotEmpty()) return null
        return assemble()
    }
    if (id in 3..4) {
        val second = 3
        // 两个入口分别占四位，混走则无法触及任一深蓝车。
        columns[second] += (s.lanes[3].take(2)+s.lanes[4].take(2)).shuffled(rng)
        val spare = if (id==3) 2 else rng.nextInt(3,6)
        columns[second] += s.lanes[0].takeLast(spare)
        columns[gate] += s.lanes[0].dropLast(spare)
        val branches = if (id==3) listOf(0,gate) else listOf(0,2,4)
        for ((i,car) in s.lanes[1].withIndex()) columns[branches[i%branches.size]] += car
        columns[0] += s.lanes[2].dropLast(2)
        columns[2] += s.lanes[2].last()
        columns[4] += s.lanes[2][s.lanes[2].lastIndex-1]
        return assemble()
    }
    // 后段留一列等待花心暴露，不让所有队首都能立即满载。
    val reserve = if (id>=7) (gate+2)%5 else -1
    var previous = gate
    while (s.result==Result.PLAY) {
        val order = s.actions.shuffled(rng)
        val options = order.asSequence().map { it to s.step(it)!!.next }
            .firstOrNull { it.second.result!=Result.JAM } ?: return null
        val (color,next) = options
        val available = columns.indices.filter { i ->
            val size = columns[i].size
            when {
                i==reserve && size==0 -> color>=3
                color==0 -> size >= (if (id==10) 5 else 4)
                else -> true
            }
        }
        if (available.isEmpty()) return null
        val lane = if (color>=3 && reserve in available) reserve else available.shuffled(rng).minBy { columns[it].size + if (it==previous) 2 else 0 }
        columns[lane] += s.lanes[color].first()
        s = next
        previous = lane
    }
    if (s.result!=Result.WIN || columns.any { it.isEmpty() }) return null
    // 在已知胜路上将后半段外圈车转交给已开通的侧路，不改变出车顺序。
    if (id>=5) {
        val draft = assemble()
        val route = (draft.start().solve(2000) as? Search.Win)?.moves ?: return null
        val used = IntArray(columns.size)
        val next = List(columns.size) { mutableListOf<Car>() }
        for (lane in route) {
            val car = columns[lane][used[lane]++]
            val sides = columns.indices.filter { it!=gate && it!=reserve && next[it].size >= (if (id==10) 5 else 4) }
            val dest = if (lane==gate && car.color==0 && sides.isNotEmpty())
                sides.minBy { next[it].size } else lane
            next[dest] += car
        }
        for (i in columns.indices) {
            columns[i].clear()
            columns[i] += next[i]
        }
    }
    return assemble()
}

// 将整车容量对应的外沿分成紫、蓝两组，保留内部开层顺序。
fun Level.weave(seed:Int):Level? {
    val rng = Random(seed)
    val queues = lanes.map { it.toMutableList() }
    val gate = queues.indexOfFirst { it.getOrNull(4)?.color==0 && it.take(4).all { c -> c.color>=3 } }
    if (gate < 0) return null
    val rim = cells.indices.filter { i -> cells[i]==0 &&
        listOf(i-1,i+1,i-width,i+width).any { (cells.getOrNull(it) ?: -1)<0 } }
        .let { if (id==10) it else it.shuffled(rng) }
    val grid = cells.toMutableList()
    var used = 0
    val q = queues[gate]
    for (j in 4 until q.size step 2) {
        val car = q[j]
        if (car.color!=0 || used+car.seats>rim.size-4) break
        val color = 5+(j/2+seed)%2
        repeat(car.seats) { grid[rim[used++]]=color }
        q[j] = car.copy(color=color)
        if (id>=6) break
    }
    // 双入口保留前四辆，交替点击五次仍应堵车。
    if (id==2 || id==5) q.add((id+seed)%4,q.removeAt(4))
    for ((i,column) in queues.withIndex()) {
        if (column.size<2 || column.any { it.color!=column.first().color }) continue
        val donor = queues.indices.filter { it!=i && it!=gate && queues[it].size>=2 && queues[it].last().color!=column.first().color }.randomOrNull(rng) ?: return null
        column.add(queues[donor].removeLast())
    }
    val level = copy(cells=grid,lanes=queues.mapIndexed { i,col -> col.mapIndexed { j,c -> c.copy(lane=i,index=j) } })
    return level.takeIf { it.varied() }
}

fun Level.varied():Boolean = lanes.none { q -> q.size>=2 && q.all { it.color==q.first().color } } &&
    (0 until lanes.minOf { it.size }).none { j -> lanes.all { it[j].color==lanes.first()[j].color } }

// 首选拆分大车，再从长列尾部调车，保留教学队首与双入口。
fun Level.balance(seed:Int):Level? {
    if (lanes.all { it.size>=4 }) return this
    val rng = Random(seed)
    val qs = lanes.map { it.toMutableList() }
    for (q in qs) while (q.size<4) {
        val j = q.indexOfLast { it.seats>=8 }
        if (j>=0) {
            val car = q[j]
            q[j] = car.copy(seats=car.seats-4)
            q.add(j+1,car.copy(seats=4))
        } else {
            val spare = qs.flatten().filter { it.seats>=8 && it.color!=q.last().color }.randomOrNull(rng)
            if (spare!=null) {
                val source = qs[spare.lane]
                source[source.indexOf(spare)] = spare.copy(seats=spare.seats-4)
                q += spare.copy(seats=4)
                continue
            }
            val donor = qs.filter { it.size>4 }.randomOrNull(rng) ?: return null
            q += donor.removeLast()
        }
    }
    return copy(lanes=qs.mapIndexed { i,q -> q.mapIndexed { j,c -> c.copy(lane=i,index=j) } }).takeIf { it.varied() }
}
