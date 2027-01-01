package car

import com.cacayue.car.*
import com.cacayue.car.Result
import kotlinx.serialization.json.*
import kotlin.random.Random

internal fun exterior(cells: List<Int>, w: Int): Set<Int> {
    val seen = BooleanArray(cells.size)
    val flood = ArrayDeque<Int>()
    val rim = mutableSetOf<Int>()
    fun add(i: Int) {
        if (i !in cells.indices || seen[i]) return
        seen[i] = true
        if (cells[i] < 0) flood.add(i) else rim.add(i)
    }
    for (i in cells.indices) if (i < w || i >= cells.size-w || i%w == 0 || i%w == w-1) add(i)
    while (flood.isNotEmpty()) {
        val i = flood.removeFirst()
        add(i-w); add(i+w)
        if (i%w != 0) add(i-1)
        if (i%w != w-1) add(i+1)
    }
    return rim
}

private fun <T> longest(values: List<T>): Int {
    var run = 0
    var best = 0
    for (i in values.indices) {
        run = if (i > 0 && values[i] == values[i-1]) run+1 else 1
        best = maxOf(best, run)
    }
    return best
}

private fun lint(d: Draft): Report {
    val l = d.level
    val issues = mutableListOf<String>()
    val paired = l.lanes.flatten().count { it.partner != null }
    if (paired != if (d.spec.linked && l.id !in listOf(1,3,4)) 2 else 0) issues += "搭档数量与规格不符"
    val rim = exterior(l.cells, l.width).map { l.cells[it] }.distinct()
    if (l.id == 1) {
        val heads = l.lanes.take(2).flatMap { q -> q.take(2).map { it.color to it.seats } }
        if (heads != listOf(1 to 6,6 to 8,5 to 4,1 to 7)) issues += "小屋起步车序不符"
    } else {
        if (rim.size < 2) issues += "外沿不足两色"
        if (l.lanes.any { q -> q.size >= 2 && q.all { it.color == q.first().color } }) issues += "整列同色"
        if ((0 until l.lanes.minOf { it.size }).any { row -> l.lanes.map { it[row].color }.distinct().size == 1 })
            issues += "完整横排同色"
    }
    return verdict(issues, buildJsonObject {
        put("rim", rim.numbers()); put("paired", paired)
        put("maxColorRun", l.lanes.maxOf { q -> longest(q.map { it.color }) })
    })
}

private fun verdict(issues: List<String>, evidence: JsonObject) =
    if (issues.isEmpty()) Report(Status.PASS, "符合本阶段要求", evidence)
    else Report(Status.FAIL, issues.joinToString("；"), evidence)

// 在首次收格前，队列进度决定可继续的动作；无需保留尚未接客的入场次序。
private fun earliest(start: State): Int? {
    val pending = ArrayDeque<State>()
    val seen = mutableSetOf<List<Int>>()
    pending.add(start)
    while (pending.isNotEmpty()) {
        val s = pending.removeFirst()
        if (!seen.add(s.lanes.map { it.size })) continue
        val choices = Choices(s)
        for (i in choices.lanes) {
            val t = choices[i]
            if (t.events.any { it is Event.Pick }) return t.next.steps
            if (t.next.result == Result.PLAY) pending.add(t.next)
        }
    }
    return null
}

