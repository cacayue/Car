package car

import com.cacayue.car.step
import kotlinx.serialization.json.*

// 两套独立分组：完全结构与可观察的决策节奏。后者只提示人工复审。
internal fun strategy(input: Sequence<Draft>): Sequence<JsonObject> = sequence {
    val structures = mutableMapOf<String,Int>()
    val openings = mutableMapOf<JsonObject,Int>()
    val tactics = mutableMapOf<JsonObject,Int>()
    for ((index,d) in input.withIndex()) {
        val row = index+1
        val p = profile(d)
        val roles = p.getValue("opening").jsonArray.take(8)
        val resources = d.moves.take(8).runningFold(d.level.start()) { s,lane -> s.step(lane)!!.next }
        val opening = buildJsonObject {
            put("roles",JsonArray(roles)); put("free",resources.map { it.space }.numbers())
        }
        val window = d.spec.windowColor?.let { windowIndex(d) }
        val tactic = buildJsonObject {
            put("opening",opening)
            put("alternatives",p.getValue("otherChoices"))
            if (window != null) {
                val at = d.moves.take(window+1).fold(d.level.start()) { s,lane -> s.step(lane)!!.next }
                val next = Choices(at)
                put("outerOnOpeningLane",d.moves[window] == d.moves.first())
                put("innerGain",next[d.moves[window+1]].next.space-at.space)
                val outcomes = next.lanes.filter { it != d.moves[window+1] }.map {
                    val after = next[it].next
                    query(after,20000).status.name + ":" + after.space
                }
                put("recovery",JsonArray(outcomes.sorted().map(::JsonPrimitive)))
            }
        }
        yield(buildJsonObject {
            put("schema",1); put("row",row); put("spec",d.spec.json())
            put("structureGroup",structures.getOrPut(fingerprint(d.level)) { row })
            put("openingGroup",openings.getOrPut(opening) { row })
            put("strategyGroup",tactics.getOrPut(tactic) { row })
            put("observation",p.getValue("regions"))
            put("reasoning",p.getValue("links"))
            put("resource",opening.getValue("free"))
            put("choice",tactic)
            put("feedback",p.getValue("observed"))
            putJsonObject("operation") {
                for (k in listOf("laneRun","colorRun","tail","switch")) put(k,p.getValue(k))
            }
        })
    }
}
