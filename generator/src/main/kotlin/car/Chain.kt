package car

import com.cacayue.car.*
import com.cacayue.car.Result
import kotlinx.serialization.json.*

internal fun compileChain(chain: JsonObject) {
    chain.fields("before","after","release","recovery")
    require(chain["before"] == JsonPrimitive("outer") && chain["after"] == JsonPrimitive("inner")) {
        "目前仅支持外窗先于内窗"
    }
    require(chain.number("release") in 2..5 && chain["release"] == JsonPrimitive(chain.number("release"))) {
        "释放目标须为 2–5 个空位"
    }
    require(chain["recovery"] in listOf(JsonPrimitive("witness"),JsonPrimitive("exclusive"))) {
        "不支持的补救条件"
    }
}

internal fun checkChain(d: Draft, index: Int, chain: JsonObject, budget: Int): Report {
    val prefix = d.moves.take(index)
    val start = prefix.fold(d.level.start()) { s,lane -> s.step(lane)!!.next }
    val outer = d.moves[index]
    val inner = d.moves[index+1]
    val after = start.step(outer)!!.next
    val goal = chain.number("release")
    val direct = after.step(inner)!!.next
    val early = start.step(inner)!!.next
    val branches = mutableListOf<JsonObject>()
    val step = index+2
    fun report(status: Status, reason: String) = Report(status,"第${step}手：$reason",buildJsonObject {
        put("prefix",prefix.numbers()); put("outer",outer); put("inner",inner)
        put("early",early.result.name); put("release",goal); put("directStep",step)
        put("spaces",listOf(start.space,after.space,direct.space).numbers())
        put("alternatives",JsonArray(branches))
    })
    if (early.result != Result.JAM || direct.space < goal)
        return report(Status.FAIL,"提前出车未堵或内窗释放不足")
    var unknown = false
    var wins = 0
    var delayed = false
    for (lane in Choices(after).lanes) {
        if (lane == inner) continue
        val other = after.step(lane)!!.next
        val r = query(other,budget)
        branches += buildJsonObject {
            put("lane",lane); put("status",r.status.name); put("result",other.result.name)
            put("nodes",r.evidence.getValue("nodes")); put("space",other.space)
            when (r.status) {
                Status.UNKNOWN -> unknown = true
                Status.FAIL -> put("failure",if (other.result == Result.JAM) "立即堵车" else "延迟失败")
                Status.PASS -> {
                    wins++
                    val suffix = r.evidence.ints("moves")
                    val path = suffix.runningFold(other) { s,m -> s.step(m)!!.next }
                    check(path.last().result == Result.WIN)
                    val delay = path.indexOfFirst { it.space >= goal }
                    delayed = delayed || delay > 0
                    put("moves",(prefix + outer + lane + suffix).numbers())
                    put("releaseStep",step+delay); put("delay",delay)
                }
            }
        }
    }
    val exclusive = chain["recovery"] == JsonPrimitive("exclusive")
    return when {
        exclusive && wins > 0 -> report(Status.FAIL,"存在其他胜列")
        unknown -> report(Status.UNKNOWN,"第二次选择未决")
        !exclusive && !delayed -> report(Status.FAIL,"未见延迟释放的补救路线")
        else -> report(Status.PASS,"内窗依赖和补救条件成立")
    }
}