private fun replay(d: Draft): Report {
    val l = d.level
    var s = l.start()
    val issues = mutableListOf<String>()
    val openings = Choices(s)
    val first = s.actions.associateWith { i -> openings[i].events.count { it is Event.Pick } }
    if (first.values.any { it > 0 }) issues += "存在首手收格"
    val global = earliest(s)
    val risks = mutableListOf<Int>()
    val forks = mutableListOf<JsonObject>()
    val layers = mutableListOf<Int>()
    val lateYellow = mutableListOf<Int>()
    val latePink = mutableListOf<Int>()
    var firstPick: Int? = null
    var firstLeave: Int? = null
    var pair: Int? = null
    var auto: Int? = null
    var tail = 0
    var reserved = false
    val mechanisms = mutableListOf<Int>()
    val initial = exterior(l.cells, l.width)
    for (i in d.moves) {
        val step = s.steps + 1
        if (i !in s.actions) { issues += "第${step}手列号$i 非法或不可出车"; break }
        if (auto == null && s.cells.filter { it >= 0 }.distinct().size in 1..2 &&
            query(s, 2000).status == Status.PASS) auto = step
        val choices = Choices(s)
        val turn = choices[i]
        val picks = turn.events.filterIsInstance<Event.Pick>()
        if (firstPick == null && picks.isNotEmpty()) firstPick = step
        if (firstLeave == null && turn.events.any { it is Event.Leave }) firstLeave = step
        if (turn.events.count { it is Event.Enter } == 2) pair = step
        tail = if (s.lanes.count { it.isNotEmpty() } == 1) tail+1 else 0
        if (auto == null && matches(d.spec.mechanism, s, turn, reserved)) mechanisms += step
        reserved = reservesPair(s, turn)
        if (auto == null && picks.isNotEmpty()) {
            val layer = layers.size
            if (picks.any { when (layer) {
                0 -> it.cell in initial && it.car.color == 0
                1 -> it.cell !in initial && it.car.color in 1..2
                2 -> it.cell !in initial && it.car.color >= 3
                else -> false
            } }) layers += step
        }
        choices.jam?.let { bad ->
            risks += step
            val picked = picks.filter { it.car.order == s.steps*2+1 }
            if (l.id in 8..10 && auto == null && step > d.moves.size / 2) {
                when (picked.firstOrNull()?.car?.color) {
                    1 -> lateYellow += step
                    2 -> latePink += step
                }
            }
            forks += buildJsonObject {
                put("step", step); put("good", i); put("bad", bad)
                put("cells", picked.map { it.cell }.numbers()); put("visible", auto == null)
            }
        }
        s = turn.next
    }
    val win = s.result == Result.WIN && s.steps == d.moves.size
    val visible = (auto ?: (s.steps+1))-1
    val late = risks.filter { it > d.moves.size/2 }
    if (!win) issues += "证书未合法清场" else {
        if (risks.size < d.spec.target) issues += "证书险步不足${d.spec.target}"
        if (late.isEmpty()) issues += "后半程没有险步"
        if (risks.none { it > visible/2 && it <= visible }) issues += "玩家后半程没有险步"
        if (pair != null && pair > visible) issues += "搭档在自动收尾后才出车"
        if (l.id in 5..10 && layers.size < 3) issues += "缺少外沿、花瓣、内层逐手开层"
        if (l.id in 8..10) {
            if (lateYellow.isEmpty()) issues += "证书后半程缺少可见黄瓣抢位"
            if (latePink.isEmpty()) issues += "证书后半程缺少可见粉瓣抢位"
        }
        if (l.id != 1 && mechanisms.isEmpty()) issues += "玩家路线未出现${d.spec.mechanism}"
    }
    return verdict(issues, buildJsonObject {
        put("win", win); put("firstPick", JsonPrimitive(firstPick)); put("earliestPick", JsonPrimitive(global))
        put("visibleFirstPick", JsonPrimitive(firstPick?.takeIf { it <= visible }))
        put("firstLeave", JsonPrimitive(firstLeave)); put("autoFrom", JsonPrimitive(auto))
        put("pair", JsonPrimitive(pair)); put("layers", layers.numbers())
        put("mechanismSteps", mechanisms.numbers()); put("singleLaneTail", tail)
        put("maxLaneRun", longest(d.moves))
        putJsonObject("firstActions") { first.forEach { (i,n) -> put(i.toString(), n) } }
        if (win) {
            put("riskSteps", risks.numbers()); put("lateRisk", late.numbers()); put("forks", JsonArray(forks))
            put("visibleRisk", risks.filter { it <= visible }.numbers())
            if (l.id in 8..10) {
                put("lateYellow", lateYellow.numbers()); put("latePink", latePink.numbers())
            }
        }
    })
}

private fun probe(l: Level): Report {
    val wins = mutableMapOf<String,JsonElement>()
    val strategies = listOf("左扫","右扫","轮流","贪心","小车")
    for (k in -5..31) {
        val rng = Random(k)
        var s = l.start()
        val path = mutableListOf<Int>()
        while (s.result == Result.PLAY) {
            val choices = Choices(s)
            val i = when (k) {
                -5 -> s.actions.first()
                -4 -> s.actions.last()
                -3 -> s.actions.firstOrNull { it > (path.lastOrNull() ?: -1) } ?: s.actions.first()
                -2 -> s.actions.maxBy { lane -> choices[lane].events.count { it is Event.Pick } }
                -1 -> s.actions.minBy { s.lanes[it].first().seats }
                else -> s.actions.random(rng)
            }
            path.add(i)
            s = choices[i].next
        }
        if (s.result == Result.WIN) wins[if (k < 0) strategies[k+5] else "随机$k"] = path.numbers()
    }
    return verdict(if (wins.isEmpty()) emptyList() else listOf("${wins.keys.first()}策略通关"), buildJsonObject {
        put("strategies", 5); put("seeds", 32); put("wins", JsonObject(wins))
    })
}

fun inspect(d: Draft, stage: String, budget: Int = 20000): Report {
    return when (stage) {
        "lint" -> {
            val decoded = try { parse(encode(d)) } catch (e: IllegalArgumentException) {
                return Report(Status.FAIL, "规格、布局或搭档不合法：${e.message}")
            }
            if (d.spec.design != null && construct(d.spec)?.level != d.level)
                return Report(Status.FAIL,"设计与生成布局不一致")
            if (decoded != d) Report(Status.FAIL, "车辆身份与车列不一致") else lint(d)
        }
        "replay" -> replay(d)
        "probe" -> probe(d.level)
        "prove" -> {
            // 先定位局部依赖，避免低预算被无关的初态查询先耗尽。
            val chainIntent = if (d.spec.variation()?.containsKey("chain") == true) checkIntent(d,budget) else null
            if (chainIntent != null && chainIntent.status != Status.PASS)
                return Report(chainIntent.status,chainIntent.reason,buildJsonObject { put("intent",chainIntent.evidence) })
            val original = prove(d,budget)
            if (original.status != Status.PASS || d.spec.design == null) original else {
                val intent = chainIntent ?: checkIntent(d,budget)
                Report(intent.status,intent.reason,JsonObject(original.evidence + ("intent" to intent.evidence)))
            }
        }
        else -> error("未知检查阶段：$stage")
    }
}
