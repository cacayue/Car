package car

import com.cacayue.car.*
import kotlinx.serialization.json.*

internal fun compileWindows(v: JsonObject) {
    v.fields("windows","first","capacity","collect","lanes","visible","free","after")
    val roles = JsonArray(listOf("yellow","pink").map(::JsonPrimitive))
    require(v["windows"] == roles && v["first"] in roles && v["after"] == JsonPrimitive("gate")) {
        "未知窗口或开门依赖"
    }
    require(v["lanes"] == JsonPrimitive("different") && v["visible"] == JsonPrimitive(true) &&
        v["free"] == JsonPrimitive(1)) { "需要末位、异列且队首可见" }
    val seats = v.ints("capacity")
    val range = v.ints("collect")
    require(seats.size == 2 && seats.numbers() == v["capacity"] && seats.all { it in 4..12 } &&
        range.size == 2 && range.numbers() == v["collect"] && range.first() in 1..range.last() &&
        seats.all { it in range.first()..range.last() }) { "容量与可接范围矛盾" }
    require(seats.all { it == 4 }) { "目前仅支持等宽四格窗" }
}

internal val Spec.windowColor: Int?
    get() = variation()?.get("vehicles")?.jsonObject?.let { if (it["first"] == JsonPrimitive("yellow")) 1 else 2 }

// 用实际入场、逐格收取与离场判定窗口，不从色块面积推断。
internal fun windowChoice(s: State, t: Turn): Boolean {
    if (s.space != 1) return false
    val car = t.events.filterIsInstance<Event.Enter>().singleOrNull()?.car ?: return false
    if (car.color !in 1..2 || car.seats != 4) return false
    val picks = t.events.filterIsInstance<Event.Pick>()
    return picks.size == 4 && picks.all { it.car.order == car.order && it.cell / s.level.width == 3 } &&
        s.actions.any { lane ->
            val other = s.lanes[lane].first()
            other.color == 3-car.color && other.seats == 4 && other.partner == null
        }
}

internal fun windowIndex(d: Draft): Int? {
    var s = d.level.start()
    for ((i,lane) in d.moves.withIndex()) {
        val t = s.step(lane) ?: return null
        if (windowChoice(s,t)) {
            val second = d.moves.getOrNull(i+1) ?: return null
            if (second == lane || second !in s.actions || t.next.space != 1) return null
            val next = t.next.step(second) ?: return null
            val car = next.events.filterIsInstance<Event.Enter>().singleOrNull()?.car ?: return null
            val cells = next.events.filterIsInstance<Event.Pick>().filter { it.car.order == car.order }
            return i.takeIf { car.color == 3-s.lanes[lane].first().color && car.seats == 4 &&
                cells.size == 4 && cells.all { it.cell / s.level.width == 4 } }
        }
        s = t.next
    }
    return null
}

internal fun Layout.finishWindows(index: Int): Draft? {
    // 两种顺序共享队列；按实际可行性选择，而非按输入指定胜列。
    val other = moves[index]
    for (order in 0..1) {
        finish()?.let { if (windowIndex(it) != null) return it }
        if (order == 1) break
        moves[index] = moves[index+1]
        moves[index+1] = other
    }
    return null
}
