package car

import com.cacayue.car.*
import com.cacayue.car.Result
import kotlinx.serialization.json.*

internal fun JsonObject.fields(vararg names: String) {
    val expected = names.toSet()
    require(keys == expected) { "缺失 ${expected-keys}，未知字段 ${keys-expected}" }
}

private fun JsonObject.names(key: String) = getValue(key).jsonArray.map {
    require(it.jsonPrimitive.isString)
    it.jsonPrimitive.content
}

internal fun compileDesign(input: JsonObject): Spec {
    input.fields("schema","id","seed","prototype","variation")
    val windows = input["schema"] == JsonPrimitive(3)
    val graph = windows || input["schema"] == JsonPrimitive(2)
    require(graph || input["schema"] == JsonPrimitive(1)) { "设计版本不支持" }
    val p = input.getValue("prototype").jsonObject
    val v = input.getValue("variation").jsonObject
    if (windows) {
        p.fields("id","version","events","required","choice")
        val chain = v["chain"]
        if (chain == null) v.fields("id","version","space","depth","vehicles")
        else {
            v.fields("id","version","space","depth","vehicles","chain")
            compileChain(chain.jsonObject)
        }
        require(p["choice"] == JsonPrimitive("visible-window")) { "暂不支持该选择关系" }
        compileWindows(v.getValue("vehicles").jsonObject)
    } else {
        p.fields("id","version","events","required")
        v.fields("id","version",if (graph) "space" else "shape","depth")
    }
    for (item in listOf(p,v)) {
        val name = item.getValue("id").jsonPrimitive
        require(name.isString && name.content.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "设计标识无效" }
        require(item.number("version") > 0 && item["version"] == JsonPrimitive(item.number("version")))
    }
    val events = p.names("events")
    val required = p.names("required")
    require(events.isNotEmpty() && events.distinct() == events && required.distinct() == required)
    require(events.containsAll(required) && events.all { it in setOf("M01","M03","M05","M07","M08") }) { "不支持的机制或必需项未声明" }
    val id = input.number("id")
    val seed = input.getValue("seed").jsonPrimitive.content.toUInt()
    require(input["id"] == JsonPrimitive(id) && input["seed"] == JsonPrimitive(seed.toLong()))
    val spec = specFor(id,seed,0,false)
    if (windows) require(spec.mechanism == "M01" && events == listOf("M01")) { "双窗暂只支持借位开门" }
    require(id != 1) { "固定小屋不支持改图" }
    if (graph) {
        Space.compile(v.getValue("space").jsonObject)
    } else {
        val shape = v.getValue("shape").jsonPrimitive
        require(shape.isString && shape.content.matches(Regex("S0[1-8]"))) { "不支持的骨架" }
    }
    val depth = v.number("depth")
    require(v["depth"] == JsonPrimitive(depth) && depth in 1..3 && (spec.mechanism != "M05" || depth == 3)) { "等待深度与入口约束冲突" }
    return spec.copy(design=input)
}

internal fun Spec.variant(n: Int, paired: Boolean) =
    specFor(id,seed,n,paired).copy(design=design)

internal fun Spec.variation() = design?.getValue("variation")?.jsonObject

internal fun capacityChoice(s: State, t: Turn): Boolean {
    if (s.space != 1 || t.next.result == Result.JAM) return false
    val car = t.events.filterIsInstance<Event.Enter>().singleOrNull()?.car ?: return false
    if (t.events.filterIsInstance<Event.Leave>().singleOrNull()?.car?.order != car.order) return false
    return s.actions.any {
        val other = s.lanes[it].first()
        other.color == car.color && other.seats > car.seats && s.step(it)!!.next.result == Result.JAM
    }
}

