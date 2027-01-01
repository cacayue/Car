package com.cacayue.car

import java.io.File
import kotlinx.serialization.json.*

private fun micro(first:Boolean):Level {
    val rows = if (first) ".红红红红/红..红红/红红蓝红红/红红红红红/红红红红红"
        else "红红红黄红/红蓝红绿红/红红红红红/红红红蓝红/红红红红红"
    val queues = if (first) listOf(listOf(1 to 1),listOf(0 to 21))
        else listOf(listOf(2 to 1,1 to 1),listOf(1 to 1),listOf(3 to 1),listOf(0 to 10,0 to 11))
    val colors = "红蓝绿黄"
    return Level(0,5,5,if(first) 2 else 3,colors.map { it.toString() },
        rows.filterNot { it=='/' }.map { colors.indexOf(it) },
        queues.mapIndexed { l,q -> q.mapIndexed { i,(c,n) -> Car(l,i,c,n) } })
}

private fun State.show() {
    fun label(c:Car) = level.colors[c.color]+c.seats
    println("稳定 ${steps}步 "+when(result){Result.WIN->"通关"; Result.JAM->"堵车"; else->"继续"})
    println(cells.chunked(level.width).joinToString("/") { row -> row.joinToString("") { level.colors.getOrNull(it)?:"." } })
    println(level.colors.indices.joinToString(" ") { c -> level.colors[c]+cells.count { it==c } })
    println(lanes.mapIndexed { i,q -> "列$i:" + q.joinToString("、",transform=::label).ifEmpty { "空" } }.joinToString())
    println(parked.mapIndexed { i,c -> "${i}号位:"+(c?.let(::label)?:"空") }.joinToString())
}

fun main(args:Array<String>) {
    if (args.firstOrNull()=="factory") return car.main(args.drop(1).toTypedArray())
    if (args.firstOrNull()=="generate") return generate(if (args[1]=="-") null else File(args[1]))
    val pack = decodePack { File("content/packs",it).readText() }
    val key = args.firstOrNull() ?: "B03"
    if (key=="solve") {
        require(args.size==4) { "solve 关号 可用车位 搜索节点预算" }
        val level=pack.single { it.id==args[1].toInt() }
        val slots=args[2].toInt()
        val budget=args[3].toInt()
        require(slots in 1..level.slots && budget>=0)
        val result=level.copy(slots=slots).start().solve(budget)
        println(when(result) {
            Search.Unknown -> "未知：搜索预算不足"
            Search.Impossible -> "无解：已穷尽所有可能"
            is Search.Win -> "可赢：" + result.moves.joinToString(" ")
        })
        return
    }
    if (key=="baseline") return baseline(pack.take(CHAPTER_SIZE))
    if (key=="admit" || key=="difficulty") {
        val pools=List(CHAPTER_SIZE) { mutableListOf<Choice>() }
        for ((layout,file) in layoutFiles.withIndex()) {
            val levels=pack.drop(layout*CHAPTER_SIZE).take(CHAPTER_SIZE)
            val certs=Json.parseToJsonElement(File("content/certificates",file).readText()).jsonArray
            require(certs.size==levels.size)
            val timings=mutableSetOf<Int>()
            for ((i,level) in levels.withIndex()) {
                val l=level.copy(id=stageNumber(level.id))
                val cert=certs[i].jsonObject
                cert.requireVersion()
                require(cert.number("id")==level.id)
                l.colorViolation()?.let { error("$file 第${level.id}关：$it") }
                val moves=cert.ints("moves")
                require(l.replay(moves).result==Result.WIN) { "$file 第${level.id}关未清场" }
                require(l.qualify(20000,moves)!=null) { "$file 第${level.id}关难度未达标或未能确定" }
                val choice=requireNotNull(l.quality(moves)) { "$file 第${level.id}关开局或车队不合格" }
                val paired=l.lanes.flatten().any { it.partner!=null }
                if (layout==0 || !l.supportsPairs) require(!paired)
                else if (layout==1) require(paired)
                pools[i]+=choice
                timings+=choice.first
                println("$file 关${level.id} ${choice.report.substringAfter(' ')} ${moves.size}步 通关")
                if (key=="difficulty") difficulty(l,moves,level.id)
            }
            require(timings.size>=3) { "$file 首收时机不足三种" }
        }
        pools.forEach(::checkPool)
        return
    }
    val tutorial = Level(0,4,3,2,listOf("红","蓝","绿"),listOf(0,0,0,0,0,1,2,0,0,0,0,0),listOf(listOf(Car(0,0,1,1),Car(0,1,0,10)),listOf(Car(1,0,2,1))))
    val (level,path) = when(key) {
        "B01" -> micro(true) to listOf(0)
        "B02" -> micro(false) to listOf(0,1,2,0,3)
        "B03" -> tutorial to listOf(0,0)
        "B04" -> tutorial to listOf(1,1,0)
        else -> pack[key.toInt()-1] to emptyList()
    }
    var state = level.start()
    state.show()
    for (lane in if(args.size>1) args.drop(1).map(String::toInt) else path) {
        println("选择列$lane")
        val turn = state.step(lane)
        if (turn==null) println("无效，不记步") else {
            for (e in turn.events) when(e) {
                is Event.Enter -> println("列${e.car.lane} 车${e.car.index} 入${e.slot}号位")
                is Event.Pick -> println("${e.slot}号位 列${e.car.lane} 收${level.colors[e.car.color]} (${e.cell/level.width},${e.cell%level.width}) 余${e.car.seats}")
                is Event.Leave -> println("${e.slot}号位离场")
                is Event.End -> Unit
            }
            state = turn.next
        }
        state.show()
    }
}
