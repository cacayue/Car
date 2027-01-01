package car

import com.cacayue.car.*
import com.cacayue.car.Result
import kotlinx.serialization.json.*

// 只在已证无解的后继上按层找最早可观察失败，不把超预算当作堵车。
private fun distance(start: State, budget: Int): Int? {
    val todo = ArrayDeque<State>()
    todo.add(start)
    repeat(budget) {
        val s = todo.removeFirst()
        val choices = Choices(s)
        for (lane in choices.lanes) {
            val next = choices[lane].next
            if (next.result == Result.JAM) return next.steps-start.steps
            todo.add(next)
        }
    }
    return null
}

private fun burden(d: Draft, budget: Int): JsonObject {
    val answers = mutableMapOf<Pair<Int,Int>,Report>()
    val route = assessRoute(d,budget) { i,lane,report -> answers[i to lane] = report }
    val moves = route.ints("moves").take(route.number("manual"))
    var state = d.level.start()
    val colors = mutableListOf<Int>()
    val mixed = mutableListOf<Int>()
    val labels = mutableMapOf<Int,Int>()
    var dry = 0
    var longestDry = 0
    val counts = mutableMapOf<String,Int>()
    var firstLoss: Int? = null
    fun run(items: List<Int>): Int {
        var length = 0
        return items.indices.maxOfOrNull { i ->
            length = if (i > 0 && items[i] == items[i-1]) length+1 else 1
            length
        } ?: 0
    }
    val frames = buildJsonArray {
        for ((i,lane) in moves.withIndex()) {
            val choices = Choices(state)
            val turn = choices[lane]
            colors += turn.events.filterIsInstance<Event.Enter>().map { it.car.color }
            dry = if (turn.events.any { it is Event.Pick }) 0 else dry+1
            longestDry = maxOf(longestDry,dry)
            val frame = route.getValue("frames").jsonArray[i].jsonObject
            val columns = frame.getValue("columns").jsonObject
            val wins = columns.filterValues { it.jsonPrimitive.content == "PASS" }.keys
            val best = wins.maxOfOrNull { choices[it.toInt()-1].next.space }
            val loss = columns.values.any { it.jsonPrimitive.content in listOf("FAIL","JAM") }
            if (loss && firstLoss == null) firstLoss = i+1
            if (loss && wins.isNotEmpty()) mixed.add(i+1)
            addJsonObject {
                frame.forEach { (k,v) -> put(k,v) }
                put("space",state.space)
                putJsonObject("feedback") {
                    for ((key,value) in columns) {
                        val status = value.jsonPrimitive.content
                        counts[status] = counts.getOrDefault(status,0)+1
                        val action = key.toInt()-1
                        val next = choices[action].next
                        putJsonObject(key) {
                            put("free",next.space)
                            if (status == "JAM") put("distance",0)
                            if (status == "FAIL") put("distance",JsonPrimitive(distance(next,budget)))
                            if (status == "PASS" && next.space < best!!) {
                                put("cost",best-next.space)
                                val suffix = answers.getValue(i to action).evidence.ints("moves")
                                put("rescue",(moves.take(i)+action+suffix).numbers())
                                var at = next
                                var peak = at.space
                                var restored: Int? = null
                                for ((j,m) in suffix.withIndex()) {
                                    at = at.step(m)!!.next
                                    peak = minOf(peak,at.space)
                                    if (restored == null && at.space >= state.space) restored = j+1
                                }
                                put("restoreWitness",JsonPrimitive(restored))
                                put("peakOccupiedStable",d.level.slots-peak)
                            }
                        }
                    }
                }
            }
            state = turn.next
        }
    }
    return buildJsonObject {
        route.forEach { (k,v) -> put(k,v) }
        put("frames",frames)
        putJsonObject("counts") { counts.forEach { (k,v) -> put(k,v) } }
        put("opening",moves.take(12).map { labels.getOrPut(it) { labels.size } }.numbers())
        put("switches",moves.zipWithNext().count { it.first != it.second })
        put("firstSwitch",JsonPrimitive(moves.indices.firstOrNull { moves[it] != moves.first() }?.plus(1)))
        put("laneRun",run(moves)); put("colorRun",run(colors)); put("dryRun",longestDry)
        if (route.number("unknown") == 0 && moves.isNotEmpty()) {
            put("firstLoss",JsonPrimitive(firstLoss)); put("critical",mixed.numbers())
            put("lateCritical",mixed.count { it > moves.size/2 })
            put("winShare",counts.getOrDefault("PASS",0).toDouble()/counts.values.sum())
            if (route.number("segments") > 0) put("movesPerSegment",moves.size.toDouble()/route.number("segments"))
        }
    }
}

internal fun study(d: Draft, budget: Int): JsonObject {
    require(d.spec.id in 1..10 && budget in 0..20000)
    val hint = query(d.level.start(),2000)
    val openings = investigate(d,listOf("opening","-",budget.toString())).getValue("branches").jsonArray
    val routes = openings.map { it.jsonObject }.filter { "fullMoves" in it }.map {
        val lane = it.number("lane")
        val partner = d.level.lanes[lane].first().partner ?: lane
        listOf(minOf(lane,partner)) + it.ints("moves")
    }.distinct()
    return buildJsonObject {
        put("schema",1); put("kind","study"); put("spec",d.spec.json()); put("budget",budget)
        put("openings",openings); put("routeLowerBound",routes.size)
        put("certificate",burden(d,budget))
        val suggested = if (hint.status == Status.PASS) hint.evidence.ints("moves") else null
        if (suggested != null) put("hint",burden(d.copy(moves=suggested),budget))
        else putJsonObject("hint") { put("status",hint.status.name); put("reason",hint.reason) }
        putJsonArray("alternatives") {
            for (moves in routes) if (moves != d.moves && moves != suggested)
                add(assessRoute(d.copy(moves=moves),budget))
        }
        putJsonObject("capacities") {
            d.level.lanes.flatten().groupingBy { it.seats }.eachCount().forEach { (n,c) -> put(n.toString(),c) }
        }
        put("causalStatus","UNKNOWN")
    }
}
