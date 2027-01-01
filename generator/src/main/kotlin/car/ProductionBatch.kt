package car

import com.cacayue.car.*
import kotlinx.serialization.json.*
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue

internal fun attempt(spec: Spec): JsonObject {
    val timings = mutableMapOf<String, Long>()
    fun <T> timed(stage: String, action: () -> T): T {
        val start = System.nanoTime()
        val result = action()
        timings[stage] = timings.getOrDefault(stage, 0L) + System.nanoTime() - start
        return result
    }
    var nodes = 0L
    val rows = mutableListOf<JsonObject>()
    val picks = mutableListOf<Int>()
    fun result(s: Spec, stage: String, report: Report) = buildJsonObject {
        put("nodes", nodes)
        put("spec", s.json()); put("stage", stage); put("status", report.status.name)
        put("reason", report.reason); put("evidence", report.evidence)
        putJsonObject("nanos") { timings.forEach { (k,v) -> put(k,v) } }
        if (report.status == Status.PASS) {
            put("rows", JsonArray(rows)); putJsonArray("picks") { picks.forEach { add(it) } }
        }
    }
    for (linked in listOf(false, true)) {
        val s = spec.variant(spec.attempt,linked)
        val draft = timed("build") {
            if (linked && fixed(s.id)) parse(rows.first()).copy(spec = s) else construct(s)
        } ?: return result(s, "build", Report(Status.FAIL, "构造失败"))
        require(draft.spec == s && draft.level.id == s.id)
        rows.add(encode(draft))
        for (stage in stages) {
            val report = timed(stage) { inspect(draft, stage) }
            if (stage == "prove") {
                val queries = report.evidence.values + report.evidence["intent"]?.jsonObject?.values.orEmpty()
                nodes += queries.filterIsInstance<JsonObject>().sumOf { it["nodes"]?.jsonPrimitive?.long ?: 0L }
            }
            if (report.status != Status.PASS) return result(s, stage, report)
            if (stage == "prove" && s.design != null) rows[rows.lastIndex] = JsonObject(rows.last() + ("intent" to report.evidence.getValue("intent")))
            if (stage == "replay") picks.add(report.evidence.number("firstPick"))
        }
    }
    return result(spec, "select", Report(Status.PASS, "两套通过"))
}

// 每个子进程只计算，不直接写共享检查点。
object ProductionWorker {
    @JvmStatic fun main(args: Array<String>) {
        System.`in`.bufferedReader().forEachLine {
            println(attempt(readSpec(Json.parseToJsonElement(it).jsonObject)))
        }
    }
}

private class Worker : AutoCloseable {
    private val process = ProcessBuilder(
        File(System.getProperty("java.home"), "bin/java").path, "-Xmx512m", "-cp",
        System.getProperty("java.class.path"), ProductionWorker::class.java.name
    ).redirectError(ProcessBuilder.Redirect.INHERIT).start()
    private val writer = process.outputStream.bufferedWriter()
    private val reader = process.inputStream.bufferedReader()
    fun run(s: Spec): JsonObject {
        writer.appendLine(s.json().toString()); writer.flush()
        val line = checkNotNull(reader.readLine()) { "生产进程异常退出：第${s.id}关" }
        return Json.parseToJsonElement(line).jsonObject
    }
    override fun close() { process.destroy(); process.waitFor() }
}

