package com.cacayue.car

import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.Alignment.Companion.Center
import android.animation.ValueAnimator
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import kotlin.math.*

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
private fun Playback(g:Session, track:Timeline, sounds:GameSound, audio:Boolean, fast:Boolean) {
    val audible by rememberUpdatedState(audio)
    LaunchedEffect(track) {
        if (audible) sounds.play(R.raw.motor)
        if (ValueAnimator.areAnimatorsEnabled()) {
            val start=withFrameNanos { it }
            while (track.time<track.duration && track in g.tracks) {
                withFrameNanos { frame ->
                    if (track !in g.tracks) return@withFrameNanos
                    val now=(frame-start)*(if(fast) 2 else 1)/1_000_000f
                    track.advance(now,if(audible) sounds else null)
                    if (now>=track.ready) g.collected(track)
                }
            }
        } else g.collected(track)
        if (track in g.tracks) {
            if (audible && g.motion===track && g.state.result!=Result.PLAY)
                sounds.play(if(g.state.result==Result.WIN) R.raw.clear else R.raw.jam)
            g.finished(track)
        }
    }
}

// 在事件的初始阶段点亮车道，短点也至少保留一个可见脉冲。
// 不消费指针，提交、取消手势与无障碍点击仍由 clickable 判定。
@Composable
private fun Modifier.lanePress(enabled:Boolean, click:()->Unit):Modifier {
    val pulse=remember { mutableStateOf(false) }
    val interactions=remember { MutableInteractionSource() }
    val scope=rememberCoroutineScope()
    return pointerInput(enabled) {
        var release:Job?=null
        try {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
                if(enabled) {
                    release?.cancel()
                    pulse.value=true
                    release=scope.launch {
                        delay(90)
                        pulse.value=false
                    }
                }
            }
        } finally {
            release?.cancel()
            pulse.value=false
        }
    }.drawWithContent {
        drawContent()
        if(pulse.value) drawRoundRect(Color(0x66ffc33c),cornerRadius=CornerRadius(11.dp.toPx()))
    }.clickable(interactionSource=interactions,indication=null,enabled=enabled,role=Role.Button,onClick=click)
}

@Composable
private fun Tool(label:String,m:Modifier=Modifier,selected:Boolean=false,enabled:Boolean=true,click:()->Unit) {
    val shape=RoundedCornerShape(11.dp)
    val base=if(selected) Color(0xffffdc88) else Color(0xfff6ede3)
    Box(m.fillMaxHeight().clip(shape).background(Brush.verticalGradient(listOf(
        if(selected) Color(0xfffff5cc) else Color.White,base)))
        .border(1.dp,if(selected) Color(0xffffbc39) else Color(0xffeadac8),shape)
        .clickable(enabled=enabled,role=Role.Button,onClick=click),contentAlignment=Center) {
        Text(label,fontSize=13.sp,color=if(enabled) ink else Color(0xffb7a99e),fontWeight=FontWeight.Bold,maxLines=1)
    }
}

