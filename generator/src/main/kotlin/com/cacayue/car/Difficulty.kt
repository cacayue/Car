package com.cacayue.car

import java.io.File
import kotlin.random.Random
import kotlinx.serialization.json.*

private enum class Policy { LEFT, RIGHT, CYCLE, GREEDY, SMALL, RANDOM }

private fun Level.beatenBy(policy: Policy, seed: Int = 0): Boolean {
    val random = Random(seed)
    var cursor = 0
    var state = start()
    while (state.result == Result.PLAY) {
        val s = state
        val lane = when (policy) {
            Policy.LEFT -> s.actions.first()
            Policy.RIGHT -> s.actions.last()
            Policy.CYCLE -> s.actions.minBy { (it - cursor + lanes.size) % lanes.size }
            Policy.GREEDY -> s.actions.maxBy { i -> s.step(i)!!.events.count { it is Event.Pick } }
            Policy.SMALL -> s.actions.minBy { s.lanes[it].first().seats }
            Policy.RANDOM -> s.actions.random(random)
        }
        cursor = lane + 1
        state = s.step(lane)!!.next
    }
    return state.result == Result.WIN
}

private fun Level.route(k: Int, budget: Int) = copy(slots=k).start().solve(budget)
private val simple = Policy.entries.filterNot { it == Policy.RANDOM }

private val targets = listOf(2,3,4,5,6,7,8,9,10,12)
private val Level.target get() = targets[id-1]
private fun Level.randomWins() = (0 until 32).count { beatenBy(Policy.RANDOM,it) }

private data class Fork(val step:Int, val win:Int, val jam:Int, val color:Int)
private fun Level.forks(moves:List<Int>):List<Fork> {
    var s = start()
    val forks = mutableListOf<Fork>()
    for (lane in moves) {
        if (s.parked.count { it==null }==1) {
            val bad = s.actions.firstOrNull { it!=lane && s.step(it)!!.next.result==Result.JAM }
            if (bad!=null) forks += Fork(s.steps+1,lane,bad,s.lanes[lane].first().color)
        }
        s = s.step(lane)!!.next
    }
    require(s.result==Result.WIN)
    return forks
}

// 同局面只保留到达时险步最少的前缀。达到门槛后，无论怎样走都不再是反例。
private fun Level.excludeShortcut(budget:Int):Search {
    val seen = hashMapOf<State,Int>()
    var remaining = budget
    fun visit(s:State, count:Int):Search {
        if (count>=target || s.result==Result.JAM) return Search.Impossible
        if (s.result==Result.WIN) return Search.Win(emptyList())
        if ((seen[s] ?: Int.MAX_VALUE)<=count) return Search.Impossible
        if (remaining--<=0) return Search.Unknown
        seen[s] = count
        val turns = s.actions.map { it to s.step(it)!!.next }
        val penalty = if (turns.any { it.second.result==Result.JAM }) 1 else 0
        for ((lane,next) in turns) {
            when (val child = visit(next,count+penalty)) {
                Search.Impossible -> continue
                Search.Unknown -> return child
                is Search.Win -> return Search.Win(listOf(lane)+child.moves)
            }
        }
        return Search.Impossible
    }
    return visit(start(),0)
}

private fun Level.openings() = start().actions.map { start().step(it)!!.next.solve(2000) }

fun Level.qualify(budget:Int, certificate:List<Int>?=null):List<Int>? {
    val moves = (route(slots, minOf(budget,2000)) as? Search.Win)?.moves ?: return null
    // 两条入口路线均保留；证书展示先清深蓝外沿、再开花瓣的走法。
    val check = certificate ?: if (id in 3..4) {
        val rim = lanes[1].takeWhile { it.color!=1 }.size
        val branches = if (id==3) listOf(0,1) else listOf(0,2,4)
        val prefix = List(7) { 1 } + 0 + List(rim-7) { 1 } +
            List(lanes.sumOf { it.size }/2-rim-1) { branches[(it+1)%branches.size] }
        val state = prefix.fold(start()) { s,lane -> s.step(lane)?.next ?: return null }
        prefix + ((state.solve(budget) as? Search.Win)?.moves ?: return null)
    } else moves
    val forks = forks(check)
    if (forks.size<target || forks.last().step<=check.size/2) return null
    if (id>=8 && (1..2).any { c -> forks.none { it.color==c } }) return null
    if (route(slots-1,budget)!=Search.Impossible || excludeShortcut(budget)!=Search.Impossible) return null
    if (id==1 && moves.first()!=0) return null
    if (id in 3..4 || id==10) {
        val choices = openings()
        if (Search.Unknown in choices) return null
        val starts = choices.mapIndexedNotNull { i,r -> i.takeIf { r is Search.Win } }
        if (id==10) {
            if (starts.isEmpty()) return null
        } else if (starts.size!=2 || replay(List(5) { starts[it%2] }).result!=Result.JAM) return null
    }
    if (simple.any { beatenBy(it) } || randomWins()!=0) return null
    return check
}

