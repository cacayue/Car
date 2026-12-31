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
    if (key=="baseline") return baseline(pack)
    if (key=="difficulty") return pack.forEach(::difficulty)
    if (key=="admit") {
        for (file in listOf("chapter-001.json","linked.json")) {
        val levels = if (file=="linked.json") decodePack(true) { File("content/packs",it).readText() } else pack
        val certs = Json.parseToJsonElement(File("content/certificates",file).readText()).jsonArray
        require(certs.size==levels.size)
        levels.forEachIndexed { i,l ->
            val cert = certs[i].jsonObject
            cert.requireVersion()
            require(cert.number("id")==l.id)
            val moves = cert.ints("moves")
            val state = try { l.replay(moves) } catch(e:Exception) { error("第1章第${l.id}关：${e.message}") }
            require(state.result==Result.WIN) { "第1章第${l.id}关未清场，不能收录" }
            require(l.qualify(20000,moves)!=null) { "第${l.id}关难度未达标或未能确定" }
            println("$file 第1章第${l.id}关 ${l.total}格 ${moves.size}步 通关")
        }
        }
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
