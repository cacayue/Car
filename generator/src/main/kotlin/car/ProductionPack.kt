package car

import com.cacayue.car.*
import kotlinx.serialization.json.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE

internal val versions = buildJsonObject {
    put("formatVersion", 2); put("rulesVersion", 2)
    put("campaignVersion", 6); put("generatorVersion", 5)
}

internal fun File.readJson() = Json.parseToJsonElement(readText())
internal fun fixed(id: Int) = id == 1 || id == 3 || id == 4

internal fun Report.firstPick() = evidence.getValue("replay").jsonObject.number("firstPick")

// 提交前一次性检查两套，拒绝不能污染下一尝试的索引。
internal class Selection {
    private val seen = mutableMapOf<String, Int>()
    private val times = List(2) { mutableSetOf<Int>() }

    fun accept(id: Int, pair: List<Draft>, picks: List<Int>): String? {
        require(pair.size == 2 && picks.size == 2)
        val base = pair.first()
        for ((i, d) in pair.withIndex()) {
            require(d.level.id == id && d.spec == base.spec.variant(base.spec.attempt, i == 1))
            val linked = d.level.lanes.any { q -> q.any { it.partner != null } }
            if (linked != (i == 1 && !fixed(id))) return "搭档配置错误"
        }
        if (fixed(id) && base.copy(spec = pair.last().spec) != pair.last()) return "固定关不一致"
        val keys = pair.map { fingerprint(it.level) }
        for (key in keys) seen[key]?.let { return "结构重复：第${it}关" }
        if (id in 2..10) {
            for (i in times.indices) {
                if ((times[i] + picks[i]).size + 10 - id < 3) return "C13 首次收格时机不足三种"
            }
            times.forEachIndexed { i, set -> set.add(picks[i]) }
        }
        keys.forEach { seen[it] = id }
        return null
    }
}

private fun chapter(n: Int, linked: Boolean): String {
    if (linked && n == 1) return "linked.json"
    val prefix = if (linked) "linked" else "chapter"
    return "$prefix-${n.toString().padStart(3, '0')}.json"
}

private fun manifest(count: Int) = buildJsonObject {
    require(count in 10..10000) { "至少十关，最多一万关" }
    versions.forEach { (k,v) -> put(k,v) }
    putJsonArray("chapters") {
        for (n in 1..(count + 99) / 100) addJsonObject {
            put("file", chapter(n, false)); put("linked", chapter(n, true))
            put("first", n * 100 - 99); put("last", minOf(count, n * 100))
        }
    }
}

private fun certificate(record: JsonObject) = buildJsonObject {
    versions.forEach { (k,v) -> put(k,v) }
    put("id", record.getValue("spec").jsonObject.getValue("id"))
    put("spec", record.getValue("spec")); put("moves", record.getValue("moves"))
}

// 重验并行，按输入顺序收取结果；选择器和文件写入始终在主线程。
private fun verifyChapter(rows: List<List<JsonObject>>): List<kotlin.Result<List<Report>>> =
    rows.parallelStream().map { records ->
        runCatching { records.map { evaluate(parse(it)) } }
    }.toList()

private fun review(selection: Selection, id: Int, records: List<JsonObject>, reports: List<Report>): JsonObject {
    val pair = records.map(::parse)
    for ((i,result) in reports.withIndex()) {
        require(result.status == Status.PASS) {
            "第${id}关 linked=${pair[i].spec.linked} ${result.status}: ${result.reason} ${result.evidence}"
        }
    }
    val picks = reports.map { it.firstPick() }
    val reason = selection.accept(id, pair, picks)
    require(reason == null) { "第${id}关：$reason" }
    return buildJsonObject {
        put("id", id); put("status", "PASS")
        putJsonArray("firstPick") { picks.forEach { add(it) } }
        put("evidence", JsonArray(reports.map { it.evidence }))
        putJsonArray("specs") { pair.forEach { add(it.spec.json()) } }
    }
}