fun difficulty(level:Level) = with(level) {
    val moves = qualify(20000) ?: error("第${id}关难度不达标或搜索未完成")
    val forks = forks(moves)
    val late = forks.first { it.step>moves.size/2 }
    val starts = openings().map { when(it) {
        is Search.Win -> "可赢"
        Search.Impossible -> "无解"
        Search.Unknown -> "未知"
    } }
    var state = start()
    val pressure = moves.map {
        state = state.step(it)!!.next
        state.parked.count { car -> car!=null }
    }
    println("关$id 最低车位=$slots 峰值等待=${pressure.max()} 等待步数=${pressure.count { it>0 }}/${moves.size} " +
        "险步下界=$target 路线险步=${forks.size}/${moves.size} 安全首选=$starts 简单通关=[] 随机=0/32 路线=${moves.joinToString("")}")
    println("第${late.step}步 前缀=${moves.take(late.step-1).joinToString("")} 堵车列=${late.jam} 通关列=${late.win}（零起）")
    if (id>=8) for (c in 1..2) {
        val f = forks.last { it.color==c }
        println("${colors[c]}瓣 第${f.step}步 前缀=${moves.take(f.step-1).joinToString("")} 堵车列=${f.jam} 通关列=${f.win}（零起）")
    }
    if (id in 3..4) openings().forEachIndexed { i,r ->
        if (r is Search.Win) println("分路=$i${r.moves.joinToString("")}")
    }
}

private fun Level.queues() = buildJsonArray {
    for (lane in lanes) addJsonArray {
        for (car in lane) addJsonArray { add(car.color); add(car.seats); car.partner?.let { add(it) } }
    }
}

// 0.7 作者筛选出的起点；换图后仍须通过完整准入。
private val shortlist = listOf(242,6,0,0,1982,1742,477,31,258,459)

private fun Level.linked():Level? {
    // 短队列优先露出搭档；两车都必须出现在自动收尾之前。
    val route = (start().solve(2000) as? Search.Win)?.moves ?: return null
    var state = start()
    for (lane in route) {
        if (state.cells.filter { it>=0 }.distinct().size<=2) break
        if (state.parked.count { it==null }>=2) {
            for (other in listOf(lane-1,lane+1)) {
                if (other !in state.actions) continue
                val pair = copy(lanes=lanes.mapIndexed { i,q ->
                    if (i!=lane && i!=other) q else {
                        val index = state.lanes[i].first().index
                        q.map { if (it.index!=index) it else it.copy(partner=if(i==lane) other else lane) }
                    }
                })
                if (pair.qualify(2000)!=null) return pair
            }
        }
        state = state.step(lane)!!.next
    }
    return null
}

