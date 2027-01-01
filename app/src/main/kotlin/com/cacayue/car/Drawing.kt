package com.cacayue.car

import androidx.compose.foundation.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection

fun paint(name:String) = Color(when(name) {
    "深蓝" -> 0xff493041
    "棕" -> 0xffa65222
    "紫" -> 0xffad41ee
    "蓝" -> 0xff55c8fa
    "绿" -> 0xff38d782
    "叶绿" -> 0xff52c573
    "黄" -> 0xffffce38
    "粉" -> 0xffff538e
    else -> 0xfffff9ed
})

fun boardPoint(l:Level,side:Float,cell:Int):Offset {
    val d=side*.96f/l.width
    return Offset(side*.02f+(cell%l.width+.5f)*d,side*.02f+(cell/l.width+.5f)*d)
}

@Composable
fun Board(s:State,m:Modifier,track:Timeline?=null,collected:Int=s.level.total-s.cells.count { it>=0 }) {
    val l=s.level
    val remaining=l.total-collected
    val boardBlue=gardenBase(l)
    val art=remember(l) { BoardArt(l) }
    val cells=track?.cells ?: s.cells
    Canvas(m.background(Color.White,RoundedCornerShape(14.dp)).semantics {
        contentDescription="${l.height}行${l.width}列棋盘，剩余${remaining}格"
    }) {
        val side=size.minDimension
        drawImage(art.image(this))
        val d=side*.96f/l.width
        cells.forEachIndexed { i,c ->
            if(c<0) {
                val o=boardPoint(l,side,i)
                if(l.cells[i]>=0) drawRect(boardBlue,o-Offset(d/2,d/2),Size(d,d))
                drawCircle(Color(0x190e4767),d*.085f,o)
            }
        }
    }
}

private fun gardenBase(l:Level)=if(l.id<=5) Color(0xffd4e3ef) else Color(0xff283754)

// 关卡图案只会逐格消失。复用原图，撤销也只需改变遮盖范围。
private class BoardArt(val level:Level) {
    private var bitmap:ImageBitmap?=null
    fun image(scope:DrawScope):ImageBitmap {
        val side=scope.size.minDimension.toInt()
        bitmap?.let { if (it.width==side) return it }
        val result=ImageBitmap(side,side)
        CanvasDrawScope().draw(scope,LayoutDirection.Ltr,Canvas(result),Size(side.toFloat(),side.toFloat())) {
            val inset=side*.016f
            drawRoundRect(gardenBase(level),Offset(inset,inset),Size(side-2*inset,side-2*inset),CornerRadius(side*.035f))
            val w=side*.96f/level.width*.94f
            val radius=CornerRadius(w*.24f)
            level.cells.forEachIndexed { i,c ->
                if(c>=0) {
                    val o=boardPoint(level,side.toFloat(),i)
                    val a=o-Offset(w/2,w/2)
                    val name=level.colors[c]
                    val color=paint(name)
                    if(level.id>5) drawCircle(color.copy(alpha=.18f),w*.82f,o)
                    drawRoundRect(lerp(color,Color.Black,.18f),a,Size(w,w),radius)
                    drawRoundRect(color,a,Size(w,.88f*w),radius)
                    drawRoundRect(lerp(color,Color.White,.20f),a,Size(w,.51f*w),radius)
                    drawRoundRect((if(level.id>5) Color.White else Color(0xffffedb8)).copy(alpha=.52f),a+Offset(.16f*w,.08f*w),Size(.68f*w,.09f*w),radius)
                    if(w>=18f) symbol(name,o,w*.41f,0.52f)
                }
            }
        }
        bitmap=result
        return result
    }
}

