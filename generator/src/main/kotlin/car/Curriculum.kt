package car

import kotlin.random.Random
import kotlinx.serialization.json.jsonPrimitive

private data class Lesson(val shape: String, val focus: String)
private val syllabus = listOf("M01", "M05", "M08", "M07")
private val decks = java.util.concurrent.ConcurrentHashMap<Pair<UInt,Int>, List<Lesson>>()

// 每章先分配覆盖配额，再抽取题目；不把尝试号、并发度或绑定开关混入课表。
private fun lesson(id: Int, seed: UInt): Lesson {
    val chapter = (id - 1) / 100
    val deck = decks.getOrPut(seed to chapter) {
        val rng = Random(seed.toInt() xor (chapter * 16777619))
        val palette = (1..8).map { "S0$it" }
        buildList {
            if (chapter == 0) {
                add(Lesson("HOUSE", "TUTORIAL"))
                listOf("M01","M05","M05","M07","M01","M05","M08","M01","M07")
                    .forEach { add(Lesson(palette.random(rng), it)) }
            }
            // 双位预留的集中练习仅占一轮。其后保留三类可交错路径，
            // 以配额约束连续退车的高重复开场。
            while (size < 100) {
                val topics = if (size < 30) syllabus else syllabus - "M07"
                val bags = topics.associateWith { ArrayDeque(palette.shuffled(rng)) }
                repeat(palette.size) {
                    for (m in topics.shuffled(rng)) add(Lesson(bags.getValue(m).removeFirst(), m))
                }
            }
        }
    }
    return deck[(id-1) % 100]
}

internal fun skeleton(s: Spec): String = s.variation()?.let { it["shape"]?.jsonPrimitive?.content ?: "GRAPH" } ?: lesson(s.id,s.seed).shape
internal fun focus(id: Int, seed: UInt, linked: Boolean): String {
    val goal = lesson(id,seed).focus
    return if (linked && goal == "M07" && id != 5) "M11" else goal
}

internal fun phase(id: Int): String {
    val chapter = (id-1)/100
    val pos = (id-1)%100
    val intro = maxOf(3, 14-chapter)
    return when {
        pos < intro -> "教学"
        pos < 2*intro -> "练习"
        pos in 45..49 || pos in 88..91 -> "缓冲"
        pos < 36 -> "反转"
        pos < maxOf(56,82-chapter) -> "组合"
        else -> "挑战"
    }
}