private fun File.save(data: JsonElement) {
    val temp = resolveSibling("$name.tmp")
    temp.writeText(data.toString())
    Files.move(temp.toPath(), toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
}

private class Stats {
    private val durations = mutableMapOf<String, MutableList<Long>>()
    private val reasons = mutableMapOf<String, Int>()
    private var accepted = 0
    private var nodes = 0L
    private var total = 0
    private var unknown = 0
    fun add(row: JsonObject) {
        total++
        nodes += row.getValue("nodes").jsonPrimitive.long
        when (row.getValue("status").jsonPrimitive.content) {
            "PASS" -> accepted++
            "UNKNOWN" -> unknown++
        }
        if (row["status"] != JsonPrimitive("PASS")) {
            val key = row.getValue("reason").jsonPrimitive.content
            reasons[key] = reasons.getOrDefault(key, 0) + 1
        }
        for ((stage, value) in row.getValue("nanos").jsonObject)
            durations.getOrPut(stage) { mutableListOf() }.add(value.jsonPrimitive.long)
    }
    fun summary() = buildJsonObject {
        put("proofNodes",nodes)
        put("accepted", accepted); put("attempts", total); put("unknownRate", unknown.toDouble()/total)
        putJsonObject("reasons") { reasons.forEach { (k,v) -> put(k,v) } }
        val nanos = durations.values.sumOf { it.sum() }
        if (nanos > 0) put("levelsPerWorkerHour", accepted * 3.6e12 / nanos)
        putJsonObject("stageNanos") {
            for ((stage, values) in durations) {
                values.sort()
                putJsonObject(stage) {
                    put("median", values[(values.size-1)/2]); put("p95", values[(values.size*95-1)/100])
                }
            }
        }
    }
}

private fun schedule(dir: File, end: Int, jobs: Int, designs: Map<Int,Spec>) {
    fun task(id: Int,n: Int) = designs.getValue(id).variant(n,false)
    val selection = Selection()
    val pool = Executors.newFixedThreadPool(jobs)
    val workers = List(jobs) { Worker() }
    val free = LinkedBlockingQueue(workers)
    val pending = mutableMapOf<Int, LinkedBlockingQueue<kotlin.Result<JsonObject>>>()
    val stats = mutableMapOf<String, Stats>()
    val attempts = mutableListOf<Int>()
    fun journal(id: Int) = dir.resolve("$id.json")
    fun submit(id: Int, number: Int) {
        val output = LinkedBlockingQueue<kotlin.Result<JsonObject>>()
        pending[id] = output
        pool.execute {
            val worker = free.take()
            try {
                for (n in number..99) {
                    val row = worker.run(task(id,n))
                    output.add(kotlin.Result.success(row))
                    if (row["status"] == JsonPrimitive("PASS")) break
                }
            } catch (e: Exception) {
                output.add(kotlin.Result.failure(e))
            } finally {
                free.add(worker)
            }
        }
    }
    try {
        val existing = dir.listFiles()!!.mapNotNull { it.name.removeSuffix(".json").toIntOrNull() }.sorted()
        require(existing == (1..existing.size).toList()) { "检查点不连续" }
        for (id in 1..end) {
            val file = journal(id)
            val history = if (file.isFile) file.readJson().jsonArray.toMutableList() else mutableListOf()
            require(history.size <= 100 && (!file.exists() || history.isNotEmpty())) { "第${id}关检查点损坏" }
            for (number in 0..99) {
                val resumed = number < history.size
                var row = if (resumed) history[number].jsonObject else {
                    require(id >= existing.size) { "第${id}关未提交，后续记录无效" }
                    for (next in id..minOf(end, id+jobs-1)) {
                        if (next !in pending) submit(next, if (next == id) number else 0)
                    }
                    pending.getValue(id).take().getOrThrow().also {
                        if (it["status"] == JsonPrimitive("PASS")) pending.remove(id)
                    }
                }
                val spec = readSpec(row.getValue("spec").jsonObject)
                require(spec == task(id,number).variant(number,spec.linked))
                if (Status.valueOf(row.getValue("status").jsonPrimitive.content) == Status.PASS) {
                    val pair = row.getValue("rows").jsonArray.map { parse(it.jsonObject) }
                    require(pair.first().spec == spec)
                    val reason = selection.accept(id, pair, row.ints("picks"))
                    if (reason != null) {
                        require(!resumed) { "检查点分歧：$reason" }
                        row = JsonObject(row + mapOf("status" to JsonPrimitive("FAIL"), "reason" to JsonPrimitive(reason)))
                    }
                }
                if (!resumed) {
                    history.add(row)
                    file.save(JsonArray(history))
                }
                val mechanisms = listOf(false,true).map { spec.variant(number,it).mechanism }.distinct()
                stats.getOrPut(mechanisms.joinToString("+")) { Stats() }.add(row)
                if (row["status"] == JsonPrimitive("PASS")) {
                    require(history.size == number+1)
                    if (!resumed) System.err.println("提交第${id}关，尝试 ${number+1} 次")
                    break
                }
            }
            attempts.add(history.size)
            check(history.last().jsonObject["status"] == JsonPrimitive("PASS")) { "第${id}关缺口：已耗尽100次尝试，详见 $file" }
        }
    } finally {
        pool.shutdownNow()
        workers.forEach { it.close() }
        dir.resolve("metrics.json").save(buildJsonObject {
            putJsonArray("attemptsById") { attempts.forEach { add(it) } }
            putJsonObject("mechanisms") { stats.forEach { (key, value) -> put(key, value.summary()) } }
        })
    }
    for (id in 1..end) {
        val last = journal(id).readJson().jsonArray.last().jsonObject
        last.getValue("rows").jsonArray.forEach { println(it) }
        check(!System.out.checkError()) { "输出中断" }
    }
}

fun batch(args: List<String>, designs: Map<Int,Spec> = emptyMap(), complete: Boolean = false) {
    require(args.size in 3..5) { "car batch DIR COUNT SEED [JOBS [STOP_AFTER]]" }
    val dir = File(args[0]).absoluteFile
    val count = args[1].toInt()
    val seed = args[2].toUInt()
    val jobs = args.getOrNull(3)?.toInt() ?: 1
    val end = args.getOrNull(4)?.toInt() ?: count
    require(count in 1..10000 && jobs in 1..64 && end in 1..count)
    require(designs.all { (id,s) -> id in 1..count && s.seed == seed })
    if (complete) require(designs.keys == (2..count).toSet()) {
        "完整设计清单缺项：${(2..count).filterNot(designs::containsKey).take(10)}"
    }
    val tasks = (1..count).associateWith { designs[it] ?: defaultTask(it,seed) }
    val config = buildJsonObject {
        put("fixedAsset", "house-v1")
        put("catalogVersion", 1)
        put("complete", complete)
        if (designs.isNotEmpty()) put("designs",JsonArray(designs.toSortedMap().values.map { it.json() }))
        versions.forEach { (k,v) -> put(k,v) }
        put("count", count); put("seed", seed.toLong()); put("checkpointVersion", 3); put("template", 5)
        put("java", System.getProperty("java.runtime.version")); put("kotlin", KotlinVersion.CURRENT.toString())
    }
    dir.mkdirs()
    RandomAccessFile(dir.resolve("batch.lock"), "rw").use { lock ->
        checkNotNull(lock.channel.tryLock()) { "目录正在生产" }.use {
            val file = dir.resolve("config.json")
            if (!file.exists()) {
                require(dir.list()!!.all { it == "batch.lock" || it == "config.json.tmp" }) { "必须使用空目录" }
                file.save(config)
            }
            require(file.readJson() == config) { "续跑配置不一致" }
            schedule(dir, end, minOf(jobs, end),tasks)
        }
    }
}
