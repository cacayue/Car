package car

import com.cacayue.car.*
import com.cacayue.car.Result
import kotlinx.serialization.json.*

// 将两条线路余下的内层车作为路障，开层车归属是两题唯一的差别。
private fun routeGate(d: Draft, states: List<State>, i: Int, a: Int, b: Int, good: Int): Level {
    val before = states[i]
    val queues = before.level.lanes.mapIndexed { lane,q -> q.dropLast(before.lanes[lane].size).toMutableList() }
    queues[good].add(before.lanes[a].first())
    val rest = (i+1..d.moves.lastIndex).map { j -> states[j].lanes[d.moves[j]].first() }.toMutableList()
    for (lane in listOf(a,b)) {
        val wait = rest.lastOrNull { it.color >= 3 && it.index > 0 } ?: return d.level
        queues[lane].add(wait)
        rest.remove(wait)
    }
    for (c in rest) queues[if (c.lane == b) a else c.lane].add(c)
    return d.level.copy(lanes=queues.mapIndexed { lane,q ->
        q.mapIndexed { index,c -> c.copy(lane=lane,index=index) }
    })
}

private fun contrast(d: Draft): JsonObject? {
    val states = d.moves.runningFold(d.level.start()) { s,lane -> s.step(lane)!!.next }
    for (i in d.moves.indices.reversed()) {
        val before = states[i]
        if (before.space != 1 || before.cells.filter { it >= 0 }.distinct().size < 3) continue
        val choices = Choices(before)
        if (choices[d.moves[i]].next.space < 2) continue
        val a = d.moves[i]
        if (before.lanes[a].first().index == 0 || i < (d.moves.size / 4)) continue
        val prefix = d.moves.take(i)
        for (b in choices.lanes) {
            if (b == a || before.lanes[b].first().index == 0) continue

                val out = mutableListOf<JsonObject>()
                for (good in listOf(a,b)) {
                    val bad = if (good == a) b else a
                    val level = routeGate(d,states,i,a,b,good)
                    if (level === d.level) break
                val at = prefix.fold(level.start()) { s,lane -> s.step(lane)!!.next }
                if (at.step(bad)?.next?.result != Result.JAM || at.actions.any { it != good && at.step(it)!!.next.result != Result.JAM }) break
                val results = at.actions.associateWith { query(at.step(it)!!.next,20000) }
                if (results.any { (lane,r) -> r.status != if (lane == good) Status.PASS else Status.FAIL }) break
                val side = Draft(d.spec,level,prefix + good + results.getValue(good).evidence.ints("moves"))
                val evidence = evaluate(side)
                if (evidence.status != Status.PASS) break
            out.add(buildJsonObject {
                put("draft",encode(side)); put("step",i+1); put("good",good); put("bad",bad)
                put("wrong",(prefix+bad).numbers()); put("result",at.step(bad)!!.next.result.name)
                put("proof",evidence.evidence)
                putJsonObject("branches") {
                    results.forEach { (lane,r) -> putJsonObject(lane.toString()) {
                        put("status",r.status.name); put("evidence",r.evidence)
                    } }
                }
            })
        }
        if (out.size == 2) return buildJsonObject {
            put("schema",1); put("clue","将${before.level.colors[before.lanes[a].first().color]}车从第${a+1}列移至第${b+1}列")
            put("sides",JsonArray(out))
        }
        }
    }
    return null
}

internal fun specimens(seed: UInt) {
    for (shape in listOf("S03","S04","S08")) for (goal in listOf("M01","M07")) {
        val id = (11..100).first { val s = specFor(it,seed,0,false); skeleton(s)==shape && s.mechanism==goal }
        var found = false
        for (attempt in 0..99) {
            val sides = mutableListOf<JsonObject>()
            for (linked in listOf(false,true)) {
                val spec = specFor(id,seed,attempt,linked)
                val draft = construct(spec,reversal=true)
                val report = draft?.let { inspect(it,"replay") }
                val pair = if (draft != null) contrast(draft) else null
                if (pair == null) {
                    System.err.println(buildJsonObject {
                        put("spec",spec.json()); put("reason",when (report?.status) {
                            null -> "构造失败"
                            Status.PASS -> "无通过双向复核的反转"
                            else -> report.reason
                        })
                    })
                    break
                }
                sides.add(pair)
            }
            if (sides.size == 2) {
                println(buildJsonObject {
                    put("schema",1); put("skeleton",shape); put("goal",goal); put("id",id)
                    put("attempt",attempt); put("layouts",JsonArray(sides))
                })
                found = true
                break
            }
        }
        check(found) { "$shape $goal：100次未获得双套反转" }
    }
}
