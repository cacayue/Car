package com.cacayue.car

import kotlin.random.Random

val Level.supportsPairs get() = id==2 || id>=5

data class Choice(val board:Level,val moves:List<Int>,val score:Int,val first:Int,val manual:Int,val report:String)

private fun Level.rebuild(q:List<List<Car>>,grid:List<Int> = cells) =
    copy(cells=grid,lanes=q.mapIndexed { i,row -> row.mapIndexed { j,c -> c.copy(lane=i,index=j) } })

// 按完整回放划分每辆车的色块，重新编色仍逐色守恒。
private fun Level.pickGroups(moves:List<Int>):Map<Pair<Int,Int>,List<Int>> {
    var state=start()
    return moves.flatMap {
        val turn=state.step(it)!!
        state=turn.next
        turn.events.filterIsInstance<Event.Pick>()
    }.groupBy({it.car.lane to it.car.index},{it.cell})
}

private fun Level.arrange(groups:Map<Pair<Int,Int>,List<Int>>,n:Int,rng:Random,order:MutableList<Int>):Level {
    val grid=cells.toMutableList()
    val q=lanes.map { it.toMutableList() }
    val spare=(5..8).filter { it !in cells }
    for (row in q) {
        for (j in 3..row.lastIndex) {
            val car=row[j]
            if ((j-3 until j).any { row[it].color!=car.color }) continue
            val k=j-rng.nextInt(1,3)
            val old=row[k]
            val color=spare[old.color%spare.size]
            row[k]=old.copy(color=color)
            for (cell in groups.getValue(old.lane to old.index)) grid[cell]=color
        }
    }
    if (id in 3..4) {
        if (q[1][0].color==q[3][0].color) q[3].add(0,q[3].removeAt(q[3].indexOfFirst { it.color!=q[1][0].color }))
    } else {
        val gate=q.first { row -> row.take(5).any { it.color in 5..6 } }
        if (id>=6) {
            val color=gate[4].color
            // 花冠上方增加四格与同容量短车，原来的开层车保留在后方。
            val crown=grid.indices.filter { it<width && grid[it]<0 }.sortedBy { kotlin.math.abs(2*it-width+1) }.take(4)
            require(crown.size==4)
            crown.forEach { grid[it]=color }
            gate.add(n%4,Car(0,0,color,4))
        } else {
            val bonus=gate.removeAt(gate.indexOfFirst { it.color in 5..6 })
            gate.add(n%4,bonus)
        }
        if (n%3==2) gate.subList(0, minOf(n%4,3)).shuffle(rng)
        if (id==5 && gate[0].color==3) {
            val white=gate.indexOfFirst { it.color==4 }
            gate[white]=gate[0].also { gate[0]=gate[white] }
        }
    }
    if (n>=4 && supportsPairs) order.shuffle(rng)
    return rebuild(order.map { q[it] },grid)
}

// 双花苞：右上四格花心被十二格包住，左上四格先收取。
private fun Level.budPair():Level {
    val grid=cells.toMutableList()
    val q=lanes.map { it.toMutableList() }
    val gate=lanes.indexOfFirst { it.size>5 && it.take(5).any { c -> c.color==5 } }
    val side=if (gate>0) gate-1 else gate+1
    fun fill(x:Int,y:Int,color:Int) {
        val i=y*width+x
        require(grid[i]==-1)
        grid[i]=color
    }
    for (y in 0..3) for (x in 0..3) fill(width-1-x,y,if (x in 1..2 && y in 1..2) 7 else 8)
    for (x in 0..3) fill(x,0,5)
    q[gate].add(0,Car(gate,0,8,12))
    q[gate].add(0,Car(gate,0,7,4,partner=side))
    q[side].add(0,Car(side,0,5,4,partner=gate))
    return rebuild(q,grid)
}

private fun Level.pairs(moves:List<Int>) = sequence {
    if (id==7) {
        yield(budPair())
        return@sequence
    }
    for ((i,row) in lanes.withIndex()) {
        if (row.size<=4) continue
        val waiting=row.indices.take(5).filter { row[it].color in 3..4 }
        if (waiting.size<2) continue
        for (k in waiting.dropLast(1)) for (j in waiting.filter { it>k }) for (other in listOf(i-1,i+1)) {
            if (other !in lanes.indices) continue
            val q=lanes.map { it.toMutableList() }
            q[other].add(0,q[i].removeAt(j).copy(partner=i))
            q[i][k]=q[i][k].copy(partner=other)
            yield(rebuild(q))
        }
    }
    var state=start()
    for (lane in moves) {
        if (state.cells.filter { it>=0 }.distinct().size<=2) break
        if (state.parked.count { it==null }>=2) {
            for (other in listOf(lane-1,lane+1)) {
                if (other !in state.actions) continue
                val q=lanes.map { it.toMutableList() }
                for (i in listOf(lane,other)) {
                    val c=state.lanes[i].first()
                    q[i][c.index]=c.copy(partner=if (i==lane) other else lane)
                }
                yield(rebuild(q))
            }
        }
        state=state.step(lane)!!.next
    }
}

