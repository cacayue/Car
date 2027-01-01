package com.cacayue.car

import androidx.compose.runtime.*
import androidx.compose.foundation.*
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
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

val ink = Color(0xff523725)
val cream = Color(0xfffff6eb)
val paper = Color(0xfffffaed)
val gold = Color(0xfff4c85e)
val pine = Color(0xff845936)
val line = Color(0xffbdb9a2)
private val motifs = listOf("紫顶小屋","山茶花窗","四叶草","风铃花","金盏","海棠","雪绒花","星芒","春日回旋","花路长街")
val names = List(levelCount) { i -> if (i==levelCount-1) "花路终点" else motifs[i%CHAPTER_SIZE] }
fun no(n:Int) = n.toString().padStart(2,'0')
fun title(id:Int) = "第 ${no(id)} 关 · ${names[id-1]}"

class MainActivity:ComponentActivity() {
    private val game by viewModels<Session>()
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CarApp(game) }
    }
    override fun onConfigurationChanged(newConfig:android.content.res.Configuration) {
        if (game.tracks.isNotEmpty()) game.settle()
        super.onConfigurationChanged(newConfig)
    }
    override fun onPause() {
        if (game.tracks.isNotEmpty()) game.settle()
        super.onPause()
    }
}

@Composable
fun Label(s:String,size:Int=14,color:Color=ink,mono:Boolean=false) {
    Text(s,color=color,fontSize=size.sp,fontWeight=FontWeight.Bold,
        fontFamily=if(mono) FontFamily.Monospace else FontFamily.SansSerif)
}

@Composable
fun Action(s:String,m:Modifier=Modifier,primary:Boolean=false,enabled:Boolean=true,click:()->Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(m.defaultMinSize(48.dp,if(primary) 56.dp else 51.dp).clip(shape)
        .background(if(!enabled) Color(0xffe9e5d7) else if(primary) gold else paper)
        .border(1.dp,if(primary) ink else line,shape)
        .clickable(enabled=enabled,role=Role.Button,onClick=click).padding(6.dp),contentAlignment=Center) {
        Label(s,16,if(enabled) ink else Color(0xff656e64))
    }
}

@Composable
fun CarApp(g:Session) {
    BackHandler(g.page!=Page.HOME || g.panel!=null) { g.back() }
    val w = LocalConfiguration.current.screenWidthDp
    val margin = if(g.page==Page.GAME) 8 else when { w<=348 -> 13; w<=375 -> 16; else -> 20 }
    Box(Modifier.fillMaxSize().background(if(g.page==Page.GAME && g.save.id>5) Color(0xffe4e5f5) else cream).safeDrawingPadding(),contentAlignment=Alignment.TopCenter) {
        Column(Modifier.widthIn(max=if(g.page==Page.GAME) 1120.dp else 540.dp).fillMaxSize().padding(horizontal=margin.dp,vertical=6.dp)
            .then(if(g.panel!=null) Modifier.clearAndSetSemantics {} else Modifier)) {
            when(g.page) {
                Page.HOME -> Home(g)
                Page.GAME -> key(g.save.id) { GameScreen(g) }
                else -> Directory(g)
            }
        }
        g.panel?.let { Overlay(g,it) }
    }
}

@Composable
fun ColumnScope.Home(g:Session) {
    val id = if(g.active) g.save.id else g.save.highest
    Row(Modifier.fillMaxWidth(),Arrangement.SpaceBetween,Alignment.CenterVertically) {
        Label("✳  CAR",16,pine,true)
        Action("⚙",Modifier.semantics { contentDescription="设置" }) { g.navigate(Page.HELP) }
    }
    Label("花路.",58)
    Label("选五列车队，拼出一段花路。")
    Image(painterResource(R.drawable.garden),null,Modifier.weight(1f).fillMaxWidth().padding(vertical=16.dp))
    Action((if(g.active) "继续游戏" else "开始游戏")+"    →\n"+title(id),Modifier.fillMaxWidth(),true) { g.open(id) }
    Spacer(Modifier.height(8.dp))
    Action("▦  选关",Modifier.fillMaxWidth()) { g.navigate(Page.LEVELS) }
    Spacer(Modifier.height(12.dp))
    Label("五章 · 50 关 · 离线游玩",12,pine)
}

