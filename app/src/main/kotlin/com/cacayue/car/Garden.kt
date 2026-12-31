package com.cacayue.car

import android.animation.ValueAnimator
import android.app.Activity
import android.view.Display
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlin.math.*

private val qualities = listOf("自动", "标准", "高", "极致")
private fun Display.rates() = supportedModes.filter {
    it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight
}.map { it.refreshRate.roundToInt() }.filter { it in listOf(60,90,120,144) }.distinct().sorted()

@Composable
fun GraphicsSettings() {
    val prefs = LocalContext.current.getSharedPreferences("feedback",0)
    val options = listOf(0) + LocalView.current.display.rates()
    var quality by remember { mutableIntStateOf(prefs.getInt("quality",0)) }
    var rate by remember { mutableIntStateOf(prefs.getInt("rate",0).takeIf { it in options } ?: 0) }
    Label("画面与动态效果",20)
    Action("画质 · "+qualities[quality],Modifier.fillMaxWidth()) {
        quality = (quality+1)%qualities.size
        prefs.edit().putInt("quality",quality).apply()
    }
    Action("刷新率 · "+if(rate==0) "自动" else "$rate Hz",Modifier.fillMaxWidth()) {
        rate = options[(options.indexOf(rate)+1)%options.size]
        prefs.edit().putInt("rate",rate).apply()
    }
    Label("点按切换。实际刷新率由设备决定。",12)
}

@Composable
fun gardenDetail(active:Boolean):Int {
    val view = LocalView.current
    val window = (LocalContext.current as Activity).window
    val prefs = view.context.getSharedPreferences("feedback",0)
    val quality = remember { prefs.getInt("quality",0) }
    val rate = remember { prefs.getInt("rate",0) }
    var detail by remember { mutableIntStateOf(3) }
    var stable by remember { mutableIntStateOf(0) }
    DisposableEffect(active,window) {
        val previous = window.attributes.preferredRefreshRate
        if(active) {
            val rates = view.display.rates()
            val target = rate.takeIf { it in rates } ?: rates.lastOrNull()
            if(target!=null) window.attributes = window.attributes.apply { preferredRefreshRate=target.toFloat() }
        }
        onDispose {
            if(active) window.attributes = window.attributes.apply { preferredRefreshRate=previous }
        }
    }
    LaunchedEffect(active,quality) {
        if(!active || quality!=0) return@LaunchedEffect
        var last = withFrameNanos { it }
        var missed = 0

        while(true) {
            val now = withFrameNanos { it }
            val late = (now-last)*view.display.refreshRate > 1_500_000_000f
            last = now
            missed = if(late) missed+1 else max(0,missed-1)
            stable = if(late) 0 else stable+1
            if(missed>=4) { detail=max(0,detail-1); missed=0 }
            if(stable>=48) { detail=min(3,detail+1); stable=0 }
        }
    }
    return when(quality) { 0->detail; 1->0; 2->2; else->3 }
}

@Composable
fun Bloom(level:Level) {
    var progress by remember(level) { mutableFloatStateOf(0f) }
    if(!ValueAnimator.areAnimatorsEnabled() || progress>=1f) return
    LaunchedEffect(level) {
        val start = withFrameNanos { it }
        while(progress<1f) withFrameNanos { progress=(it-start)/1_400_000_000f }
    }
    Column(Modifier.fillMaxWidth().clickable { progress=1f }) {
        Canvas(Modifier.fillMaxWidth().height(124.dp)) {
            val unit = size.height*.85f/level.width
            level.cells.forEachIndexed { index,c ->
                if(c<0) return@forEachIndexed
                val delta = Offset(index%level.width+.5f-level.width/2f,index/level.width+.5f-level.height/2f)
                val phase = (progress*2f-delta.getDistance()/level.width).coerceIn(0f,1f)
                val spread = 1f-(1f-phase).pow(3)
                val at = center+delta*(unit*spread)
                drawCircle(ink,unit*.57f*spread,at)
                drawCircle(paint(level.colors[c]),unit*.45f*spread,at)
            }
        }
        Label("跳过绽放",12,pine)
    }
}
