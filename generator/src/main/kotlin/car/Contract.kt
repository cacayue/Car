package car

import com.cacayue.car.*
import kotlinx.serialization.json.*

data class Spec(val id: Int, val seed: UInt, val attempt: Int, val linked: Boolean,
                val target: Int, val mechanism: String, val design: JsonObject? = null)
data class Draft(val spec: Spec, val level: Level, val moves: List<Int>)
enum class Status { PASS, FAIL, UNKNOWN }
data class Report(val status: Status, val reason: String, val evidence: JsonObject = JsonObject(emptyMap()))

private val minimum = listOf(2, 3, 4, 5, 6, 7, 8, 9, 10, 12)

fun targetFor(id: Int): Int {
    require(id in 1..10000) { "关号须在 1–10000" }
    return minimum.getOrElse(id - 1) { 12 }
}

fun specFor(id: Int, seed: UInt, attempt: Int, linked: Boolean): Spec {
    require(attempt in 0..99) { "尝试号须在 0–99" }
    val mechanism = focus(id,seed,linked)
    return Spec(id, seed, attempt, linked, targetFor(id), mechanism)
}

fun Spec.json() = buildJsonObject {
    put("schema", 1); put("template", if (design == null) 4 else 5); design?.let { put("design",it) }; put("chapter", (id - 1) / 100 + 1)
    put("skeleton", skeleton(this@json)); put("phase", phase(id))
    put("run", if (design == null) "v6-t4-$seed" else "v6-t5-$seed")
    put("id", id); put("seed", seed.toLong()); put("attempt", attempt)
    put("linked", linked); put("target", target); put("mechanism", mechanism)
}

fun readSpec(o: JsonObject): Spec {
    val base = specFor(o.number("id"), o.getValue("seed").jsonPrimitive.content.toUInt(),
        o.number("attempt"), o.getValue("linked").jsonPrimitive.boolean)
    val spec = o["design"]?.let {
        val compiled = compileDesign(it.jsonObject)
        require(compiled.id == base.id && compiled.seed == base.seed)
        compiled.variant(base.attempt,base.linked)
    } ?: base
    require(o == spec.json()) { "设计规格与当前准入要求不符" }
    return spec
}

fun encode(d: Draft) = buildJsonObject {
    put("spec", d.spec.json())
    putJsonObject("level") {
        put("formatVersion", 2); put("generatorVersion", 5)
        put("campaignVersion", 6); put("rulesVersion", 2)
        put("seed", d.spec.seed.toLong())
        with(d.level) {
            put("id", id); put("width", width); put("height", height); put("parkingCount", slots)
            putJsonArray("palette") { colors.forEach { add(it) } }
            putJsonArray("cells") { cells.forEach { add(it) } }
            putJsonArray("lanes") {
                for (q in lanes) addJsonArray {
                    for (c in q) addJsonArray {
                        add(c.color); add(c.seats); c.partner?.let { add(it) }
                    }
                }
            }
        }
    }
    putJsonArray("moves") { d.moves.forEach { add(it) } }
}

fun parse(obj: JsonObject): Draft {
    val spec = readSpec(obj.getValue("spec").jsonObject)
    val data = obj.getValue("level").jsonObject
    require(data["seed"] == JsonPrimitive(spec.seed.toLong())) { "种子不一致" }
    return Draft(spec, decodeCandidateV6(data, spec.id), obj.ints("moves"))
}

val stages = listOf("lint", "replay", "probe", "prove")

fun evaluate(d: Draft): Report {
    val evidence = mutableMapOf<String, JsonElement>()
    for (stage in stages) {
        val report = inspect(d, stage)
        evidence[stage] = report.evidence
        if (report.status != Status.PASS) return report
    }
    return Report(Status.PASS, "通过全部单关检查", JsonObject(evidence))
}

// 单关最多一对搭档，左右入场次序不可互换。比较整列签名，不交换列内车辆。
fun fingerprint(l: Level): String {
    fun normalized(mirror: Boolean) = buildString {
        val names = mutableMapOf<Int,Int>()
        fun index(c: Int) = if (c < 0) -1 else names.getOrPut(c) { names.size }
        append("${l.width}x${l.height}/${l.slots}:")
        for (i in l.cells.indices) {
            val cell = if (mirror) i + l.width - 1 - 2 * (i % l.width) else i
            append(index(l.cells[cell])).append(',')
        }
        val columns = l.lanes.map { q ->
            q.joinToString(";") { c ->
                val role = c.partner?.compareTo(c.lane) ?: 0
                "${index(c.color)}:${c.seats}:$role"
            }
        }
        append(columns.sorted().joinToString("|"))
    }
    return minOf(normalized(false),normalized(true))
}