@Composable
fun Directory(g:Session) {
    var chapter by remember(g.save.highest) { mutableIntStateOf((g.save.highest-1)/CHAPTER_SIZE) }
    val offset=chapter*CHAPTER_SIZE
    Box(Modifier.fillMaxWidth(),contentAlignment=Center) {
        Action("←",Modifier.align(Alignment.CenterStart)) { g.back() }
        Label(if(g.page==Page.HELP) "设置" else "选关",22)
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical=10.dp),Arrangement.spacedBy(9.dp)) {
        if(g.page==Page.HELP) {
            GraphicsSettings()
            Label("玩法说明",24)
            Label("选关星数表示通关最少需要的车位。观察每列前五辆，给能打开外圈的车留一个位置。",14)
            Label("每列最后三辆有迷雾，排到队首时揭开。点车道，队首车辆驶入第一个空车位。\n\n汽车只接同色、从外侧能碰到的格子。单车坐满就走，箭头双车一起入位，两辆都满才一起走。\n\n堵车时可以撤销上一手，或重开本关。",16)
        } else {
            Row(Modifier.fillMaxWidth().background(pine,RoundedCornerShape(18.dp)).padding(14.dp),
                Arrangement.SpaceBetween,Alignment.CenterVertically) {
                Column {
                    Label("第 ${chapter+1} 章",12,paper)
                    Label("花路车队",24,paper)
                    Label("${g.save.done.size} / ${g.levels.size} 已完成",13,gold)
                }
                Board(g.levels[offset+CHAPTER_SIZE-1].start(),Modifier.size(84.dp))
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                for (i in layoutFiles.indices) {
                    val selected=i==chapter
                    Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp))
                        .background(if(selected) pine else paper)
                        .clickable(role=Role.Tab) { chapter=i }
                        .semantics { this.selected=selected },contentAlignment=Center) {
                        Label("第${i+1}章",13,if(selected) paper else pine)
                    }
                }
            }
            for(row in 0 until CHAPTER_SIZE/2) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                for(id in offset+row*2+1..offset+row*2+2) {
                    val done = id in g.save.done
                    val open = id<=g.save.highest
                    val shape = RoundedCornerShape(13.dp)
                    Row(Modifier.weight(1f).heightIn(min=68.dp).clip(shape)
                        .background(if(done) paper else if(open) Color(0xffffe5a8) else Color(0xffebe6d6))
                        .border(if(open&&!done) 2.dp else 1.dp,if(open&&!done) Color(0xff996511) else line,shape)
                        .clickable(enabled=open,role=Role.Button) { g.open(id) }.padding(9.dp),
                        Arrangement.spacedBy(7.dp),Alignment.CenterVertically) {
                        Label(no(id),18,mono=true)
                        Column {
                            Label(names[id-1])
                            Label("★".repeat(requiredSlots[id-1]),11,Color(0xff945006))
                            Label(if(done) "✓ 已完成" else if(open) "▷ 可玩" else "🔒 未解锁",12,pine)
                        }
                    }
                }
            }
            Label(if(g.save.done.size==g.levels.size) "全部通关，可任选一关重玩。" else "完成当前关，即可解锁下一关。",13)
        }
    }
}

@Composable
fun Overlay(g:Session,p:Panel) {
    val id = g.save.id
    val last = id==g.levels.size
    val (heading,body) = when(p) {
        Panel.PAUSE -> "已暂停" to "继续时，从现在的棋盘接着玩。"
        Panel.RESET -> "重开本关？" to "车队和棋盘回到开局。已完成关卡与解锁进度会保留。"
        Panel.JAM -> "堵车了" to "车位已满，没有车能继续接客。撤销上一步，再换一列试试。"
        Panel.WIN -> if(last) "本版完成" to "全部 50 关已完成，可以从选关重玩。"
            else "通关了！" to "棋盘已清空。第 ${no(id+1)} 关可玩。"
        Panel.ERROR -> "这一步未保存" to "写入失败，进度未变。请检查存储空间后重试。"
        Panel.INVALID -> "无法恢复这一局" to "${g.invalid}，原存档已保留。可以重新开始本关。"
    }
    val middle = p==Panel.PAUSE || p==Panel.ERROR
    Dialog({ g.back() },DialogProperties(dismissOnClickOutside=false,usePlatformDefaultWidth=false)) {
        Box(Modifier.fillMaxSize().background(pine.copy(alpha=.32f)).safeDrawingPadding(),
            contentAlignment=if(middle) Center else Alignment.BottomCenter) {
            Column(Modifier.padding(horizontal=if(middle) 16.dp else 0.dp).widthIn(max=480.dp).fillMaxWidth()
                .background(paper,RoundedCornerShape(23.dp)).verticalScroll(rememberScrollState()).padding(20.dp)
                .semantics { paneTitle=heading },Arrangement.spacedBy(10.dp)) {
                if(p==Panel.WIN) Bloom(g.state.level)
                Label(title(id),13)
                Label(heading,25,if(p in listOf(Panel.JAM,Panel.ERROR,Panel.INVALID)) Color(0xff8f392f) else ink)
                Text(body,color=ink,fontSize=15.sp)
                val full = Modifier.fillMaxWidth()
                when(p) {
                    Panel.RESET -> {
                        Action("保留本局",full,true) { g.back() }
                        Action("确认重开",full) { g.start(id) }
                    }
                    Panel.WIN -> {
                        if(!last) Action("下一关",full,true) { g.start(id+1) }
                        Action("返回选关",full,last) { g.navigate(Page.LEVELS) }
                    }
                    Panel.ERROR -> {
                        Action("重试",full,true) { g.retry(true) }
                        Action("暂不重试",full) { g.retry(false) }
                    }
                    else -> {
                        if(p==Panel.PAUSE) Action("继续游戏",full,true) { g.back() }
                        if(p==Panel.JAM) Action("撤销一步",full,true) { g.undo() }
                        Action("重开本关",full,p==Panel.INVALID) { g.confirm() }
                        Action("回首页",full) { g.navigate(Page.HOME) }
                    }
                }
            }
        }
    }
}
