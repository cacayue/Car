package car

import kotlinx.serialization.json.*

// 固定内容和普通设计分开存储。原始证书与关卡来自同一份历史 Draft。
private val houseAsset by lazy {
    val stream = checkNotNull(Spec::class.java.getResourceAsStream("/house-v1.json"))
    val row = stream.bufferedReader().use { Json.parseToJsonElement(it.readText()).jsonObject }
    parse(row).also { require(skeleton(it.spec) == "HOUSE") }
}

internal fun fixedAsset(s: Spec): Draft {
    require(s.id == houseAsset.level.id && s.design == null)
    return houseAsset.copy(spec = s)
}

// 空位也先生成设计，再走与编辑输入相同的编译、见证和反例检查。
internal fun defaultTask(id: Int, seed: UInt): Spec {
    val slot = specFor(id,seed,0,false)
    val shape = skeleton(slot)
    if (shape == "HOUSE") return slot
    val event = slot.mechanism
    val depth = when (event) {
        "M05" -> 3
        "M01" -> 1
        else -> 2
    }
    return compileDesign(buildJsonObject {
        put("schema",1); put("id",id); put("seed",seed.toLong())
        putJsonObject("prototype") {
            put("id","gate-$event"); put("version",1)
            putJsonArray("events") { add(event) }
            putJsonArray("required") {}
        }
        putJsonObject("variation") {
            put("id","$shape-gate-d$depth"); put("version",1)
            put("shape",shape); put("depth",depth)
        }
    })
}
