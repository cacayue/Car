package car

import com.cacayue.car.*
import com.cacayue.car.Result
import kotlinx.serialization.json.*

private fun Report.route(prefix: List<Int>) = buildJsonObject {
    put("status", status.name)
    put("reason", reason)
    evidence.forEach { (key, value) -> put(key, value) }
    if (status == Status.PASS) put("moves", (prefix + evidence.ints("moves")).numbers())
}

private fun Turn.trace() = buildJsonObject {
    put("space", next.space)
    put("result", next.result.name)
    put("actions", next.actions.numbers())
    putJsonArray("events") {
        for (e in events) {
            val car = when (e) {
                is Event.Enter -> e.car
                is Event.Pick -> e.car
                is Event.Leave -> e.car
                is Event.End -> continue
            }
            addJsonObject {
                put("type", when (e) {
                    is Event.Enter -> "enter"
                    is Event.Pick -> "pick"
                    else -> "leave"
                })
                put("order", car.order); put("color", car.color); put("seats", car.seats)
                if (e is Event.Pick) put("cell", e.cell)
            }
        }
    }
}

internal fun decisions(d: Draft, budget: Int = 20000): JsonObject {
    require(budget in 0..20000) { "查询预算须为0至20000" }
    val start = d.level.start()
    val states = d.moves.runningFold(start) { s, lane ->
        requireNotNull(s.step(lane)) { "第${s.steps + 1}手不可出车" }.next
    }
    require(states.last().result == Result.WIN) { "证书未清场" }
    val mechanisms = listOf("M01", "M03", "M05", "M07", "M08", "M11")
    val hits = mechanisms.associateWith { mutableListOf<Int>() }
    val decisions = (1..6).associate { "D0$it" to mutableListOf<Int>() }
    val combinations = (1..12).associate { "C" + it.toString().padStart(2, '0') to mutableListOf<Int>() }
    val frames = buildJsonArray {
        var reserved = false
        for ((i, lane) in d.moves.withIndex()) {
            val s = states[i]
            val choices = Choices(s)
            val turn = choices[lane]
            val step = i + 1
            val next = d.moves.getOrNull(step)
            val pair = turn.events.count { it is Event.Enter } == 2
            val release = reservesPair(s, turn)
            val observed = mechanisms.filter { matches(it, s, turn, reserved) }
            observed.forEach { hits.getValue(it).add(step) }
            reserved = release
            val head = s.lanes[lane].first()
            val alternatives = choices.lanes.filter { it != lane && it != head.partner }
            val capacity = alternatives.filter {
                val other = s.lanes[it].first()
                head.partner == null && other.partner == null &&
                    head.color == other.color && head.seats != other.seats
            }
            // 两手必须指向不相交的队首；同列及绑定的另一侧不能换序。
            val swap = next != null && next in s.actions && next != lane && next != head.partner &&
                s.lanes[next].first().partner != lane
            val same = swap && head.color == s.lanes[next!!].first().color &&
                head.partner == null && s.lanes[next].first().partner == null
            val route = "M05" in observed && alternatives.isNotEmpty()
            val borrow = "M01" in observed
            val chain = "M07" in observed
            val priority = "M08" in observed
            val use = "M11" in observed
            val ready = next != null && turn.next.lanes[next].first().partner != null &&
                s.lanes[next].firstOrNull()?.partner?.let { s.lanes[it].firstOrNull()?.partner == next } == true &&
                next != lane && s.lanes[next].first().partner != lane
            val resource = release && next != null && turn.next.lanes[next].first().partner != null
            val flags = listOf(route, capacity.isNotEmpty(), borrow, swap, priority || same, use)
            decisions.values.forEachIndexed { j, steps -> if (flags[j]) steps.add(step) }
            val reverse = if (swap) choices[next!!].next.step(lane) else null
            val reversedWin = reverse?.let { query(it.next, budget) }
            val patterns = listOf(
                chain && resource,
                borrow && next != null && matches("M05", turn.next, Choices(turn.next)[next]),
                reversedWin?.status == Status.PASS, pair && turn.events.count { it is Event.Leave } >= 2,
                capacity.isNotEmpty() && s.space == 1, same && capacity.contains(next),
                route && borrow, priority && chain,
                resource && ready, swap && reversedWin?.status == Status.FAIL,
                swap && choices[next!!].next.result == Result.JAM,
                swap && choices[next!!].next.result == Result.PLAY && reversedWin?.status == Status.FAIL
            )
            combinations.values.forEachIndexed { j, steps -> if (patterns[j]) steps.add(step) }
            addJsonObject {
                put("step", step); put("lane", lane); put("space", s.space)
                put("actions", s.actions.numbers()); put("capacity", capacity.numbers())
                put("turn", turn.trace())
                put("reservesPair", release); put("pairUsesRelease", resource)
                if (resource) putJsonObject("earlyPair") {
                    put("lane", next!!); put("status", "ILLEGAL"); put("ready", ready)
                    put("reason", if (ready) "搭档已齐，仅余一位" else "搭档尚未齐头，且仅余一位")
                }
                if (swap) putJsonObject("swap") {
                    put("first", next!!); put("firstTurn", choices[next].trace())
                    if (reverse == null) put("status", "ILLEGAL")
                    else {
                        put("secondTurn", reverse.trace())
                        reversedWin!!.route(d.moves.take(i) + next + lane).forEach { (key, value) -> put(key, value) }
                    }
                }
                if (chain || release || capacity.isNotEmpty() || borrow || route || priority) {
                    putJsonArray("alternatives") {
                        for (other in alternatives) addJsonObject {
                            val branch = choices[other]
                            put("lane", other); put("turn", branch.trace())
                            query(branch.next, budget).route(d.moves.take(i) + other).forEach { (key, value) -> put(key, value) }
                        }
                    }
                }
            }
        }
    }
    return buildJsonObject {
        put("budget",budget); put("spec", d.spec.json()); put("moves", d.moves.numbers())
        putJsonObject("decisions") { decisions.forEach { (id, steps) -> put(id, steps.numbers()) } }
        putJsonObject("combinations") { combinations.forEach { (id, steps) -> put(id, steps.numbers()) } }
        putJsonObject("mechanisms") {
            for ((id, steps) in hits) putJsonObject(id) {
                put("steps", steps.numbers())
                val bypass = query(start, budget, avoid = id)
                check(bypass.status != Status.FAIL || steps.isNotEmpty()) { "绕过查询与胜路矛盾：$id" }
                put("bypass", bypass.route(emptyList()))
                put("necessity", when (bypass.status) {
                    Status.PASS -> "BYPASSABLE"
                    Status.FAIL -> "REQUIRED"
                    Status.UNKNOWN -> "UNKNOWN"
                })
            }
        }
        put("frames", frames)
    }
}
