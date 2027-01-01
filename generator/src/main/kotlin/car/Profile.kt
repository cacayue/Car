package car

import com.cacayue.car.*
import com.cacayue.car.Result
import kotlinx.serialization.json.*

// 只看实际格阵，按同色四连通分区。记录各分区面积、外露入口、邻接数和首次收格。
private fun regions(level: Level, removed: IntArray): JsonArray {
    val cells = level.cells
    val w = level.width
    val rim = exterior(cells,w)
    val ids = IntArray(cells.size) { -1 }
    val groups = mutableListOf<List<Int>>()
    fun neighbors(i: Int) = listOf(i-w,i+w,i-1,i+1).filter {
        it in cells.indices && cells[it] >= 0 && kotlin.math.abs(i%w - it%w) <= 1
    }
    for (i in cells.indices) {
        if (cells[i] < 0 || ids[i] >= 0) continue
        val members = mutableListOf(i)
        ids[i] = groups.size
        var head = 0
        while (head < members.size) {
            for (j in neighbors(members[head++])) if (ids[j] < 0 && cells[j] == cells[i]) {
                ids[j] = groups.size
                members.add(j)
            }
        }
        groups.add(members)
    }
    return buildJsonArray {
        for ((id,group) in groups.withIndex()) {
            val adjacent = group.flatMap(::neighbors).map { ids[it] }.distinct().filter { it != id }.sorted()
            addJsonObject {
                put("area",group.size); put("entry",group.count { it in rim })
                put("neighbors",adjacent.numbers()); put("first",group.minOf { removed[it] })
            }
        }
    }
}

private fun runLength(path: List<Int>): Int {
    var n = 0
    var best = 0
    for (i in path.indices) {
        n = if (i > 0 && path[i] == path[i-1]) n+1 else 1
        best = maxOf(best,n)
    }
    return best
}

internal fun profile(d: Draft): JsonObject {
    val removed = IntArray(d.level.cells.size)
    val colors = mutableListOf<Int>()
    val returns = mutableListOf<Int>()
    val lanes = mutableMapOf<Int,Int>()
    val effects = mutableMapOf<String,Int>()
    val sequence = linkedMapOf<String,Int>()
    var s = d.level.start()
    var firstRisk = 0
    var tail = 0
    var reserved = false
    var lastChain = false
    var alternatives = listOf<String>()
    for ((i,lane) in d.moves.withIndex()) {
        val choices = Choices(s)
        require(lane in s.actions) { "证书第${i+1}手非法" }
        val t = choices[lane]
        val next = t.next
        val leaves = t.events.filterIsInstance<Event.Leave>()
        val entering = t.events.filterIsInstance<Event.Enter>()
        colors += entering.map { it.car.color }
        returns += leaves.map { it.car.color }
        val picks = t.events.filterIsInstance<Event.Pick>()
        for (p in picks) removed[p.cell] = i+1
        val borrow = matches("M01",s,t)
        val layer = matches("M05",s,t)
        val chain = matches("M07",s,t)
        val priority = matches("M08",s,t)
        val pair = matches("M11",s,t,reserved)
        fun record(key: String, hit: Boolean) {
            if (hit) sequence.putIfAbsent(key,i+1)
        }
        record("M01",borrow); record("M03",capacityChoice(s,t)); record("M05",layer); record("M07",chain)
        record("M08",priority); record("M11",pair)
        fun link(key: String, hit: Boolean) {
            if (hit) effects.putIfAbsent(key,i+1)
        }
        val contested = choices.jam != null
        val old = s.parked.filterNotNull()
        val first = picks.firstOrNull()?.car
        val oldExit = leaves.any { e -> old.any { it.order == e.car.order } }
        val opensForOld = first != null && first.order > s.steps*2 && oldExit
        link("开层归位",layer && borrow && opensForOld)
        link("开层连退",layer && chain && opensForOld)
        link("先到者归位",priority && borrow)
        link("先到者连退",priority && chain)
        link("连退供双位",pair && lastChain)
        link("末位借车",contested && borrow)
        link("末位连退",contested && chain)
        link("末位开层",contested && layer)
        link("末位先到腾车",contested && priority)
        link("双车开层",entering.size == 2 && layer)
        link("末位满载自退",contested && leaves.any { it.car.order == s.steps*2+1 } && !oldExit)
        val following = d.moves.getOrNull(i+1)
        if (following != null && following != lane && following in choices.lanes && following != s.lanes[lane].first().partner) {
            val other = choices[following].next
            link("开层解堵",layer && other.result == Result.JAM)
            link("连退解堵",chain && other.result == Result.JAM)
            link("借位解堵",borrow && other.result == Result.JAM)
            if (other.result == Result.PLAY && effects["并行等效"] == null) {
                val reverse = other.step(lane)?.next
                link("并行等效",reverse != null && reverse == next.step(following)?.next)
            }
        }
        if (contested && firstRisk == 0) {
            firstRisk = i+1
            alternatives = choices.lanes.filter { it != lane }.map {
                val after = choices[it].next
                if (after.result == Result.JAM) "JAM" else query(after,20000).status.name
            }.sorted()
        }
        tail = if (s.lanes.count { it.isNotEmpty() } == 1) tail+1 else 0
        reserved = reservesPair(s,t)
        lastChain = chain
        s = next
    }
    require(s.result == Result.WIN) { "证书未清场" }
    val opening = Choices(d.level.start())
    val wins = opening.lanes.map { lane ->
        if (lane == d.moves.first()) Status.PASS else query(opening[lane].next,20000).status
    }
    return buildJsonObject {
        put("schema",1); put("spec",d.spec.json())
        put("regions",regions(d.level,removed))
        put("opening",d.moves.take(12).map { lanes.getOrPut(it) { lanes.size } }.numbers())
        put("switch",d.moves.indexOfFirst { it != d.moves.first() } + 1)
        put("laneRun",runLength(d.moves)); put("colorRun",runLength(colors)); put("tail",tail)
        put("winningOpenings",wins.count { it == Status.PASS })
        put("unknownOpenings",wins.count { it == Status.UNKNOWN })
        put("firstRisk",firstRisk); put("releases",returns.numbers())
        put("recoverableAtRisk",alternatives.count { it == "PASS" })
        putJsonArray("otherChoices") { alternatives.forEach { add(it) } }
        putJsonObject("observed") { sequence.forEach { (m,step) -> put(m,step) } }
        putJsonObject("links") { effects.forEach { (name,step) -> put(name,step) } }
    }
}