@Composable
fun ColumnScope.GameScreen(g:Session) {
    val context=LocalContext.current
    val prefs=remember { context.getSharedPreferences("feedback",0) }
    var audio by remember { mutableStateOf(prefs.getBoolean("sound",true)) }
    var fast by remember { mutableStateOf(prefs.getBoolean("fast",false)) }
    val sounds=remember { GameSound(context) }
    val orientation=LocalConfiguration.current.orientation
    LaunchedEffect(orientation) { sounds.silence() }
    val owner=LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_PAUSE) sounds.silence()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); sounds.close() }
    }
    val timeline=g.motion
    val s=g.state
    val l=s.level
    val counts=remember(s) {
        IntArray(l.colors.size).also { a -> for(c in s.cells) if(c>=0) a[c]++ }
    }
    var guide by remember { mutableStateOf(!prefs.getBoolean("guided",false)) }
    val tutorial=guide && l.id==1 && s.steps==0
    LaunchedEffect(g.panel) {
        if(g.panel in listOf(Panel.ERROR,Panel.RESET,Panel.PAUSE)) sounds.silence()
    }
    g.tracks.forEach { track -> key(track) { Playback(g,track,sounds,audio,fast) } }
    var hint by remember(g.state) { mutableStateOf<Int?>(null) }
    var searching by remember(g.state) { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val positions=remember(l) { mutableStateMapOf<String,Rect>() }
    fun Modifier.track(key:String)=onGloballyPositioned {
        positions[key]=Rect(it.positionInRoot(),it.size.toSize())
    }
    val idle=g.tracks.isEmpty()
    val detail=gardenDetail(!idle && g.panel==null)
    val dash=remember { PathEffect.dashPathEffect(floatArrayOf(7f,6f)) }
    val count=timeline?.collected ?: (l.total-counts.sum())
    BoxWithConstraints(Modifier.fillMaxSize().track("area")) {
        val wide=maxWidth>maxHeight
        val gap=6.dp
        val left=if(wide) minOf(maxWidth*.52f,maxHeight+34.dp) else maxWidth
        val top=if(wide) maxHeight else minOf(maxHeight*.52f,maxWidth+74.dp)
        val right=if(wide) maxWidth-left-gap else maxWidth
        val bottom=if(wide) maxHeight else maxHeight-top-gap
        val bar=if(bottom<350.dp) 39.dp else 46.dp
        val bay=(bottom*.18f).coerceIn(46.dp,82.dp)
        val boardSide=minOf(left-4.dp,top-78.dp).coerceAtLeast(1.dp)
        Column(Modifier.width(left).height(top),horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth().height(39.dp),verticalAlignment=Alignment.CenterVertically) {
                Tool("选关",Modifier.width(52.dp),enabled=idle) { g.navigate(Page.LEVELS) }
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                    Label(names[l.id-1],16)
                    Label("第 ${l.id} 关  ·  ${count*100/l.total}%  ·  ${s.steps} 步",10,pine)
                }
                Tool(if(audio) "音效开" else "静音",Modifier.width(55.dp),audio) {
                    audio=!audio
                    prefs.edit().putBoolean("sound",audio).apply()
                    if(!audio) sounds.silence() else sounds.play(R.raw.drop)
                }
                Tool("Ⅱ",Modifier.width(38.dp).semantics { contentDescription="暂停" }) { g.pause() }
            }
            Box(Modifier.fillMaxWidth().height(5.dp).background(line.copy(alpha=.35f),RoundedCornerShape(5.dp))) {
                Box(Modifier.fillMaxWidth(count.toFloat()/l.total).fillMaxHeight().background(gold,RoundedCornerShape(5.dp)))
            }
            Box(Modifier.size(boardSide),contentAlignment=Alignment.TopCenter) {
                Board(s,Modifier.fillMaxSize().track("board").shadow(4.dp,RoundedCornerShape(14.dp)).graphicsLayer(),timeline,count)
                if(tutorial) {
                    Box(Modifier.background(Color(0xffffe6ac),RoundedCornerShape(8.dp))
                        .clickable {
                            guide=false
                            prefs.edit().putBoolean("guided",true).apply()
                        }.padding(horizontal=8.dp,vertical=12.dp)) {
                        Label("点队首 → 最左空位 → 接外露同色格   跳过 ×",12,pine)
                    }
                } else g.notice?.let { message ->
                    LaunchedEffect(message) {
                        kotlinx.coroutines.delay(1800)
                        g.clearNotice()
                    }
                    Box(Modifier.background(paper,RoundedCornerShape(8.dp)).padding(8.dp)) {
                        Label(message,12,pine)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(23.dp),Arrangement.SpaceEvenly,Alignment.CenterVertically) {
                l.colors.forEachIndexed { i,color ->
                    if (i !in l.cells) return@forEachIndexed
                    val n=timeline?.counts?.get(i)?.intValue ?: counts[i]
                    Row(Modifier.clearAndSetSemantics { contentDescription="$color 剩余 $n" },verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(paint(color),RoundedCornerShape(50)).border(.6.dp,line,RoundedCornerShape(50)))
                        Label(" $n",11)
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomEnd).width(right).height(bottom),Arrangement.spacedBy(5.dp)) {
            Row(Modifier.fillMaxWidth().height(bay).background(Color(0xfff2e8db),RoundedCornerShape(13.dp)).padding(3.dp),Arrangement.spacedBy(4.dp)) {
                s.parked.indices.forEach { i ->
                    val c=if(timeline!=null) timeline.bays[i] else s.parked[i]
                    val first=i==s.parked.indexOf(null) && timeline==null
                    Box(Modifier.weight(1f).fillMaxHeight().track("p$i").background(paper,RoundedCornerShape(10.dp))
                        .clearAndSetSemantics { contentDescription="车位${i+1} "+(c?.let { "${l.colors[it.color]}余${it.seats}"+it.linkLabel() }?:"空") }
                        .drawBehind { drawRoundRect(line,cornerRadius=CornerRadius(9.dp.toPx()),style=Stroke(1.dp.toPx(),
                            pathEffect=dash)) },contentAlignment=Center) {
                        if(c==null) Label(if(first) "↓ 停靠" else "P",12,if(first) pine else line)
                        else Canvas(Modifier.fillMaxSize()) { car(l.colors[c.color],c.seats,center,min(size.height,size.width*1.32f),detail,partner=c.partner?.minus(c.lane)) }
                    }
                }
            }
            Row(Modifier.weight(1f).fillMaxWidth(),Arrangement.spacedBy(5.dp)) {
                s.lanes.forEachIndexed { i,q ->
                    val visible = visibleCars(q.size)
                    val enabled=i in s.actions
                    val selected=g.queued==i
                    val marked=selected || hint==i
                    val shape=RoundedCornerShape(11.dp)
                    Column(Modifier.weight(1f).fillMaxHeight().shadow(2.dp,shape).background(if(selected) Color(0xffffedbb) else if(q.isEmpty()) Color(0xffeee9df) else Color.White,shape)
                        .border(if(marked) 3.dp else 1.dp,if(marked) Color(0xffffa600) else Color(0xffefdfce),shape)
                        .lanePress(enabled) { g.dispatch(i) }
                        .semantics { this.selected=selected; contentDescription=(if(selected) "下一辆，" else "")+"第${i+1}列，"+q.take(5).mapIndexed { row,car -> if (row>=visible) "迷雾" else "${l.colors[car.color]}车${car.seats}座"+car.linkLabel() }.joinToString("，") }
                        .padding(2.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        Label(if(selected) "${i+1} 下一辆" else "${i+1} · ${q.size}辆",10,pine)
                        Canvas(Modifier.fillMaxSize().track("q$i").graphicsLayer()) {
                            val h=vehicleHeight(size)
                            val rows=5
                            val stride=min(h*1.06f,(size.height-h)/(rows-1))
                            val shift=if(timeline!=null && timeline.entries.any { it.car.lane==i }) (1f-timeline.time/Timeline.SHIFT).coerceAtLeast(0f) else 0f
                            clipRect {
                                for(j in min(rows,q.size)-1 downTo 0) {
                                    val v=q[j]
                                    val at=Offset(center.x,h/2+(j+shift)*stride)
                                    if (j>=visible) fog(at,h)
                                    else car(l.colors[v.color],v.seats,at,h,detail,shift,v.partner?.minus(i))
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(bar),Arrangement.spacedBy(4.dp)) {
                Tool("撤销",Modifier.weight(1f),enabled=s.steps>0) { sounds.silence(); g.undo() }
                Tool("重开",Modifier.weight(1f)) { g.confirm() }
                Tool(if(searching) "查找中" else "提示",Modifier.weight(1f),true,idle && !searching) {
                    searching=true
                    scope.launch {
                        val result=withContext(Dispatchers.Default) { s.solve(2000) }
                        if(g.state===s) {
                            hint=(result as? Search.Win)?.moves?.firstOrNull()
                            searching=false
                            if(result !is Search.Win) {
                                val message=if(result==Search.Impossible) "这条路线无法通关，请撤销" else "暂未找到提示"
                                android.widget.Toast.makeText(context,message,0).show()
                            }
                        }
                    }
                }
                Tool(if(fast) "2× 倍速" else "1× 倍速",Modifier.weight(1f),fast,idle) {
                    fast=!fast
                    prefs.edit().putBoolean("fast",fast).apply()
                }
            }
        }
        positions["area"]?.takeUnless { it.isEmpty }?.let { area ->
            val arc=with(androidx.compose.ui.platform.LocalDensity.current) { 52.dp.toPx() }
            SpriteLayer(area) { gardenScene(g,positions,detail,arc,arc*6/52) }
        }
        g.tracks.forEach { key(it) { Effects(it,positions,detail) } }
    }
}

private fun Car.linkLabel() = when {
    partner==null -> ""
    seats==0 -> "，满载等待搭档"
    else -> "，与第${partner!!+1}列连锁"
}

private fun vehicleHeight(size:Size) =
    min(size.width*1.32f,size.height/4.35f)

@Composable
private fun Effects(timeline:Timeline,positions:Map<String,Rect>,detail:Int) {
    val origin=positions["area"]?.topLeft ?: return
    val board=positions["board"] ?: return
    val level=timeline.before.level
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val t=timeline.time
        for(exit in timeline.exits) {
            val f=(t-exit.start).toFloat()/Timeline.EXIT
            if(f !in 0f..1f) continue
            val bay=positions["p${exit.slot}"] ?: continue
            val h=min(bay.height,bay.width*1.32f)
            val loc=bay.center-origin-Offset(0f,h*f*f*1.8f)
            car(level.colors[exit.car.color],0,loc,h*(1-f*f),detail,f)
        }
        if(t<Timeline.ENTRY) for (enter in timeline.entries) {
            val from=positions["q${enter.car.lane}"] ?: return@Canvas
            val to=positions["p${enter.slot}"] ?: return@Canvas
            val h=vehicleHeight(from.size)
            val u=t.toFloat()/Timeline.ENTRY
            val f=u*u*(3-2*u)
            val start=Offset(from.center.x,from.top+h/2)
            val loc=lerp(start,to.center,f)-origin-Offset(0f,14.dp.toPx()*sin(f*PI).toFloat())
            car(level.colors[enter.car.color],enter.car.seats,loc,h+(min(to.height,to.width*1.32f)-h)*f,detail,u)
        }
        for((e,start) in timeline.flights) {
            if(t<start) break
            if(t>=start+Timeline.FLY+Timeline.SPARK) continue
            val target=positions["p${e.slot}"] ?: continue
            val from=board.topLeft+boardPoint(level,board.width,e.cell)
            val color=paint(level.colors[e.car.color])
            val end=target.center-origin
            val f=(t-start).toFloat()/Timeline.FLY
            if(f<1) {
                val o=lerp(from,target.center,f)-origin-Offset(0f,52.dp.toPx()*4*f*(1-f))
                val r=6.dp.toPx()
                val previous=(f-.12f).coerceAtLeast(0f)
                val tail=lerp(from,target.center,previous)-origin-Offset(0f,52.dp.toPx()*4*previous*(1-previous))
                drawLine(color.copy(alpha=.42f),tail,o,r,StrokeCap.Round)
                drawCircle(Color.White,r*.28f,o-Offset(r*.35f,r*.35f))
            } else {
                val p=(t-start-Timeline.FLY).toFloat()/Timeline.SPARK
                for(k in rays.indices) {
                    val v=rays[k]
                    drawLine(if(k%2==0) gold else Color.White,end+v*(12.dp.toPx()+p*22.dp.toPx()),
                        end+v*(21.dp.toPx()+p*16.dp.toPx()),3.dp.toPx()*(1-p),StrokeCap.Round)
                }
            }
        }
    }
}

private val rays=Array(6) { Offset(cos(it*PI/3).toFloat(),sin(it*PI/3).toFloat()) }

// Both backends consume exactly the same world-space positions and timestamps.
private fun Sprites.gardenScene(g:Session,positions:Map<String,Rect>,detail:Int,arc:Float,r:Float) {
    val origin=positions["area"]?.topLeft ?: return
    val board=positions["board"] ?: return
    val level=g.state.level
    val cells=g.motion?.cells ?: g.state.cells
    val d=board.width*.96f/level.width
    val rim=if(level.id>5) Color(0x99cceaff) else Color(0x88fff1ae)
    cells.forEachIndexed { i,c ->
        if(c>=0) {
            val o=board.topLeft-origin+boardPoint(level,board.width,i)
            put(o-Offset(0f,d*.33f),d*.62f,d*.074f,rim,1f)
        }
    }
    for(track in g.tracks) {
        val t=track.time
        if(t<Timeline.ENTRY) for (enter in track.entries) {
            val from=positions["q${enter.car.lane}"] ?: continue
            val to=positions["p${enter.slot}"] ?: continue
            val h=vehicleHeight(from.size)
            val u=t/Timeline.ENTRY
            val f=u*u*(3-2*u)
            val o=lerp(Offset(from.center.x,from.top+h/2),to.center,f)-origin
            val height=h+(min(to.height,to.width*1.32f)-h)*f
            val car=o-Offset(0f,arc*(14/52f)*sin(f*PI).toFloat())
            if(detail>=1) put(o+Offset(0f,height*.08f),height*.71f,height*.95f,Color(0x30211638),.46f)
            put(car,height*.62f,height*.93f,paint(level.colors[enter.car.color]),.42f)
        }
        if(detail>=3) {
            val phase=t/track.duration
            for(i in 0..9) {
                val at=board.topLeft-origin+Offset((.04f+.1f*i)*board.width,
                    (.5f+.43f*sin(i*2.4f)-.06f*phase)*board.height)
                put(at,r*.66f,r*.66f,rim.copy(alpha=.65f*sin(phase*PI).toFloat().coerceIn(0f,1f)),1f)
            }
            for(exit in track.exits) {
                val f=(t-exit.start)/Timeline.EXIT
                if(f !in 0f..1f) continue
                val bay=positions["p${exit.slot}"] ?: continue
                val h=min(bay.height,bay.width*1.32f)
                for(v in rays) {
                    val petal=bay.center-origin+v*h*(.18f+f*.85f)-Offset(0f,h*f*.5f)
                    put(petal,h*.09f,h*.055f,paint(level.colors[exit.car.color]).copy(alpha=1-f),1f)
                }
            }
        }
        for((e,start) in track.flights) {
            val f=(t-start)/Timeline.FLY
            if(f<0f) break
            if(f>=1f) continue
            val target=positions["p${e.slot}"] ?: continue
            val from=board.topLeft+boardPoint(level,board.width,e.cell)
            val o=lerp(from,target.center,f)-origin-Offset(0f,arc*4*f*(1-f))
            val color=paint(level.colors[e.car.color])
            if(detail>=2) for(k in 2..4) put(o,r*k*1.2f,r*k*1.2f,color.copy(alpha=.08f),1f)
            put(o,r*3.2f,r*3.2f,color.copy(alpha=.3f),1f)
            put(o,r*2,r*2,color,.42f)
        }
    }
}