// 先报告车列本身的错误，避免证书失效掩盖排色问题。
fun Level.colorViolation():String? {
    val limit=if (id==1) 3 else 4
    for ((i,q) in lanes.withIndex()) {
        val start=q.windowed(limit).indexOfFirst { group -> group.all { it.color==group.first().color } }
        if (start>=0) return "第${i+1}列第${start+1}辆起连续${limit}辆同色"
    }
    if (id==1) for (row in 0 until lanes.maxOf { it.size }) {
        val line=lanes.map { it.getOrNull(row)?.color }
        val start=line.windowed(3).indexOfFirst { (a,b,c) -> a!=null && a==b && b==c }
        if (start>=0) return "第${row+1}排第${start+1}列起连续3辆同色"
    }
    return null
}

fun Level.quality(moves:List<Int>):Choice? {
    if (start().exposedColors().size<2 || !varied() || lanes.map { it.first().color }.distinct().size<3) return null
    if (colorViolation()!=null) return null
    if (id==1 && replay(listOf(1,2,3,4,1)).result!=Result.JAM) return null
    var s=start()
    var first=0
    var exit=0
    var peak=0
    var wait=0
    var manual=moves.size
    for (lane in moves) {
        val turn=s.step(lane) ?: return null
        s=turn.next
        if (first==0 && turn.events.any { it is Event.Pick }) first=s.steps
        if (exit==0) {
            if (turn.events.any { it is Event.Leave }) exit=s.steps
            else peak=maxOf(peak,s.parked.count { it!=null })
        }
        if (s.autoFinish()!=null) {
            manual=s.steps
            break
        }
        if (s.parked.any { it?.seats==0 }) wait++
    }
    if (supportsPairs && (exit==0 || peak>=4)) return null
    if (lanes.flatten().any { it.partner!=null } && wait==0) return null
    val risk=forks(moves).count { it.step<=manual }
    if (risk==0) return null
    val sizes=lanes.map { it.size }
    val score=risk*4 + minOf(wait,3) - (sizes.max()-2*sizes.min()).coerceAtLeast(0)*2
    return Choice(this,moves,score,first,manual,"关$id 首收=$first 首离=$exit 先占=$peak 等搭档=$wait 手动=$manual 险步=$risk 列=$sizes")
}

// 将开层列提到其他等待车之前，要求重排后完整路线仍然成立。
fun Level.canReplay(route:List<Int>):Boolean {
    var s=start()
    for (lane in route) s=s.step(lane)?.next ?: return false
    return s.result==Result.WIN
}

private fun Level.earlyRoute(route:List<Int>):List<Int> {
    val gate=lanes.indexOfFirst { row -> row.take(4).any { it.color in 5..6 } }
    if (gate<0) return route
    val count=lanes[gate].indexOfFirst { it.color in 5..6 }+1
    val prefix=mutableListOf<Int>()
    val tail=mutableListOf<Int>()
    var s=start()
    for (i in route) {
        val turn=s.step(i)!!
        if (prefix.size<count && turn.events.any { it is Event.Enter && it.car.lane==gate }) prefix+=i else tail+=i
        s=turn.next
    }
    val reordered=prefix+tail
    var check=start()
    for (i in reordered) check=check.step(i)?.next ?: return route
    return reordered
}

