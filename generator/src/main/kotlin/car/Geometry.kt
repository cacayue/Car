package car

// 字母是独立连通区；# 是两侧的紫、蓝护壁。边是无向的，汇合口不要求两侧同时清空。
private class RegionPlan(val entrances: String, edges: String, val green: String, vararg rows: String, val enclosed: Char? = null) {
    val links = edges.split(' ').filter { it.isNotEmpty() }
    private val base = rows.joinToString("")
    // 在同一区域的边缘挪一格，保留每个入口的宽度。只枚举一次，补位不重新选题。
    val variants by lazy {
        buildList {
            for (from in base.indices) {
                if (base[from] == '#') continue
                for (to in base.indices) {
                    if (base[to] != '#' || boundary(from) != boundary(to)) continue
                    val next = base.toCharArray()
                    next[to] = next[from]
                    next[from] = '#'
                    val mask = next.concatToString()
                    if (connected(mask)) add(mask)
                }
            }
        }
    }

    private fun boundary(i: Int) = i < 8 || i >= 40 || i % 8 == 0 || i % 8 == 7

    private fun connected(mask: String): Boolean {
        for (name in mask.toSet() - '#') {
            val remaining = mask.indices.filterTo(mutableSetOf()) { mask[it] == name }
            val queue = ArrayDeque<Int>()
            queue.add(remaining.first())
            remaining.remove(queue.first())
            val neighbors = mutableSetOf<Char>()
            while (queue.isNotEmpty()) {
                val i = queue.removeFirst()
                for (j in intArrayOf(i-8, i+8, i-1, i+1)) {
                    if (j !in mask.indices || kotlin.math.abs(i%8 - j%8) > 1) continue
                    if (name == enclosed && mask[j] == '#') return false
                    if (remaining.remove(j)) queue.add(j)
                    if (mask[j] != '#' && mask[j] != name) neighbors.add(mask[j])
                }
            }
            val expected = links.filter { name in it }.map { it.first { c -> c != name } }.toSet()
            if (remaining.isNotEmpty() || neighbors != expected) return false
        }
        return true
    }
}

private val plans = mapOf(
    "S01" to RegionPlan("a", "ab", "a",
        "##a#####",
        "#aaabbb#",
        "#aaabbb#",
        "#aaabbb#",
        "##aabbb#",
        "########"),
    "S02" to RegionPlan("ac", "ab cd", "ad",
        "#aa##cc#",
        "#aa#ccc#",
        "#aa#ccc#",
        "#bb#ddd#",
        "#bb#ddd#",
        "########"),
    "S03" to RegionPlan("ac", "ab bc", "ac",
        "##a##c##",
        "#aaa#cc#",
        "#aa#ccc#",
        "#bbbbbb#",
        "#bbbbbb#",
        "########"),
    "S04" to RegionPlan("a", "ab ac bd cd", "ad",
        "###aa###",
        "#bbaacc#",
        "#bb##cc#",
        "#bbddcc#",
        "#dddddd#",
        "########"),
    "S05" to RegionPlan("a", "ab bc", "b",
        "########",
        "aabbbb##",
        "aabccb##",
        "aabccb##",
        "aabbbb##",
        "########", enclosed = 'c'),
    "S06" to RegionPlan("abcd", "", "ad",
        "########",
        "aaa##bbb",
        "aaa##bbb",
        "########",
        "ccc##ddd",
        "ccc##ddd"),
    "S07" to RegionPlan("ab", "ab", "a",
        "########",
        "aaaaa##b",
        "a##bbbbb",
        "aaaaa##b",
        "a##bbbbb",
        "########"),
    "S08" to RegionPlan("a", "ab bc cd de ef", "ace",
        "#a######",
        "#abcdef#",
        "#abcdef#",
        "#abcdef#",
        "##bcdef#",
        "########")
)

// 外围花瓣全部撤掉后是最容易侧漏的状态。每次只打开一个已到达区，
// 从实际外部重新漫水，逐区核对新邻接；静态四邻域下所有多入口路径都是这些边的并。
private fun RegionPlan.valid(layout: Layout, regions: Map<Char, List<Int>>): Boolean {
    val board = layout.grid.toMutableList()
    val width = layout.size
    val core = regions.values.flatten().toSet()
    for (i in board.indices) if (i !in core) board[i] = -1
    fun visible() = exterior(board, width).let { rim ->
        regions.filter { (name, cells) -> name != '#' && cells.any { it in rim } }.keys
    }
    if (visible() != entrances.toSet()) return false
    val reached = entrances.toSet().toMutableSet()
    val pending = ArrayDeque(reached)
    while (pending.isNotEmpty()) {
        val name = pending.removeFirst()
        val cells = regions.getValue(name)
        val adjacent = links.filter { name in it }.map { it.first { c -> c != name } }.toSet()
        for (i in cells) board[i] = -1
        for (next in adjacent) if (reached.add(next)) pending.add(next)
        if (visible() != pending.toSet()) return false
    }
    return reached == regions.keys - '#'
}

internal fun paintRegions(layout: Layout): Boolean = with(layout) {
    if (size != 18) return false
    val graph = s.space()
    val plan = plans[skeleton(s)]
    val shape = Stream(s, 31)
    val flip = shape.draw(2)
    val corner = shape.draw(3)
    val bend = shape.draw(3)
    val offset = shape.draw(3)
    val fork = s.mechanism == "M05"
    val gate = if (fork || s.mechanism in listOf("M07", "M11")) 1 else 4
    val crown = 1 + shape.draw(5)
    for (x in crown until crown+12) if (x != 8) paint(x, 0, 0)
    for (y in 1..3) {
        val start = 4 + shape.draw(3)
        for (x in start until start+8) {
            paint(x, y, when {
                y == 1 && x in 7..10 -> gate
                y == 2 && x in 7..10 -> if (fork) gate else 3
                else -> 0
            })
        }
    }
    val cut = 2 + corner
    for (y in 4..17) for (x in 0..17) {
        val dx = minOf(x, 17-x)
        val dy = minOf(y-4, 17-y)
        if (dx + dy < cut) continue
        paint(x, y, when {
            dx == 0 || dy == 0 || dx + dy == cut -> 0
            else -> 1 + ((if (x < 8 + (y + bend) % 3) 0 else 1) xor flip)
        })
    }
    if (!fork) for (x in 6+offset..9+offset) paint(x, 5, 5)

    val mask = graph?.mask ?: run {
        if (plan == null || plan.variants.isEmpty()) return false
        val variant = plan.variants[shape.draw(plan.variants.size)]
        if (shape.draw(2) == 0) variant else variant.chunked(8).reversed().joinToString("")
    }
    val regions = mask.indices.groupBy({ mask[it] }, { (10 + it/8) * size + 5 + it%8 })
    val walls = regions.getValue('#').sortedBy { it % size }
    if (walls.size != 24) return false
    for ((name, cells) in regions) {
        if (name == '#') continue
        val color = graph?.color(name) ?: if (name in requireNotNull(plan).green) 3 else 4
        for (i in cells) grid[i] = color
    }
    if (regions.filterKeys { it != '#' }.values.flatten().count { grid[it] == 3 } != 12) return false
    walls.forEachIndexed { k, i -> grid[i] = if (k < 12) 5 else 6 }
    val rim = exterior(grid, size)
    if (rim.filter { grid[it] != 0 } != listOf(size + 8)) return false
    return graph != null || requireNotNull(plan).valid(layout, regions)
}
