package car

import com.cacayue.car.*
import com.cacayue.car.Result
import java.io.File
import java.util.zip.ZipFile
import kotlinx.serialization.json.*

// Offline C11 evidence. Historical layouts never enter the production input stream.
fun baseline(args: List<String>) {
    require(args.size in 2..3) { "baseline APK V4_CERTIFICATES [CANDIDATE_DIR]" }
    val current = args.getOrNull(2)?.let { dir ->
        val root = File(dir)
        audit(root)
        root.resolve("report.jsonl").useLines { lines ->
            lines.take(10).map { line ->
                val row = Json.parseToJsonElement(line).jsonObject
                row.getValue("evidence").jsonArray.minOf { variant ->
                    variant.jsonObject.getValue("prove").jsonObject.getValue("低险步").jsonObject.number("riskBelow")
                }
            }.toList()
        }
    }
    val certs = Json.parseToJsonElement(File(args[1]).readText()).jsonArray
    ZipFile(File(args[0])).use { apk ->
        fun asset(name: String): JsonElement {
            val entry = requireNotNull(apk.getEntry("assets/$name")) { "缺失 $name" }
            return apk.getInputStream(entry).bufferedReader().use { Json.parseToJsonElement(it.readText()) }
        }
        val manifest = asset("manifest.json").jsonObject
        require(manifest.number("campaignVersion") == 4 && manifest.number("rulesVersion") == 1)
        val levels = asset("chapter-001.json").jsonArray
        require(certs.size == 10 && levels.size == 10)
        levels.forEachIndexed { index, entry ->
            val id = index + 1
            val layout = entry.jsonObject
            val cert = certs[index].jsonObject
            require(listOf(layout,cert).all {
                it.number("id") == id && it.number("campaignVersion") == 4 && it.number("rulesVersion") == 1
            })
            var state = decodeLayoutV1(layout,id).start()
            val risks = mutableListOf<Int>()
            for (move in cert.ints("moves")) {
                val choices = Choices(state)
                require(move in state.actions) { "旧关 $id 第 ${state.steps+1} 手非法" }
                if (choices.jam != null) risks.add(state.steps+1)
                state = choices[move].next
            }
            require(state.result == Result.WIN) { "旧关 $id 未清场" }
            val required = maxOf(targetFor(id), 2 * risks.size)
            val lower = current?.get(index)
            println(buildJsonObject {
                put("id",id); put("baselineSteps",risks.numbers()); put("required",required)
                if (lower != null) {
                    put("verifiedLowerBound",lower)
                    if (risks.isNotEmpty()) put("minimumRatio",lower.toDouble()/risks.size)
                    put("meetsTarget",lower >= required)
                }
            })
            require(lower == null || lower >= required) { "第 ${id} 关未证实旧路线两倍下界" }
        }
    }
}

fun preview(l: Level, args: List<String>) {
    var s = l.start()
    fun label(c: Car) = l.colors[c.color] + c.seats + (c.partner?.let { "↔${it+1}" } ?: "")
    fun show() {
        println("关 ${l.id} · 第 ${s.steps} 手 · ${s.result}")
        println(s.cells.chunked(l.width).joinToString("\n") { row ->
            row.joinToString("") { if (it < 0) "　" else l.colors[it].first().toString() }
        })
        println("车位 " + s.parked.joinToString(" ") { it?.let(::label) ?: "空" })
        s.lanes.forEachIndexed { i, q -> println("${i+1}: " + q.joinToString(" ", transform=::label)) }
    }
    show()
    for (n in args) {
        val turn = s.step(n.toInt()-1)
        if (turn == null) {
            println("第 ${n} 列不可出车，步数不变")
            continue
        }
        for (event in turn.events) when (event) {
            is Event.Enter -> println("列${event.car.lane+1} ${label(event.car)} 进入${event.slot}号位")
            is Event.Pick -> println("${event.slot}号位 列${event.car.lane+1} 收${l.colors[event.car.color]} (${event.cell/l.width},${event.cell%l.width})")
            is Event.Leave -> println("${event.slot}号位离开")
            is Event.End -> Unit
        }
        s = turn.next
        show()
    }
}

// Small author drawings are preview-only; they cannot be packaged as production levels.
fun sketch(file: File): Level {
    val o = Json.parseToJsonElement(file.readText()).jsonObject
    val colors = o.getValue("palette").jsonArray.map { it.jsonPrimitive.content }
    val w = o.number("width")
    val h = o.number("height")
    val cells = o.ints("cells")
    require(w in 1..48 && h in 1..48 && w*h == cells.size && cells.all { it in -1 until colors.size })
    val queues = o.getValue("lanes").jsonArray.mapIndexed { lane, q ->
        q.jsonArray.mapIndexed { index, item ->
            val car = item.jsonArray
            require(car.size == 2)
            Car(lane,index,car[0].jsonPrimitive.int,car[1].jsonPrimitive.int).also {
                require(it.color in colors.indices && it.seats > 0)
            }
        }
    }
    val slots = o.number("parkingCount")
    require(slots in 1..5)
    return Level(o.number("id"),w,h,slots,colors,cells,queues)
}
