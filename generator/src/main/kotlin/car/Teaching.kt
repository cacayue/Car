package car

import com.cacayue.car.*
import com.cacayue.car.Result
import kotlinx.serialization.json.*

internal fun assessRoute(d: Draft, budget: Int, collect: ((Int, Int, Report) -> Unit)? = null): JsonObject {
    val replay = inspect(d,"replay").evidence
    require(replay["win"]?.jsonPrimitive?.boolean == true) { "须提供完整清场路线" }
    val manual = (replay["autoFrom"]?.jsonPrimitive?.intOrNull ?: (d.moves.size + 1)) - 1
    var state = d.level.start()
    val signatures = mutableListOf<List<Int>?>()
    val delayed = mutableListOf<Int>()
    val unique = mutableListOf<Int>()
    val mustSwitch = mutableListOf<Int>()
    var unknown = 0
    val frames = buildJsonArray {
        for (i in 0 until manual) {
            val choices = Choices(state)
            val results = choices.lanes.associateWith { lane ->
                val next = choices[lane].next
                if (next.result == Result.JAM) "JAM" else query(next,budget).also { collect?.invoke(i,lane,it) }.status.name
            }
            val wins = results.filterValues { it == "PASS" }.keys
            val losses = results.filterValues { it == "FAIL" || it == "JAM" }.keys
            unknown += results.values.count { it == "UNKNOWN" }
            val decision = wins.isNotEmpty() && losses.isNotEmpty()
            signatures.add(if (decision) (0..4).map { if (it in wins) 1 else if (it in losses) -1 else 0 } else null)
            if ("FAIL" in results.values) delayed.add(i+1)
            if (decision && wins.size == 1) unique.add(i+1)
            if (i > 0 && d.moves[i-1] in losses) mustSwitch.add(i+1)
            addJsonObject {
                put("step",i+1)
                putJsonObject("columns") { results.forEach { (lane,status) -> put((lane+1).toString(),status) } }
            }
            state = choices[d.moves[i]].next
        }
    }
    fun segments(start: Int) = (start until manual).count {
        signatures[it] != null && (it == start || signatures[it] != signatures[it-1])
    }
    return buildJsonObject {
        put("moves",d.moves.numbers()); put("manual",manual); put("unknown",unknown); put("frames",frames)
        if (unknown > 0) {
            put("status","UNKNOWN")
        } else {
            val total = segments(0)
            val late = segments(manual/2)
            val tail = manual - signatures.indexOfLast { it != null } - 1
            val issues = buildList {
                if (total !in 1..2) add("全程段数")
                if (late < 1) add("后半程缺段")
                if (delayed.isNotEmpty()) add("延迟失败")
                if (tail > 12) add("尾长")
            }
            put("segments",total); put("late",late); put("tail",tail)
            put("tailShare",tail.toDouble()/manual)
            put("delayed",delayed.numbers()); put("unique",unique.numbers()); put("mustSwitch",mustSwitch.numbers())
            putJsonArray("issues") { issues.forEach { add(it) } }
            put("status",if (issues.isEmpty()) "PASS" else "FAIL")
        }
    }
}

internal fun teaching(d: Draft, budget: Int): JsonObject = buildJsonObject {
    require(d.spec.id in 1..10 && budget in 0..20000)
    put("schema",1); put("spec",d.spec.json()); put("budget",budget)
    put("certificate",assessRoute(d,budget))
    val hint = query(d.level.start(),2000)
    if (hint.status == Status.PASS) put("hint",assessRoute(d.copy(moves=hint.evidence.ints("moves")),budget))
    else putJsonObject("hint") { put("status",hint.status.name); put("reason",hint.reason) }
}