fun generate(output:File?) {
    require(output == null || (output.isAbsolute && !output.exists())) { "请提供新的绝对路径" }
    val base = Json.parseToJsonElement(File("content/source/base.json").readText()).jsonArray
    val records = mutableListOf<JsonObject>()
    val certificates = mutableListOf<JsonObject>()
    val versions = mapOf("formatVersion" to JsonPrimitive(2),"campaignVersion" to JsonPrimitive(6),"generatorVersion" to JsonPrimitive(5),"rulesVersion" to JsonPrimitive(2))
    val variants = mutableListOf<JsonObject>()
    val routes = mutableListOf<JsonObject>()
    for (item in base) {
        val source = item.jsonObject
        val id = source.number("id")
        val palette = source.getValue("palette").jsonArray
        val record = JsonObject(source + versions + ("palette" to if (id==1) palette else
            JsonArray(palette + listOf(JsonPrimitive("紫"),JsonPrimitive("蓝")))))
        val level = decode(record,id)
        val start = shortlist[id-1]
        for (attempt in start until start+3000) {
            val seed = 100000 * id + attempt
            val draft = level.mine(seed) ?: continue
            val candidate = if (id==1) draft else (0..100).firstNotNullOfOrNull { n ->
                draft.weave(seed+n)?.takeIf { it.qualify(2000)!=null }
            } ?: error("第${id}关编排失败")
            val moves = candidate.qualify(2000) ?: continue
            records += JsonObject(record + mapOf("seed" to JsonPrimitive(seed),"lanes" to candidate.queues(),"cells" to buildJsonArray { candidate.cells.forEach { add(it) } }))
            certificates += buildJsonObject {
                put("campaignVersion",6); put("rulesVersion",2); put("id",id)
                putJsonArray("moves") { moves.forEach { add(it) } }
            }
            if (output != null) println("关$id seed=$seed")
            if (id==2 || id>=5) {
                val linkedSeed = seed+50000
                val linked = (0..100).firstNotNullOfOrNull { n ->
                    val next = draft.weave(linkedSeed+n) ?: return@firstNotNullOfOrNull null
                    next.linked()
                } ?: error("第${id}关没有合格双车")
                if (output!=null) println("双车 $id seed=$linkedSeed")
                variants += JsonObject(records.last()+mapOf("seed" to JsonPrimitive(linkedSeed),
                    "lanes" to linked.queues(),"cells" to buildJsonArray { linked.cells.forEach { add(it) } }))
                routes += JsonObject(certificates.last()+("moves" to buildJsonArray {
                    linked.qualify(2000)!!.forEach { add(it) }
                }))
            } else {
                variants += records.last()
                routes += certificates.last()
            }
            break
        }
        check(records.size == id) { "关$id 未生成，保留原内容" }
    }
    require(records.size==10)
    fun encode(data:List<JsonObject>) = data.joinToString(",\n","[","]\n")
    val manifest = Json.parseToJsonElement(File("content/packs/manifest.json").readText()).jsonObject
    val files = linkedMapOf(
        "packs/chapter-001.json" to encode(records),
        "packs/linked.json" to encode(variants),
        "certificates/linked.json" to encode(routes),
        "certificates/chapter-001.json" to encode(certificates),
        "packs/manifest.json" to JsonObject(manifest+versions).toString()+"\n"
    )
    if (output == null) {
        println(buildJsonObject { files.forEach { (path,text) -> put(path,text) } })
        return
    }
    files.forEach { (path,text) ->
        val file=File(output,path)
        file.parentFile.mkdirs()
        file.writeText(text)
    }
}

// 仅供作者核对旧基线。直接读冻结 APK 的原始 v4 内容，不修改手机的版本准入。
fun baseline(current:List<Level>) {
    val old = java.util.zip.ZipFile("artifacts/v06/Car-0.6-debug.apk").use { apk ->
        fun json(name:String) = apk.getInputStream(apk.getEntry("assets/$name")).bufferedReader().use {
            Json.parseToJsonElement(it.readText())
        }
        val manifest = json("manifest.json").jsonObject
        require(manifest.number("campaignVersion")==4 && manifest.number("rulesVersion")==1)
        json(manifest["chapters"]!!.jsonArray.single().jsonObject["file"]!!.jsonPrimitive.content).jsonArray
    }
    val certs = Json.parseToJsonElement(File("artifacts/v07/baseline/certificates/chapter-001.json").readText()).jsonArray
    require(old.size==current.size && certs.size==old.size)
    for ((i,level) in current.withIndex()) {
        val obj = old[i].jsonObject
        val cert = certs[i].jsonObject
        for (record in listOf(obj,cert)) {
            require(record.number("campaignVersion")==4 && record.number("rulesVersion")==1 && record.number("id")==level.id)
        }
        require(obj.number("generatorVersion")==3 && obj.number("formatVersion")==1)
        val original = decodeLayoutV1(obj,level.id)
        val forks = original.forks(cert.ints("moves"))
        require(level.qualify(20000)!=null && level.target>=forks.size*2) { "第${level.id}关未达标" }
        println("关${level.id} 旧证书通关 旧路线险步=${forks.size} 步号=${forks.map { it.step }} 新版险步下界=${level.target}")
    }
}