fun pack(input: Sequence<JsonObject>, dir: File) {
    val target = dir.absoluteFile
    require(!target.exists() || target.list()?.isEmpty() == true) { "输出目录必须为空" }
    val parent = target.parentFile
    parent.mkdirs()
    val tmp = Files.createTempDirectory(parent.toPath(), ".pack-").toFile()
    try {
        val spool = tmp.resolve("input").apply { mkdir() }
        var count = 0
        for (row in input) {
            val d = parse(row)
            val s = d.spec
            count = maxOf(count, s.id)
            val file = spool.resolve("${s.id}-${s.linked}")
            require(file.createNewFile()) { "重复关号 ${s.id} linked=${s.linked}" }
            file.writeText(encode(d).toString())
        }
        val index = manifest(count)
        val selection = Selection()
        val packs = tmp.resolve("packs").apply { mkdir() }
        val certificates = tmp.resolve("certificates").apply { mkdir() }
        tmp.resolve("report.jsonl").bufferedWriter().use { out ->
            for ((i, item) in index.getValue("chapters").jsonArray.withIndex()) {
                val range = item.jsonObject.run { number("first")..number("last") }
                val rows = range.map { id ->
                    val pair = listOf(false, true).map { linked ->
                        val file = spool.resolve("$id-$linked")
                        require(file.isFile) { "缺第${id}关 linked=$linked" }
                        file.readJson().jsonObject
                    }
                    pair
                }
                verifyChapter(rows).forEachIndexed { j, checked ->
                    out.appendLine(review(selection,range.first+j,rows[j],checked.getOrThrow()).toString())
                }
                for (v in 0..1) {
                    val name = chapter(i + 1, v == 1)
                    packs.resolve(name).writeText(JsonArray(rows.map { it[v].getValue("level") }).toString())
                    certificates.resolve(name).writeText(JsonArray(rows.map { certificate(it[v]) }).toString())
                }
            }
        }
        check(spool.deleteRecursively())
        packs.resolve("manifest.json").writeText(index.toString())
        Files.move(tmp.toPath(), target.toPath(), ATOMIC_MOVE)
    } finally {
        if (tmp.exists()) tmp.deleteRecursively()
    }
}

// 只读取清单指定的章节，不解压归档中的路径。按章比较后再从 APK 数据解码。
fun audit(dir: File, apk: File? = null) {
    if (apk == null) auditContent(dir, null)
    else java.util.zip.ZipFile(apk).use { auditContent(dir, it) }
}

private fun auditContent(dir: File, apk: java.util.zip.ZipFile?) {
    val packs = dir.resolve("packs")
    fun asset(name: String): JsonElement {
        val file = packs.resolve(name)
        if (apk == null) return file.readJson()
        val entry = requireNotNull(apk.getEntry("assets/$name")) { "APK 缺少 $name" }
        require(entry.size == file.length()) { "APK 资源长度不一致：$name" }
        val data = apk.getInputStream(entry).use { it.readNBytes(Math.toIntExact(entry.size)) }
        require(data.contentEquals(file.readBytes())) { "APK 资源不一致：$name" }
        return Json.parseToJsonElement(data.decodeToString())
    }
    val index = asset("manifest.json").jsonObject
    val chapters = index.getValue("chapters").jsonArray
    val count = chapters.last().jsonObject.number("last")
    require(index == manifest(count)) { "清单版本、章节或范围不符" }
    val names = chapters.indices.flatMap { listOf(chapter(it+1,false), chapter(it+1,true)) }.toSet()
    val certs = dir.resolve("certificates")
    require(dir.list()?.toSet() == setOf("packs","certificates","report.jsonl")) { "章节文件不齐或多余" }
    require(packs.list()?.toSet() == names + "manifest.json") { "章节文件不齐或多余" }
    require(certs.list()?.toSet() == names) { "证书文件不齐或多余" }
    if (apk != null) {
        val entries = apk.entries().asSequence().map { it.name }.filter {
            it == "assets/manifest.json" || it.startsWith("assets/chapter-") || it.startsWith("assets/linked")
        }.toList()
        val expected = (names + "manifest.json").map { "assets/$it" }
        require(entries.sorted() == expected.sorted()) { "APK 章节缺失、重复或多余：${expected - entries.toSet()} / ${entries - expected.toSet()}" }
    }
    val selection = Selection()
    dir.resolve("report.jsonl").bufferedReader().use { report ->
        for ((i, item) in chapters.withIndex()) {
            val range = item.jsonObject.run { number("first")..number("last") }
            val variants = List(2) { v ->
                val name = chapter(i+1, v == 1)
                val levels = asset(name).jsonArray
                val answers = certs.resolve(name).readJson().jsonArray
                require(levels.size == range.count() && answers.size == levels.size) { "$name 数量不符" }
                levels.mapIndexed { j, level ->
                    val answer = answers[j].jsonObject
                    val row = buildJsonObject {
                        put("level", level); put("spec", answer.getValue("spec")); put("moves", answer.getValue("moves"))
                    }
                    require(certificate(row) == answer && encode(parse(row)) == row) { "$name 第${range.first+j}关协议不符" }
                    row
                }
            }
            val rows = variants.first().indices.map { j -> variants.map { it[j] } }
            val checked = verifyChapter(rows)
            for ((j,id) in range.withIndex()) {
                val actual = review(selection, id, rows[j], checked[j].getOrThrow())
                require(actual == Json.parseToJsonElement(requireNotNull(report.readLine()))) { "第${id}关报告分歧" }
            }
        }
        require(report.readLine() == null) { "报告有多余记录" }
    }
    println(buildJsonObject {
        put("directory", "PASS"); put("chapters", chapters.size); put("levels", count)
        put("layouts", count*2); put("duplicates", 0)
        put("apk", if (apk == null) "BLOCKED" else "MATCH"); put("lean", "BLOCKED"); put("release", "BLOCKED")
    })
}
