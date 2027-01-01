package car

import kotlinx.serialization.json.*

// 仅供人工选样，不能改变 Selection 的结构去重结论。
fun reviewPatterns(input: Sequence<Draft>) {
    val groups = List(2) { mutableMapOf<String, MutableList<Int>>() }
    val seen = List(2) { mutableSetOf<Int>() }
    val shapes = List(2) { mutableSetOf<String>() }
    for ((spec, level, moves) in input) {
        val v = if (spec.linked) 1 else 0
        require(seen[v].add(spec.id)) { "重复关号 ${spec.id}" }
        val lanes = mutableMapOf<Int, Int>()
        val key = moves.take(12).joinToString("") { lanes.getOrPut(it) { lanes.size }.toString() }
        groups[v].getOrPut(key) { mutableListOf() }.add(spec.id)
        val mask = level.cells.map { if (it < 0) '.' else '#' }
        val image = mask.joinToString("")
        val mirror = mask.chunked(level.width).joinToString("") { it.reversed().joinToString("") }
        shapes[v].add(minOf(image, mirror))
    }
    require(seen.any { it.isNotEmpty() }) { "没有输入" }
    for (v in groups.indices) {
        val total = seen[v].size
        if (total == 0) continue
        val top = groups[v].entries.sortedWith(
            compareByDescending<Map.Entry<String,List<Int>>> { it.value.size }.thenBy { it.key }
        ).first()
        println(buildJsonObject {
            put("linked", v == 1); put("levels", total)
            put("silhouettes", shapes[v].size); put("openingPatterns", groups[v].size)
            put("mostCommon", top.key); put("count", top.value.size)
            put("fraction", top.value.size.toDouble() / total)
            put("examples", top.value.sorted().take(10).numbers())
        })
    }
}
