package car

import com.cacayue.car.Level
import kotlinx.serialization.json.*

internal class Space private constructor(
    val names: List<String>, val areas: List<Int>, val green: Set<Int>,
    val entries: Set<Int>, val neighbors: List<Set<Int>>
) {
    val mask = Embedding(this).solve()

    companion object {
        // 缓存只包含纯几何，不包含车辆、胜路或查询结论。
        private val cache = object : LinkedHashMap<JsonObject,Space>(32,0.75f,true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<JsonObject,Space>) = size > 64
        }

        @Synchronized fun compile(input: JsonObject): Space = cache.getOrPut(input) {
            input.fields("areas","green","entries","expose","isolate")
            val counts = input.getValue("areas").jsonObject
            val names = counts.keys.sorted()
            require(names.size in 4..8 && names.all { it.matches(Regex("[A-Za-z][A-Za-z0-9_]{0,23}")) }) { "区域数量或名称无效" }
            val areas = names.map { name ->
                val n = counts.getValue(name).jsonPrimitive.int
                require(n in 1..6 && counts[name] == JsonPrimitive(n)) { "区域面积须为1–6：$name" }
                n
            }
            fun index(name: String) = names.indexOf(name).also { require(it >= 0) { "未知区域：$name" } }
            fun ids(items: JsonArray): Set<Int> {
                val ids = items.map { require(it.jsonPrimitive.isString); index(it.jsonPrimitive.content) }
                require(ids.isNotEmpty() && ids.distinct() == ids) { "区域列表为空或重复" }
                return ids.toSet()
            }
            val green = ids(input.getValue("green").jsonArray)
            require(areas.sum() == 24 && green.sumOf { areas[it] } == 12) { "绿白必须各12格" }
            val entries = ids(input.getValue("entries").jsonArray)
            val outgoing = List(names.size) { mutableSetOf<Int>() }
            val neighbors = List(names.size) { mutableSetOf<Int>() }
            for ((from,targets) in input.getValue("expose").jsonObject) {
                val a = index(from)
                for (b in ids(targets.jsonArray)) {
                    require((a in green) != (b in green)) { "接触区必须异色：$from / ${names[b]}" }
                    outgoing[a].add(b)
                    neighbors[a].add(b)
                    neighbors[b].add(a)
                }
            }
            for (pair in input.getValue("isolate").jsonArray) {
                val both = ids(pair.jsonArray)
                require(both.size == 2 && both.last() !in neighbors[both.first()]) { "隔离关系无效或与暴露冲突：$pair" }
            }
            val depth = IntArray(names.size) { -1 }
            val queue = ArrayDeque(entries)
            entries.forEach { depth[it] = 0 }
            while (queue.isNotEmpty()) {
                val a = queue.removeFirst()
                for (b in outgoing[a]) if (depth[b] < 0) {
                    depth[b] = depth[a]+1
                    queue.add(b)
                }
            }
            for (a in names.indices) {
                require(depth[a] >= 0) { "入口不可达：${names[a]}" }
                require(outgoing[a].all { depth[it] == depth[a]+1 }) { "暴露边必须通向下一层：${names[a]}" }
            }
            Space(names,areas,green,entries,neighbors)
        }
    }

    fun color(label: Char) = if (label-'a' in green) 3 else 4

    // 固定护壁，按实际格色校验后枚举所有可达的整区移除集合。
    fun evidence(level: Level): JsonObject? {
        if (level.width != 18 || level.height != 18) return null
        val core = mask.indices.map { (10 + it/8)*18 + 5 + it%8 }
        val board = MutableList(level.cells.size) { -1 }
        val cells = names.indices.map { mutableListOf<Int>() }
        for ((i,pos) in core.withIndex()) {
            val actual = level.cells[pos]
            if (mask[i] == '#') {
                if (actual !in 5..6) return null
            } else {
                if (actual != color(mask[i])) return null
                cells[mask[i]-'a'].add(pos)
            }
            board[pos] = actual
        }
        val states = mutableListOf<JsonObject>()
        val seen = mutableSetOf<Set<Int>>()
        fun labels(indices: Set<Int>) = JsonArray(indices.sorted().map { JsonPrimitive(names[it]) })
        fun visit(removed: Set<Int>): Boolean {
            if (!seen.add(removed)) return true
            val rim = exterior(board,18)
            val visible = cells.indices.filterTo(mutableSetOf()) { cells[it].any(rim::contains) }
            if (visible != (entries + removed.flatMap { neighbors[it] }) - removed) return false
            states.add(buildJsonObject {
                put("removed",labels(removed)); put("visible",labels(visible))
            })
            for (next in visible) {
                cells[next].forEach { board[it] = -1 }
                if (!visit(removed + next)) return false
                cells[next].forEach { board[it] = level.cells[it] }
            }
            return true
        }
        if (!visit(emptySet())) return null
        return buildJsonObject {
            putJsonArray("rows") { mask.chunked(8).forEach { add(it) } }
            putJsonObject("legend") { names.forEachIndexed { i,name -> put(('a'+i).toString(),name) } }
            put("states",JsonArray(states))
        }
    }
}

internal fun Spec.space() = variation()?.get("space")?.let { Space.compile(it.jsonObject) }

// 48 位分别代表花心的 48 格。逐区枚举四连通块，先放已受最多邻区约束的区域。
private class Embedding(private val graph: Space) {
    private val all = (1L shl 48)-1
    private val left = 0x010101010101L
    private val right = left shl 7
    private val border = left or right or 0xffL or (0xffL shl 40)
    private val placed = LongArray(graph.names.size)
    private var remaining = 500000

    private fun around(bits: Long) = ((bits shl 8) or (bits ushr 8) or
        ((bits and left.inv()) ushr 1) or ((bits and right.inv()) shl 1)) and all

    fun solve(): String {
        require(place(0L)) { "区域图无法嵌入8×6花心" }
        val mask = CharArray(48) { '#' }
        for ((i,bits) in placed.withIndex()) for (j in mask.indices) {
            if ((bits and (1L shl j)) != 0L) mask[j] = 'a'+i
        }
        return mask.concatToString()
    }

    private fun place(used: Long): Boolean {
        val i = placed.indices.filter { placed[it] == 0L }.maxByOrNull { node ->
            100 * graph.neighbors[node].count { placed[it] != 0L } +
                10 * graph.neighbors[node].size + if (node in graph.entries) 0 else 1
        } ?: return true
        var allowed = all xor used
        val required = mutableListOf<Long>()
        if (i in graph.entries) required.add(border) else allowed = allowed and border.inv()
        for (j in placed.indices) if (placed[j] != 0L) {
            val contact = around(placed[j])
            if (j in graph.neighbors[i]) required.add(contact) else allowed = allowed and contact.inv()
        }
        if (required.any { it and allowed == 0L }) return false
        val seeds = required.map { it and allowed }.minByOrNull { it.countOneBits() } ?: allowed
        val seen = mutableSetOf<Long>()
        fun grow(bits: Long): Boolean {
            if (!seen.add(bits)) return false
            require(--remaining >= 0) { "UNKNOWN：区域布局搜索达到500000次扩展" }
            if (bits.countOneBits() == graph.areas[i]) {
                if (required.any { bits and it == 0L }) return false
                placed[i] = bits
                if (place(used or bits)) return true
                placed[i] = 0L
                return false
            }
            var options = if (bits == 0L) seeds else around(bits) and allowed and bits.inv()
            while (options != 0L) {
                val bit = options.takeLowestOneBit()
                if (grow(bits or bit)) return true
                options = options xor bit
            }
            return false
        }
        return grow(0L)
    }
}
