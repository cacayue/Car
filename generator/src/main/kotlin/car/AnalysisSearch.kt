package car

import com.cacayue.car.*
import com.cacayue.car.Result
import kotlinx.serialization.json.*

internal fun List<Int>.numbers() = JsonArray(map { JsonPrimitive(it) })
internal val State.space get() = parked.count { it == null }

internal class Choices(val state: State) {
    private val turns = mutableMapOf<Int, Turn>()
    val lanes = state.actions.filter { (state.lanes[it].first().partner ?: it) >= it }
    operator fun get(i: Int): Turn {
        val left = minOf(i, state.lanes[i].first().partner ?: i)
        return turns.getOrPut(left) { state.step(left)!! }
    }
    // 仅在完整胜路上兑现。未就绪的搭档不在 actions 内。
    val jam by lazy { if (state.space != 1) null else lanes.firstOrNull { get(it).next.result == Result.JAM } }
}

internal fun matches(name: String, s: State, t: Turn, reserved: Boolean = false): Boolean {
    val picks = t.events.filterIsInstance<Event.Pick>()
    val exits = t.events.filterIsInstance<Event.Leave>()
    val old = s.parked.filterNotNull()
    val firstNew = s.steps * 2 + 1
    return when (name) {
        "window" -> windowChoice(s,t)
        "M03" -> capacityChoice(s,t)
        "M01" -> s.space == 1 && exits.any { it.car.order < firstNew } &&
            t.next.parked.any { it?.order == firstNew }
        "M05" -> picks.zipWithNext().any { (a,b) ->
            val w = s.level.width
            kotlin.math.abs(a.cell / w - b.cell / w) + kotlin.math.abs(a.cell % w - b.cell % w) == 1 &&
                b.cell !in exterior(s.cells, w)
        }
        "M07" -> s.space == 1 && exits.size >= 2 && exits.any { it.car.order < firstNew }
        "M08" -> exits.any { e ->
            old.any { it.order == e.car.order } && old.any { it.color == e.car.color && it.order > e.car.order }
        }
        "M11" -> reserved && t.events.count { it is Event.Enter } == 2
        else -> false
    }
}

internal fun reservesPair(s: State, t: Turn) =
    s.space == 1 && t.next.space >= 2 && t.next.actions.any { t.next.lanes[it].first().partner != null }

// 每个查询独占缓存。棋盘只会删除格；车道余量唯一确定队首。物理位不参与接客排序。
private fun State.key(reserved: Boolean, needPair: Boolean) = buildString {
    var bits = 0
    for (i in cells.indices) {
        if (cells[i] >= 0) bits = bits or (1 shl (i % 16))
        if (i % 16 == 15) { append(bits.toChar()); bits = 0 }
    }
    append(bits.toChar())
    lanes.forEach { append(it.size.toChar()) }
    append(if (needPair) 'P' else '-')
    append(if (reserved) '1' else '0')
    for (car in parked.filterNotNull().sortedBy { it.order }) {
        append(car.color.toChar()); append(car.seats.toChar())
    }
}

internal fun query(start: State, budget: Int, limit: Int? = null, avoid: String? = null): Report {
    return search(start, budget, limit, avoid)
}

