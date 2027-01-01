package car

import com.cacayue.car.*
import kotlinx.serialization.json.*

// 允许变化标识和先露出的颜色不同，其余设计、种子和尝试号必须一致。
private fun Spec.windowSource(): Spec {
    val v = variation()!!
    val vehicles = v.getValue("vehicles").jsonObject
    val common = JsonObject((v - "id") + ("vehicles" to JsonObject(vehicles - "first")))
    return copy(design = JsonObject(design!! + ("variation" to common)))
}

private fun swappedRows(a: Level, b: Level, diff: List<Int>): Boolean {
    if (diff.size != 8) return false
    val rows = diff.groupBy { it / a.width }.values.toList()
    if (rows.size != 2 || rows.any { it.size != 4 }) return false
    val (top, bottom) = rows
    return top.map { a.cells[it] }.distinct().size == 1 && top.zip(bottom).all { (i, j) ->
        i % a.width == j % a.width && setOf(a.cells[i], a.cells[j]) == setOf(1, 2) &&
            b.cells[i] == a.cells[j] && b.cells[j] == a.cells[i]
    }
}

private class WindowBranches(state: State, prefix: List<Int>, budget: Int) {
    val wins = mutableSetOf<Int>()
    var unknown = false
    val evidence = buildJsonObject {
        val choices = Choices(state)
        putJsonArray("branches") {
            for (lane in choices.lanes) {
                val next = choices[lane].next
                val report = query(next, budget)
                if (report.status == Status.UNKNOWN) unknown = true
                val moves = if (report.status == Status.PASS) {
                    wins += lane
                    prefix + lane + report.evidence.ints("moves")
                } else emptyList()
                addJsonObject {
                    put("lane", lane)
                    put("status", report.status.name)
                    put("moves", moves.numbers())
                    put("result", next.result.name)
                    put("nodes", report.evidence.getValue("nodes"))
                }
            }
        }
    }
}

internal fun contrastGroup(rows: List<Draft>, budget: Int): Report {
    fun reject(reason: String) = Report(Status.FAIL, reason)
    if (rows.size != 4) return reject("需要 A基础、A绑定、B基础、B绑定 四条候选")
    val prefixes = mutableListOf<List<Int>>()
    for ((i, d) in rows.withIndex()) {
        val base = rows[i / 2 * 2].spec
        if (d.spec.design?.get("schema") != JsonPrimitive(3) ||
            d.spec != base.variant(base.attempt, i % 2 == 1))
            return reject("第${i + 1}条设计来源或布局顺序不符")
        val admission = evaluate(d)
        if (admission.status != Status.PASS)
            return admission.copy(reason = "第${i + 1}条未通过准入：${admission.reason}")
        val index = windowIndex(d) ?: return reject("第${i + 1}条证书缺少开门决策")
        val auto = admission.evidence.getValue("replay").jsonObject["autoFrom"]?.jsonPrimitive?.intOrNull
        if (index !in d.moves.indices || (auto != null && index + 1 >= auto))
            return reject("决策不在玩家操作段")
        prefixes.add(d.moves.take(index))
    }
    if (rows[0].spec.windowSource() != rows[2].spec.windowSource())
        return reject("两题除开门次序外的来源不一致")

    val layouts = mutableListOf<JsonObject>()
    var unknown = false
    var shared = false
    var empty = false
    var unchanged = false
    for (i in 0..1) {
        val a = rows[i].level
        val b = rows[i + 2].level
        val prefix = prefixes[i]
        if (prefix != prefixes[i + 2] || a.copy(cells = b.cells) != b)
            return reject("两题的决策前缀、车队或停车资源不同")
        val diff = a.cells.indices.filter { a.cells[it] != b.cells[it] }
        // 相同条件也要查完，给编辑留下共同胜路。
        if (diff.isEmpty()) unchanged = true
        else if (!swappedRows(a, b, diff)) return reject("变化超出黄粉两行色窗")

        fun replay(level: Level) = prefix.fold(level.start()) { state, lane -> state.step(lane)!!.next }
        val left = replay(a)
        val right = replay(b)
        if (left.space != 1 || left.parked != right.parked || left.lanes != right.lanes ||
            left.cells.indices.filter { left.cells[it] != right.cells[it] } != diff)
            return reject("前缀结算后停车资源、车队或色窗不符")
        val x = WindowBranches(left, prefix, budget)
        val y = WindowBranches(right, prefix, budget)
        val common = x.wins.intersect(y.wins)
        unknown = unknown || x.unknown || y.unknown
        shared = shared || common.isNotEmpty()
        empty = empty || x.wins.isEmpty() || y.wins.isEmpty()
        layouts.add(buildJsonObject {
            put("linked", i == 1)
            put("prefix", prefix.numbers())
            put("a", x.evidence)
            put("b", y.evidence)
            put("common", common.toList().numbers())
        })
    }
    val evidence = buildJsonObject { put("layouts", JsonArray(layouts)) }
    return when {
        shared -> Report(Status.FAIL, "存在共同胜列", evidence)
        unknown -> Report(Status.UNKNOWN, "分支预算耗尽，反转未决", evidence)
        empty -> Report(Status.FAIL, "存在无胜列的决策窗", evidence)
        unchanged -> Report(Status.FAIL, "开门条件未改变", evidence)
        else -> Report(Status.PASS, "基础与绑定布局的可赢动作均非空且互斥", evidence)
    }
}
