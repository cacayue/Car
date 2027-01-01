package car

import com.cacayue.car.*
import kotlinx.serialization.json.*
import java.io.File
import kotlin.system.exitProcess

private val usage = """
car plan FIRST COUNT SEED [ATTEMPT] | car build | car lint | car replay | car probe | car prove | car select | car pack DIR
car prove [BUDGET]
car compile-design | car generate | car batch DIR COUNT SEED [JOBS [STOP_AFTER]] --designs|--catalog
car contrast [BUDGET]       # 每组 A基础、A绑定、B基础、B绑定
car specimens SEED
car teaching [BUDGET] | car study [BUDGET]
car query MODE PREFIX BUDGET [VALUE] | car decisions [BUDGET] | car profile
car strategy                # stdin: Draft JSONL，按流内行号比较
car review                  # stdin: 批次 JSONL
car import CONTENT_DIR [linked] | car preview [列号...]
car sketch FILE [列号...] | car baseline APK V4_CERTIFICATES [CANDIDATE_DIR]
car solve SLOTS BUDGET     # stdin: 候选 JSONL
car batch DIR COUNT SEED [JOBS [STOP_AFTER]] | car audit DIR [APK]
""".trimIndent()

private fun emit(value: JsonObject) {
    println(value)
    check(!System.out.checkError()) { "输出中断" }
}

private fun records() = System.`in`.bufferedReader().lineSequence().mapIndexed { i, line ->
    try { Json.parseToJsonElement(line).jsonObject }
    catch (ex: IllegalArgumentException) { error("第 ${i+1} 行 JSONL 无效：${ex.message}") }
}

private fun plans(args: List<String>) {
    require(args.size in 3..4) { usage }
    val first = args[0].toInt()
    val count = args[1].toInt()
    require(first in 1..10000 && count in 1..(10001-first))
    val seed = args[2].toUInt()
    val attempt = args.getOrNull(3)?.toInt() ?: 0
    for (id in first until first+count) for (linked in listOf(false,true))
        emit(specFor(id, seed, attempt, linked).json())
}

// Explicit diagnostic input only: no implicit default pack or compatibility launcher.
private fun importChapter(args: List<String>) {
    require(args.size == 1 || args.size == 2 && args[1] == "linked") { usage }
    val root = File(args[0])
    val linked = args.size == 2
    val file = if (linked) "linked.json" else "chapter-001.json"
    fun read(dir: String) = Json.parseToJsonElement(root.resolve("$dir/$file").readText()).jsonArray
    val certs = read("certificates")
    val levels = read("packs")
    require(levels.size == certs.size && levels.isNotEmpty())
    for ((i, item) in levels.withIndex()) {
        val data = item.jsonObject
        val cert = certs[i].jsonObject
        require(cert.number("campaignVersion")==6 && cert.number("rulesVersion")==2)
        val id = data.number("id")
        require(cert.number("id") == id)
        val spec = specFor(id, data.getValue("seed").jsonPrimitive.content.toUInt(), 0, linked)
        emit(encode(Draft(spec, decodeCandidateV6(data,id), cert.ints("moves"))))
    }
}


private fun stream(command: String, args: List<String>) {
    if (command == "solve") require(args.size == 2 && args[0].toInt() in 1..5 && args[1].toInt() >= 0)
    else if (command == "prove") require(args.isEmpty() || args.size == 1 && args.single().toInt() in 0..20000) { usage }
    else if (command != "preview") require(args.isEmpty()) { usage }
    val selected = hashSetOf<Pair<Boolean,String>>()
    var rejected = 0
    for ((i,obj) in records().withIndex()) {
        fun reject(reason: String, report: Report? = null) {
            rejected++
            System.err.println(buildJsonObject {
                put("line", i+1); put("stage", command); put("reason", reason)
                put("status", report?.status?.name ?: "FAIL")
                put("spec", obj["spec"] ?: obj)
                if (report != null) put("evidence", report.evidence)
            })
        }
        val draft = try {
            if (command == "build") construct(readSpec(obj)) else parse(obj)
        } catch (e: IllegalArgumentException) {
            reject(e.message ?: "无效记录"); continue
        } catch (e: NoSuchElementException) {
            reject(e.message ?: "缺少字段"); continue
        } catch (e: IllegalStateException) {
            if (command == "build") throw e
            reject(e.message ?: "字段类型不符"); continue
        }
        if (draft == null) { reject("无法构造"); continue }
        when (command) {
            "build" -> emit(encode(draft))
            "preview" -> preview(draft.level,args)
            "select" -> {
                val report = evaluate(draft)
                if (report.status != Status.PASS) reject(report.reason, report)
                else if (!selected.add(draft.spec.linked to fingerprint(draft.level))) reject("重复结构")
                else emit(encode(draft))
            }
            else -> {
                val r = if (command == "solve") solveQuery(draft.level,args[0].toInt(),args[1].toInt())
                    else inspect(draft,command,args.singleOrNull()?.toInt() ?: 20000)
                if (r.status != Status.PASS) reject(r.reason,r)
                else emit(buildJsonObject {
                    obj.forEach { (k,v) -> put(k,v) }; put(command,r.evidence)
                })
            }
        }
    }
    if (rejected > 0) exitProcess(2)
}