private val mark=android.graphics.Paint(3).apply {
    textAlign=android.graphics.Paint.Align.CENTER
    typeface=android.graphics.Typeface.DEFAULT_BOLD
}
private fun DrawScope.symbol(name:String,o:Offset,h:Float,opacity:Float) {
    val glyph=when(name) {
        "深蓝" -> "◆"
        "棕" -> "■"
        "紫" -> "★"
        "蓝" -> "≈"
        "绿" -> "▲"
        "叶绿" -> "＋"
        "黄" -> "●"
        "粉" -> "♥"
        else -> "×"
    }
    mark.textSize=h
    mark.color=(if(opacity==1f || name=="深蓝" || name=="棕" || name=="紫") Color.White else ink)
        .copy(alpha=opacity).toArgb()
    drawContext.canvas.nativeCanvas.drawText(glyph,o.x,o.y+h*.34f,mark)
}

// All dimensions are relative to a top-down 60 × 82 car.
fun DrawScope.car(name:String,seats:Int,at:Offset,height:Float,detail:Int=3,motion:Float=0f,partner:Int?=null) {
    val color=paint(name)
    val dark=lerp(color,Color.Black,.38f)
    val glass=Color(0xff302d3b)
    translate(at.x-height*30/82,at.y-height/2) {
        scale(height/82,Offset.Zero) {
            fun part(x:Int,y:Int,w:Int,h:Int,r:Int,c:Color) =
                drawRoundRect(c,Offset(x.toFloat(),y.toFloat()),Size(w.toFloat(),h.toFloat()),CornerRadius(r.toFloat()))
            if(detail>=1) part(2,4,56,78,15,Color(0x170e193c))
            part(5,5,51,77,12,Color(0x37000000))
            for(x in wheelsX) for(y in wheelsY) part(x,y,7,15,3,glass)
            part(5,1,50,78,12,dark)
            part(6,1,48,74,11,color)
            part(9,2,42,10,5,lerp(color,Color.White,.25f))
            part(10,10,40,54,8,glass)
            symbol(name,Offset(30f,15f),12f,1f)
            part(12,20,36,35,6,color)
            part(9,24,42,27,4,color)
            if(detail>=2) part(12+(motion*22).toInt(),21,10,4,2,Color(0x88ffffff))
            part(16,56,28,4,2,Color(0xff595462))
            for(x in lights) {
                part(x,4,9,4,2,Color(0xfffffed3))
                part(x,67,9,5,2,Color(0xffe94237))
            }
            for(x in mirrors) part(x,19,7,5,2,dark)
            val canvas=drawContext.canvas.nativeCanvas
            val label=if (partner!=null && seats==0) "满" else seatLabels.getOrNull(seats) ?: seats.toString()
            pen.style=android.graphics.Paint.Style.STROKE
            pen.color=glass.toArgb()
            canvas.drawText(label,30f,46f,pen)
            pen.style=android.graphics.Paint.Style.FILL
            pen.color=android.graphics.Color.WHITE
            canvas.drawText(label,30f,46f,pen)
            if (partner!=null) {
                pen.color=glass.toArgb()
                canvas.drawText(if (partner>0) "→" else "←",30f,27f,pen)
            }
        }
    }
}

private val pen=android.graphics.Paint(3).apply {
    textSize=24f
    typeface=android.graphics.Typeface.DEFAULT_BOLD
    textAlign=android.graphics.Paint.Align.CENTER
    strokeJoin=android.graphics.Paint.Join.ROUND
    strokeWidth=4f
}
private val wheelsX=intArrayOf(2,51)
private val wheelsY=intArrayOf(13,55)
private val lights=intArrayOf(9,42)
private val mirrors=intArrayOf(0,53)
private val seatLabels=Array(32) { it.toString() }

// 不绘制底下的车，避免在补位、低画质或浅色主题下透出信息。
fun DrawScope.fog(at:Offset,h:Float) {
    val mist=Color(0xffbfcbdb)
    drawCircle(mist,h*.20f,at-Offset(0f,h*.06f))
    drawCircle(mist,h*.15f,at+Offset(-h*.17f,h*.04f))
    drawCircle(mist,h*.16f,at+Offset(h*.16f,h*.03f))
    drawRoundRect(mist,at+Offset(-h*.18f,0f),Size(h*.36f,h*.19f),CornerRadius(h*.05f))
    for (x in -1..1) drawCircle(Color.White,h*.034f,at+Offset(x*h*.105f,h*.025f))
}
