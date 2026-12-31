package com.cacayue.car

import kotlinx.serialization.json.*

fun JsonObject.number(key:String) = getValue(key).jsonPrimitive.also { require(!it.isString) }.int
fun JsonObject.ints(key:String) = getValue(key).jsonArray.map { it.jsonPrimitive.also { p -> require(!p.isString) }.int }
fun JsonObject.requireVersion() {
    require(number("campaignVersion")==6 && number("rulesVersion")==2) { "内容或规则版本不兼容" }
}
private fun JsonObject.checkFormat() {
    requireVersion()
    require(number("formatVersion")==2 && number("generatorVersion")==5)
}
fun decodePack(variant:Boolean=false,read:(String)->String):List<Level> {
    val manifest = Json.parseToJsonElement(read("manifest.json")).jsonObject
    manifest.checkFormat()
    val chapter = manifest.getValue("chapters").jsonArray.single().jsonObject
    require(chapter.number("first")==1 && chapter.number("last")==10)
    val file = chapter.getValue("file").jsonPrimitive.content
    require(file=="chapter-001.json")
    val records = Json.parseToJsonElement(read(if(variant) "linked.json" else file)).jsonArray
    require(records.size==10) { "第1章应有10关" }
    return records.mapIndexed { i,record ->
        try { decode(record.jsonObject,i+1) }
        catch (e:Exception) { throw IllegalArgumentException("第1章第${i+1}关：${e.message}",e) }
    }
}
fun decode(obj:JsonObject,id:Int):Level {
    obj.checkFormat()
    return decodeLayout(obj,id,true)
}

fun decodeLayoutV1(obj:JsonObject,id:Int):Level = decodeLayout(obj,id,false)
private fun decodeLayout(obj:JsonObject,id:Int,current:Boolean):Level = with(obj) {
    require(number("formatVersion")== (if(current) 2 else 1) && number("rulesVersion")== (if(current) 2 else 1))
    require(number("id")==id)
    getValue("seed").jsonPrimitive.also { require(!it.isString) }.content.toUInt()
    val w = number("width")
    val h = number("height")
    val slots = number("parkingCount")
    require(w==h && w in 12..48 && w%2==0 && slots==5)
    val palette = getValue("palette").jsonArray.map { it.jsonPrimitive.content }
    require(palette == if (id==1) listOf("深蓝","棕","米白","黄","蓝","紫","绿") else listOf("深蓝","黄","粉","叶绿","米白") + if (current) listOf("紫","蓝") else emptyList())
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
