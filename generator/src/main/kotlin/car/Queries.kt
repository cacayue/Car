package car

import com.cacayue.car.*
import com.cacayue.car.Result
import kotlinx.serialization.json.*

private fun String.number(label: String): Int =
    toIntOrNull()?.takeIf { it >= 0 } ?: throw IllegalArgumentException("$label 须为非负整数")

private fun Report.detail(prefix: List<Int>, state: State) = buildJsonObject {
    evidence.forEach { (k,v) -> put(k,v) }
    put("status", status.name)
    put("reason", reason)
    put("result", state.result.name)
    put("space", state.space)
    put("prefix", prefix.numbers())
    evidence["moves"]?.let { put("fullMoves", JsonArray(prefix.numbers() + it.jsonArray)) }
    if (status == Status.FAIL && state.result == Result.JAM) put("failure", "立即堵车")
}

internal fun investigate(d: Draft, args: List<String>): JsonObject {
    val mode = args.firstOrNull() ?: "branches"
    require(mode in listOf("order","opening","branches","rescue","first","swap","avoid","early","low","pair")) { "未知查询：$mode" }
    require(args.size <= if (mode in listOf("order","avoid","early","low","swap")) 4 else 3) { "查询参数过多" }
    val raw = args.getOrNull(1) ?: "-"
    val prefix = when {
        raw == "-" -> emptyList()
        raw.startsWith("@") -> {
            val n = raw.drop(1).number("证书手数")
            require(n <= d.moves.size) { "超出证书长度" }
            d.moves.take(n)
        }
        else -> raw.split(',').map { it.number("列号") }
    }
    require(mode != "opening" || prefix.isEmpty()) { "开局不能指定非空前缀" }
    val budget = args.getOrNull(2)?.number("预算") ?: if (mode == "opening") 2000 else 20000
    val value = args.getOrNull(3)
    val states = mutableListOf(d.level.start())
    var reserved = false
    for ((index,lane) in prefix.withIndex()) {
        val before = states.last()
        val turn = requireNotNull(before.step(lane)) { "第${index+1}手列号$lane 非法或不可出车" }
        reserved = reservesPair(before, turn)
        states += turn.next
    }
    val s = states.last()
    fun verdict(state: State, moves: List<Int>, report: Report = query(state,budget)) = buildJsonObject {
        report.detail(moves,state).forEach { (k,v) -> put(k,v) }
        if (report.status == Status.FAIL && state.result == Result.PLAY) put("failure", "延迟失败")
    }
    return buildJsonObject {
        put("id", d.spec.id); put("linked", d.spec.linked); put("mode", mode)
        put("prefix", prefix.numbers()); put("budget", budget)
        when (mode) {
            "opening","branches" -> {
                val choices = Choices(s)
                val reports = mutableMapOf<Int,Report>()
                put("result", s.result.name)
                put("branches", buildJsonArray {
                    for (lane in s.actions) {
                        val next = choices[lane].next
                        val left = minOf(lane, s.lanes[lane].first().partner ?: lane)
                        val report = reports.getOrPut(left) { query(next,budget) }
                        add(JsonObject(verdict(next,prefix + lane,report) + ("lane" to JsonPrimitive(lane))))
                    }
                })
            }
            "first" -> {
                // 可赢前缀向前封闭。只在已证明可赢与无解的边界之间二分。
                var lo = -1
                var hi = prefix.size + 1
                val checks = mutableListOf<JsonObject>()
                while (lo + 1 < hi) {
                    val i = if (hi > prefix.size) prefix.size else (lo + hi) / 2
                    val report = query(states[i],budget)
                    checks += verdict(states[i],prefix.take(i),report)
                    if (report.status == Status.UNKNOWN) break
                    if (report.status == Status.PASS) lo = i else hi = i
                }
                put("checks", JsonArray(checks))
                put("status", when {
                    lo + 1 < hi -> "UNKNOWN"
                    hi > prefix.size -> "PASS"
                    else -> { put("firstIrrecoverable",hi); "FAIL" }
                })
            }
            "swap" -> {
                val lanes = requireNotNull(value) { "换序须指定两列 a,b" }.split(',').map { it.number("列号") }
                require(lanes.size == 2 && lanes.distinct().size == 2 && lanes.all { it in s.lanes.indices }) { "须指定两列不同的有效列号" }
                put("orders", buildJsonArray {
                    for (order in listOf(lanes,lanes.reversed())) {
                        val after = s.step(order[0])?.next?.step(order[1])?.next
                        add(buildJsonObject {
                            put("order",order.numbers()); put("legal",after != null)
                            if (after != null) put("answer",verdict(after,prefix + order))
                        })
                    }
                })
            }
            "rescue" -> put("answer",verdict(s,prefix))
            else -> {
                val report = when (mode) {
                    "order" -> {
                        val pair = requireNotNull(value) { "须指定两个机制" }.split(',')
                        require(prefix.isEmpty() && pair.size == 2 && pair.distinct().size == 2 &&
                            pair.all { it in listOf("M01","M03","M05","M07","M08","M11") }) { "从初态指定两个不同机制" }
                        put("order",value)
                        search(s,budget,order=pair)
                    }
                    "avoid" -> {
                        val name = value ?: d.spec.mechanism
                        require(name in listOf("M01","M03","M05","M07","M08","M11")) { "不支持绕过 $name" }
                        search(s,budget,avoid = name,reservedAtStart = reserved && name == "M11")
                    }
                    "pair" -> search(s,budget,reservedAtStart = reserved,requirePair = true)
                    "low" -> query(s,budget,limit = value?.number("险步上界") ?: d.spec.target)
                    else -> {
                        val by = requireNotNull(value) { "须指定收尾截止手数" }.number("截止手数")
                        require(by > s.steps) { "截止手须在前缀后" }
                        put("autoBy",by)
                        search(s,budget,autoBy = by)
                    }
                }
                put("answer",report.detail(prefix,s))
            }
        }
    }
}
