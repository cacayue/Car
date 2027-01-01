package car

import com.cacayue.car.*
import com.cacayue.car.Result
import kotlinx.serialization.json.*

internal class Stream(s: Spec, stage: Int) {
    private var state = listOf(5, s.id, s.attempt, stage).fold(s.seed) { a, b ->
        (a xor b.toUInt()) * 16777619u
    }
    fun draw(n: Int): Int {
        state += 0x6D2B79F5u
        var z = (state xor (state shr 15)) * (state or 1u)
        z = z xor (z + (z xor (z shr 7)) * (z or 61u))
        return ((((z xor (z shr 14)).toLong()) * n) ushr 32).toInt()
    }
    fun <T> mix(values: List<T>): List<T> {
        val pool = values.toMutableList()
        return List(pool.size) { pool.removeAt(draw(pool.size)) }
    }
}

internal class Layout(val s: Spec, val size: Int, val palette: List<String>) {
    val grid = MutableList(size * size) { -1 }
    val queues = List(5) { mutableListOf<Car>() }
    val moves = mutableListOf<Int>()
    private val capacity = Stream(s, 32)
    fun paint(x: Int, y: Int, color: Int) { grid[y * size + x] = color }
    fun left(c: Int) = grid.count { it == c } - queues.sumOf { q -> q.sumOf { if (it.color == c) it.seats else 0 } }
    fun add(lane: Int, c: Int, seats: Int, partner: Int? = null) {
        val q = queues[lane]
        q.add(Car(lane, q.size, c, seats, partner = partner))
        if (partner == null || lane < partner) moves.add(lane)
    }
    fun split(c: Int, max: Int = 9): List<Int> {
        var n = left(c)
        if (n < 4) return emptyList()
        // 4..12 连续可取，因此所有 >=4 的余量都可拆。
        return buildList {
            while (n > 0) {
                val upper = if (n < 8) n else minOf(max, n)
                val options = (4..upper).filter { n == it || n - it >= 4 }
                val k = options[capacity.draw(options.size)]
                add(k)
                n -= k
            }
        }
    }
    fun finish(): Draft? {
        if (palette.indices.any { left(it) != 0 }) return null
        val level = Level(s.id, size, size, 5, palette, grid, queues)
        var state = level.start()
        for (lane in moves) state = state.step(lane)?.next ?: return null
        return if (state.result == Result.WIN) Draft(s, level, moves) else null
    }
}