internal fun search(start: State, budget: Int, limit: Int? = null, avoid: String? = null,
                    reservedAtStart: Boolean = false, requirePair: Boolean = false,
                    autoBy: Int? = null, order: List<String> = emptyList()): Report {
    require(budget >= 0) { "节点预算不能为负" }
    val seen = HashMap<String, Int>()
    val path = mutableListOf<Int>()
    var nodes = 0
    var winningRisk = 0
    var autoStep: Int? = null
    fun visit(s: State, risk: Int, reserved: Boolean, needPair: Boolean, phase: Int): Status {
        if (s.result == Result.WIN && (phase < order.size || needPair || autoBy != null || (limit != null && risk >= limit))) return Status.FAIL
        if (s.result == Result.WIN) { winningRisk = risk; return Status.PASS }
        if (s.result == Result.JAM) return Status.FAIL
        val key = s.key(reserved, needPair) + phase.toChar()
        if ((seen[key] ?: Int.MAX_VALUE) <= risk) return Status.FAIL
        if (nodes >= budget) return Status.UNKNOWN
        if (autoBy != null) {
            // 与证书回放一致：在出车前进入一至两色，提示器能给出完整后缀。
            val colors = s.cells.asSequence().filter { it >= 0 }.distinct().take(3).count()
            if (colors in 1..2) {
                val hint = query(s, minOf(2000, budget - nodes))
                nodes += hint.evidence.getValue("nodes").jsonPrimitive.int
                if (hint.status == Status.PASS) {
                    autoStep = s.steps + 1
                    path += hint.evidence.getValue("moves").jsonArray.map { it.jsonPrimitive.int }
                }
                return hint.status
            }
            if (s.steps + 1 >= autoBy) return Status.FAIL
        }
        nodes++
        val choices = Choices(s)
        val cost = risk + if (limit != null && choices.jam != null) 1 else 0
        if (limit == null || cost < limit) {
            val candidates = choices.lanes.map { it to choices[it] }.sortedByDescending { it.second.next.space }
            for ((lane, turn) in candidates) {
                if (avoid != null && matches(avoid, s, turn, reserved)) continue
                if (phase == 0 && order.isNotEmpty() && matches(order[1],s,turn,reserved)) continue
                val progress = if (phase < order.size && matches(order[phase],s,turn,reserved)) phase+1 else phase
                path.add(lane)
                val pending = needPair && !matches("M11", s, turn, reserved)
                val result = visit(turn.next, cost, (avoid == "M11" || pending || "M11" in order) && reservesPair(s, turn), pending, progress)
                if (result == Status.PASS) return result
                path.removeAt(path.lastIndex)
                if (result == Status.UNKNOWN) return result
            }
        }
        seen[key] = risk
        return Status.FAIL
    }
    val status = visit(start, 0, reservedAtStart, requirePair, 0)
    val reason = when (status) {
        Status.PASS -> "找到胜路"
        Status.FAIL -> "穷尽查询范围，无胜路"
        Status.UNKNOWN -> "节点预算耗尽，尚未判定"
    }
    return Report(status, reason, buildJsonObject {
        put("slots", start.level.slots); put("budget", budget); put("nodes", nodes)
        autoStep?.let { put("autoStep", it) }
        limit?.let { put("riskBelow", it) }
        avoid?.let { put("avoid", it) }
        if (status == Status.PASS) {
            put("moves", path.numbers())
            if (limit != null) put("risk", winningRisk)
        }
    })
}

fun solveQuery(level: Level, slots: Int, budget: Int): Report {
    require(slots in 1..level.slots) { "车位数超出范围" }
    return query(level.copy(slots = slots).start(), budget)
}

internal fun prove(d: Draft, budget: Int): Report {
    val evidence = linkedMapOf<String, JsonElement>()
    fun check(key: String, result: Report, wantWin: Boolean): Report? {
        evidence[key] = JsonObject(result.evidence + ("status" to JsonPrimitive(result.status.name)))
        if (result.status == Status.UNKNOWN) return Report(Status.UNKNOWN, "$key：${result.reason}", JsonObject(evidence))
        if ((result.status == Status.PASS) != wantWin)
            return Report(Status.FAIL, "$key：${result.reason}", JsonObject(evidence))
        return null
    }
    val start = d.level.start()
    val name = d.spec.mechanism
    if (name != "TUTORIAL") check("绕过$name", query(start, budget, avoid = name), false)?.let { return it }
    check("四位", solveQuery(d.level, 4, budget), false)?.let { return it }
    check("低险步", query(start, budget, limit = d.spec.target), false)?.let { return it }
    check("开局提示", query(start, 2000), true)?.let { return it }
    if (d.spec.id in 3..4) {
        val winning = mutableListOf<Int>()
        for (i in start.actions) {
            val report = query(start.step(i)!!.next, budget)
            evidence["首列${i+1}"] = JsonObject(report.evidence + ("status" to JsonPrimitive(report.status.name)))
            if (report.status == Status.UNKNOWN) return Report(Status.UNKNOWN, "首列${i+1}未决", JsonObject(evidence))
            if (report.status == Status.PASS) winning.add(i)
        }
        if (winning.size < 2) return Report(Status.FAIL, "不足两条可赢首列", JsonObject(evidence))
        fun jams(a: Int, b: Int): Boolean {
            var s = start
            repeat(5) { s = s.step(if (it % 2 == 0) a else b)?.next ?: return false }
            return s.result == Result.JAM
        }
        val pair = winning.flatMap { a -> winning.map { b -> a to b } }
            .firstOrNull { (a,b) -> a < b && jams(a,b) && jams(b,a) }
            ?: return Report(Status.FAIL, "未找到双向交替第五手堵车的胜列", JsonObject(evidence))
        evidence["alternating"] = pair.toList().numbers()
    }
    return Report(Status.PASS, "四位无解、险步下界及指定分路与机制已核实", JsonObject(evidence))
}