fun main(argv: Array<String>) {
    val command = argv.firstOrNull() ?: "help"
    val args = argv.drop(1)
    try {
        when (command) {
            "help", "--help" -> println(usage)
            "plan" -> plans(args)
            "specimens" -> specimens(args.single().toUInt())
            "study" -> {
                val budget = if (args.isEmpty()) 20000 else args.single().toInt()
                records().forEach { emit(study(parse(it),budget)) }
            }
            "teaching" -> {
                val budget = if (args.isEmpty()) 20000 else args.single().toInt()
                records().forEach { emit(teaching(parse(it),budget)) }
            }
            "profile" -> {
                require(args.isEmpty()) { usage }
                records().chunked(64).forEach { chunk ->
                    chunk.parallelStream().map { profile(parse(it)) }.toList().forEach(::emit)
                }
            }
            "query" -> records().forEach { emit(investigate(parse(it),args)) }
            "decisions" -> {
                val budget = if (args.isEmpty()) 20000 else args.single().toInt()
                records().forEach { emit(decisions(parse(it),budget)) }
            }
            "import" -> importChapter(args)
            "baseline" -> baseline(args)
            "sketch" -> preview(sketch(File(args.first())),args.drop(1))
            "strategy" -> {
                require(args.isEmpty())
                strategy(records().map(::parse)).forEach(::emit)
            }
            "review" -> {
                require(args.isEmpty()) { usage }
                reviewPatterns(records().map(::parse))
            }
            "contrast" -> {
                require(args.size <= 1)
                val budget = args.firstOrNull()?.toInt() ?: 20000
                require(budget in 0..20000)
                var failed = false
                records().chunked(4).forEachIndexed { i, group ->
                    val report = contrastGroup(group.map(::parse),budget)
                    val row = buildJsonObject {
                        put("schema",1); put("group",i+1); put("budget",budget)
                        put("status",report.status.name); put("reason",report.reason)
                        report.evidence.forEach { (key,value) -> put(key,value) }
                    }
                    if (report.status == Status.PASS) emit(row) else {
                        failed = true
                        System.err.println(row)
                    }
                }
                if (failed) exitProcess(2)
            }
            "compile-design" -> {
                require(args.isEmpty())
                records().forEach { emit(compileDesign(it).json()) }
            }
            "generate" -> {
                require(args.isEmpty())
                var failed = false
                for (item in records()) {
                    val task = readSpec(item)
                    require(task.design != null && !task.linked && task.attempt == 0)
                    var accepted = false
                    for (n in 0..99) {
                        val row = attempt(task.variant(n,false))
                        if (row["status"] == JsonPrimitive("PASS")) {
                            row.getValue("rows").jsonArray.forEach { emit(it.jsonObject) }
                            accepted = true
                            break
                        }
                        System.err.println(row)
                    }
                    if (!accepted) failed = true
                }
                if (failed) exitProcess(2)
            }
            "batch" -> if (args.lastOrNull() in listOf("--designs","--catalog")) {
                val items = records().map(::readSpec).toList()
                require((items.isNotEmpty() || args.last() == "--catalog") && items.all { it.design != null && !it.linked && it.attempt == 0 })
                val byId = items.associateBy { it.id }
                require(byId.size == items.size) { "设计关号重复" }
                batch(args.dropLast(1),byId,complete = args.last() == "--catalog")
            } else batch(args)
            "pack" -> pack(records(),File(args.single()))
            "audit" -> {
                require(args.size in 1..2) { usage }
                audit(File(args.first()), args.getOrNull(1)?.let(::File))
            }
            "build","select","preview","solve",in stages -> stream(command,args)
            else -> error(usage)
        }
    } catch (e: Exception) {
        System.err.println("$command: ${e.message ?: e.javaClass.simpleName}")
        exitProcess(1)
    }
}