internal fun checkIntent(d: Draft, budget: Int): Report {
    val p = d.spec.design!!.getValue("prototype").jsonObject
    val missing = p.names("events").toMutableSet()
    val evidence = mutableMapOf<String,JsonElement>()
    d.spec.space()?.let {
        evidence["space"] = it.evidence(d.level) ?: return Report(Status.FAIL,"区域图与实际花心不符")
    }
    val replay = inspect(d,"replay").evidence
    if (replay["win"] != JsonPrimitive(true)) return Report(Status.FAIL,"设计证书无法清场")
    val auto = replay["autoFrom"]?.jsonPrimitive?.intOrNull ?: Int.MAX_VALUE
    if (d.spec.windowColor != null) {
        val i = windowIndex(d) ?: return Report(Status.FAIL,"未兑现双窗队首与释放依赖")
        if (i + 2 >= auto) return Report(Status.FAIL,"双窗进入自动接管")
        d.spec.variation()?.get("chain")?.let {
            val chain = checkChain(d,i,it.jsonObject,budget)
            evidence["chain"] = chain.evidence
            if (chain.status != Status.PASS) return chain.copy(evidence=JsonObject(evidence))
        }
        val bypass = query(d.level.start(),budget,avoid="window")
        evidence["windowPrefix"] = d.moves.take(i).numbers()
        evidence["avoidWindow"] = JsonObject(bypass.evidence + ("status" to JsonPrimitive(bypass.status.name)))
        if (bypass.status == Status.UNKNOWN) return Report(Status.UNKNOWN,"双窗绕过未决",JsonObject(evidence))
    }
    var state = d.level.start()
    for ((i,lane) in d.moves.withIndex()) {
        if (i+1 >= auto) break
        val options = Choices(state)
        val turn = options[lane]
        if (options.jam != null) for (event in missing.toList()) {
            if (!matches(event,state,turn)) continue
            val bad = if (event != "M03") options.jam!! else options.lanes.first {
                val a = state.lanes[it].first()
                val b = state.lanes[lane].first()
                a.color == b.color && a.seats > b.seats && options[it].next.result == Result.JAM
            }
            evidence[event] = buildJsonObject {
                put("prefix",d.moves.take(i).numbers()); put("good",lane); put("jam",bad)
            }
            missing.remove(event)
        }
        state = turn.next
        if (missing.isEmpty()) break
    }
    if (missing.isNotEmpty()) return Report(Status.FAIL,"缺少末位对照：$missing",JsonObject(evidence))
    for (event in p.names("required")) {
        val bypass = query(d.level.start(),budget,avoid=event)
        evidence["avoid$event"] = JsonObject(bypass.evidence + ("status" to JsonPrimitive(bypass.status.name)))
        if (bypass.status != Status.FAIL) return Report(
            if (bypass.status == Status.UNKNOWN) Status.UNKNOWN else Status.FAIL,
            "$event 绕过查询：${bypass.reason}",JsonObject(evidence))
    }
    return Report(Status.PASS,"设计约束成立",JsonObject(evidence))
}

// 同色大车提前到另一列的可见队首，仍在证书原时刻出发。
// 只移动单车，不能越过目标列下一次派车；实际结算决定是否形成容量选择。
internal fun arrangeCapacity(d: Draft): Draft? {
    if (d.spec.design?.getValue("prototype")?.jsonObject?.names("events")?.contains("M03") != true) return d
    var state = d.level.start()
    val entries = d.moves.map { lane ->
        val turn = state.step(lane)!!
        state = turn.next
        turn.events.filterIsInstance<Event.Enter>().map { it.car }
    }
    state = d.level.start()
    for ((i,lane) in d.moves.withIndex()) {
        val before = state
        val turn = before.step(lane)!!
        state = turn.next
        if (before.space != 1 || state.space != 1) continue
        if (capacityChoice(before,turn)) return d
        val small = entries[i].singleOrNull() ?: continue
        for (j in i+1 until entries.size) {
            val big = entries[j].singleOrNull() ?: continue
            if (big.seats <= small.seats) continue
            // 把本次收走的整组格作为同色前窗，保持内区拓扑及逐色容量。
            val window = turn.events.filterIsInstance<Event.Pick>().map { it.cell }
            if (window.size != small.seats || window.any { d.level.cells[it] != small.color ||
                    it / d.level.width >= 10 && it % d.level.width in 5..12 }) continue
            if (before.parked.any { it?.color == big.color }) continue
            for (to in d.level.lanes.indices) {
                if (to == big.lane || (i until j).any { k -> entries[k].any { it.lane == to } }) continue
                val queues = d.level.lanes.map { it.toMutableList() }
                queues[lane][small.index] = queues[lane][small.index].copy(color=big.color)
                queues[big.lane].removeAt(big.index)
                queues[to].add(queues[to].size-before.lanes[to].size,big.copy(order=0))
                val cells = d.level.cells.toMutableList()
                window.forEach { cells[it] = big.color }
                val level = d.level.copy(cells=cells,lanes=queues.mapIndexed { l,q ->
                    q.mapIndexed { n,c -> c.copy(lane=l,index=n) }
                })
                var at = level.start()
                val moves = d.moves.toMutableList().apply { set(j,to) }
                var matched = false
                for ((k,m) in moves.withIndex()) {
                    val action = at.step(m) ?: break
                    if (k == i) {
                        matched = capacityChoice(at,action)
                        if (!matched) break
                    }
                    at = action.next
                }
                if (matched && at.result == Result.WIN && at.steps == moves.size)
                    return d.copy(level=level,moves=moves)
            }
        }
    }
    return null
}
