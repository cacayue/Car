package com.cacayue.car

import kotlinx.serialization.json.*

fun JsonObject.number(key:String) = getValue(key).jsonPrimitive.also { require(!it.isString) }.int
fun JsonObject.ints(key:String) = getValue(key).jsonArray.map { it.jsonPrimitive.also { p -> require(!p.isString) }.int }
fun JsonObject.requireVersion() {
    require(number("campaignVersion")==11 && number("rulesVersion")==4) { "内容或规则版本不兼容" }
}
private fun JsonObject.checkFormat() {
    requireVersion()
    require(number("formatVersion")==2 && number("generatorVersion")==10)
}
val layoutFiles = listOf("chapter-001.json","linked.json","route-2.json","route-3.json","route-4.json")

const val CHAPTER_SIZE = 10
val levelCount = layoutFiles.size * CHAPTER_SIZE
fun stageNumber(id:Int) = (id-1)%CHAPTER_SIZE+1

fun decodePack(read:(String)->String):List<Level> {
    val manifest = Json.parseToJsonElement(read("manifest.json")).jsonObject
    manifest.checkFormat()
    val chapters = manifest.getValue("chapters").jsonArray
    require(chapters.size==layoutFiles.size)
    return chapters.flatMapIndexed { index,item ->
        val chapter=item.jsonObject
        val offset=index*CHAPTER_SIZE
        val file=chapter.getValue("file").jsonPrimitive.content
        require(file==layoutFiles[index] && chapter.number("first")==offset+1 && chapter.number("last")==offset+CHAPTER_SIZE)
        val records=Json.parseToJsonElement(read(file)).jsonArray
        require(records.size==CHAPTER_SIZE) { "$file 应有10关" }
        records.mapIndexed { i,record ->
            val id=offset+i+1
            require(record.jsonObject.number("id")==id) { "$file 应为第${id}关，编号重复或错序" }
            decode(record.jsonObject,id).also { level ->
                require(level.lanes.all { it.size>=4 }) { "第${id}关每列至少四辆" }
            }
        }
    }
}
fun decode(obj:JsonObject,id:Int):Level {
    obj.checkFormat()
    return decodeLayout(obj,id,4)
}

fun decodeLayoutV1(obj:JsonObject,id:Int):Level = decodeLayout(obj,id,1)
fun decodeCandidateV6(obj:JsonObject,id:Int):Level {
    require(obj.number("campaignVersion")==6 && obj.number("generatorVersion")==5)
    return decodeLayout(obj,id,2)
}
private fun decodeLayout(obj:JsonObject,id:Int,rules:Int):Level = with(obj) {
    val current = rules != 1
    require(number("formatVersion")== (if(current) 2 else 1) && number("rulesVersion")== rules)
    require(number("id")==id)
    getValue("seed").jsonPrimitive.also { require(!it.isString) }.content.toUInt()
    val w = number("width")
    val h = number("height")
    val slots = number("parkingCount")
    require(w==h && w in 12..48 && w%2==0 && slots==5)
    val palette = getValue("palette").jsonArray.map { it.jsonPrimitive.content }
    require(palette == if (id==1 || rules==4 && stageNumber(id)==1) listOf("深蓝","棕","米白","黄","蓝","紫","绿") else listOf("深蓝","黄","粉","叶绿","米白") + when (rules) { 1 -> emptyList(); 2 -> listOf("紫","蓝"); else -> listOf("紫","蓝","棕","绿") })
    val cells = ints("cells")
    require(cells.size==w*h && cells.any { it>=0 } && cells.all { it in -1 until palette.size })
    val lanes = getValue("lanes").jsonArray.mapIndexed { lane,queue ->
        queue.jsonArray.mapIndexed { index,entry ->
            val pair = entry.jsonArray
            require((pair.size==2 || current && pair.size==3) && pair.none { it.jsonPrimitive.isString })
            val color = pair[0].jsonPrimitive.int
            val seats = pair[1].jsonPrimitive.int
            require(color in palette.indices && seats in 4..12)
            Car(lane,index,color,seats,partner=pair.getOrNull(2)?.jsonPrimitive?.int)
        }
    }
    require(lanes.size==slots)
    val linked = lanes.flatten().filter { it.partner!=null }
    require(linked.isEmpty() || linked.size==2 && linked.all { car ->
        kotlin.math.abs(car.lane-car.partner!!)==1 && linked.any { it.lane==car.partner && it.partner==car.lane }
    }) { "双车必须左右互指" }
    for (c in palette.indices) require(cells.count { it==c } == lanes.flatten().filter { it.color==c }.sumOf { it.seats }) {
        "${palette[c]}色容量不守恒"
    }
    Level(id,w,h,slots,palette,cells,lanes)
}