fun Level.selectLayouts(moves:List<Int>,seed:Int):List<Choice> {
    if (id==1) return listOf(quality(moves)!!)
    val rng=Random(seed)
    val groups=pickGroups(moves)
    val singles=mutableListOf<Choice>()
    val doubles=mutableListOf<Choice>()
    val seen=hashSetOf<Level>()
    for (n in 0 until 64) {
        val order=lanes.indices.toMutableList()
        val board=arrange(groups,n,rng,order)
        if (!seen.add(board)) continue
        val mapped=moves.map { order.indexOf(it) }.toMutableList()
        if (id>=6) {
            val gate=lanes.indexOfFirst { it[0].color in 3..4 && it.getOrNull(4)?.color in 5..6 }
            mapped.add(0,order.indexOf(gate))
        }
        val raw=board.qualify(2000)
        val route=if (raw!=null) board.earlyRoute(raw)
            else if (board.canReplay(mapped)) board.earlyRoute(mapped) else continue
        if (raw!=route && board.qualify(2000,route)==null) continue
        val choice=board.quality(route) ?: continue
        singles+=choice
        if (!supportsPairs) return listOf(choice)
        if (doubles.size<3) for (pair in board.pairs(route)) {
            val win=if (id==7) {
                val gate=pair.lanes.indexOfFirst { it.first().color==7 }
                listOf(gate,gate)+route
            } else pair.earlyRoute((pair.start().solve(2000) as? Search.Win)?.moves ?: continue)
            if (!pair.canReplay(win)) continue
            val linked=pair.quality(win) ?: continue
            if (pair.qualify(2000,win)==null) continue
            doubles+=linked
            break
        }
        if (singles.size+doubles.size>=7 && doubles.isNotEmpty()) break
    }
    val a=singles.sortedByDescending { it.score }
    val b=doubles.sortedByDescending { it.score }
    require(a.isNotEmpty() && b.isNotEmpty() && a.size+b.size>=5) { "关$id 候选不足" }
    val ranked=listOf(a.first(),b.first())+(a.drop(1)+b.drop(1)).sortedByDescending { it.score }.take(3)
    return ranked.map { it.balanceTail() }
}

// 把长列中晚于短列最后一手的车转入短列。原出车次序不变，仍须重新验证所有分支。
private fun Choice.balanceTail():Choice {
    val q=board.lanes.map { it.toMutableList() }
    val longest=q.indices.maxBy { q[it].size }
    if (q[longest].size<=2*q.minOf { it.size }) return this
    val route=moves.toMutableList()
    val ends=q.indices.map { i -> moves.indexOfLast { it==i } }
    val targets=q.indices.filter { i -> i!=longest && q[i].none { it.partner!=null } }
    if (q[longest].any { it.partner!=null }) return this
    val transfers=mutableMapOf<Int,MutableList<Car>>()
    for (step in moves.indices.reversed()) {
        if (moves[step]!=longest || q[longest].size<=4) continue
        val to=targets.filter { ends[it]<step }.minByOrNull { q[it].size+(transfers[it]?.size ?: 0) } ?: break
        if (q[longest].size<=q[to].size+(transfers[to]?.size ?: 0)+1) break
        transfers.getOrPut(to) { mutableListOf() }.add(q[longest].removeLast())
        route[step]=to
    }
    if (transfers.isEmpty()) return this
    transfers.forEach { (i,cars) -> q[i].addAll(cars.asReversed()) }
    val next=board.rebuild(q)
    if (!next.canReplay(route)) return this
    val improved=next.quality(route) ?: return this
    return if (improved.score>score && next.qualify(2000,route)!=null) improved else this
}

// 只比较玩家在手机上能看到的内容，不能用隐藏的车号区分两个局面。
private data class View(val cells:List<Int>,val parked:List<Pair<Int,Int>?>,
                        val sizes:List<Int>,val queues:List<List<Triple<Int,Int,Int?>>>)

fun checkPool(choices:List<Choice>) {
    val id=choices.first().board.id
    val unique=choices.distinctBy { it.board }
    require(unique.size==layoutFiles.size) { "关$id 布局数量或去重失败" }
    require(unique.distinctBy { it.board.queueSet() }.size==unique.size) { "关$id 仅交换列" }
    require(unique.distinctBy { it.board.opening() }.size==unique.size) { "关$id 可见开局重复" }
    require(unique.distinctBy { it.prefix() }.size==unique.size) { "关$id 前14手重复" }
    val decisions=mutableMapOf<View,Int>()
    for (choice in unique) {
        var s=choice.board.start()
        for (lane in choice.moves.take(choice.manual)) {
            val view=View(s.cells,s.parked.map { it?.let { c -> c.color to c.seats } },
                s.lanes.map { it.size },s.lanes.map { q ->
                    q.take(visibleCars(q.size)).map { Triple(it.color,it.seats,it.partner) }
                })
            val action=minOf(lane,s.lanes[lane].first().partner ?: lane)
            val other=decisions.put(view,action)
            require(other==null || other==action) { "关$id 第${s.steps+1}手迷雾下证书选择冲突" }
            s=s.step(lane)!!.next
        }
    }
}
