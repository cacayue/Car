package com.cacayue.car

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import kotlinx.serialization.json.*
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE

enum class Page { HOME, LEVELS, GAME, HELP }
enum class Panel { PAUSE, RESET, JAM, WIN, ERROR, INVALID }
data class Save(val id:Int=1,val moves:List<Int> = emptyList(),val done:Set<Int> = emptySet(),val highest:Int=1) {
    fun encode() = buildJsonObject {
        put("saveVersion",1); put("campaignVersion",11); put("rulesVersion",4)
        put("id",id); put("highest",highest)
        putJsonArray("moves") { moves.forEach { add(it) } }
        putJsonArray("done") { done.sorted().forEach { add(it) } }
    }.toString()
}
private class Selection(val position:State,val car:Car)

class Session(app:Application):AndroidViewModel(app) {
    val levels = decodePack { app.assets.open(it).bufferedReader().use { r -> r.readText() } }
    private val file = File(app.filesDir,"progress.json")
    var page by mutableStateOf(Page.HOME)
    var panel by mutableStateOf<Panel?>(null)
    var save by mutableStateOf(Save())
        private set
    var state by mutableStateOf(levels.first().start())
        private set
    val tracks = mutableStateListOf<Timeline>()
    private var selection by mutableStateOf<Selection?>(null)
    val queued get() = selection?.car?.lane
    var notice by mutableStateOf<String?>(null)
        private set
    fun clearNotice() { notice=null }
    var motion by mutableStateOf<Timeline?>(null)
        private set
    var active by mutableStateOf(file.exists())
    var invalid by mutableStateOf<String?>(null)
    private var previous:Panel? = null
    private var failedFrom:Panel? = null
    private var retryAction:(()->Unit)? = null

    init {
        if (active) try {
            val obj = Json.parseToJsonElement(file.readText()).jsonObject
            val version = obj.number("campaignVersion")
            val legacy = version in 1..10
            if (legacy) require(obj.number("rulesVersion")==when(version) { 8,9,10 -> 4; 7 -> 3; 6 -> 2; else -> 1 }) else obj.requireVersion()
            require(obj.number("saveVersion")==1)
            val id = obj.number("id")
            val high = obj.number("highest")
            val done = obj.ints("done").toSet()
            val limit=if (legacy) CHAPTER_SIZE else levels.size
            require(high in 1..limit && id in 1..high && done.all { it in 1..high })
            require((1 until high).all { it in done } && (high==limit || high !in done))
            if (version in 9..10) require(obj.number("layout") in layoutFiles.indices)
            val clearedLegacy=legacy && limit in done
            save = Save(if (clearedLegacy) limit+1 else id,emptyList(),done,if (clearedLegacy) limit+1 else high)
            val moves = if (legacy) {
                val backup = File(app.filesDir,"progress-v$version.json")
                if (!backup.exists()) file.copyTo(backup)
                emptyList()
            } else obj.ints("moves")
            state = levels[save.id-1].replay(moves)
            save = save.copy(moves=moves)
            active = state.result!=Result.WIN
        } catch (e:Exception) {
            invalid = if (e.message?.contains("车道")==true) "存档中的车道无效" else "存档无法读取或版本不兼容"
        }
    }

    private fun commit(candidate:Save,next:State,animation:Timeline?=null) {
        val updated = if (next.result==Result.WIN) candidate.copy(done=candidate.done+candidate.id,
            highest=maxOf(candidate.highest,minOf(levels.size,candidate.id+1))) else candidate
        try {
            if (invalid!=null && file.exists()) file.copyTo(File.createTempFile("original-",".json",file.parentFile),true)
            val started = android.os.SystemClock.elapsedRealtimeNanos()
            val temp = File(file.parentFile,"progress.tmp")
            temp.outputStream().use { it.write(updated.encode().toByteArray()); it.fd.sync() }
            Files.move(temp.toPath(),file.toPath(),ATOMIC_MOVE)
            android.util.Log.d("CarSave","commitUs="+(android.os.SystemClock.elapsedRealtimeNanos()-started)/1000)
        } catch (e:IOException) {
            cancelPlayback()
            failedFrom = panel
            retryAction = { commit(candidate,next,animation) }
            panel = Panel.ERROR
            return
        }
        invalid = null
        save = updated
        state = next
        active = next.result!=Result.WIN
        page = Page.GAME
        motion = animation
        panel = null
        if (animation==null) settle() else {
            tracks.add(animation)
            notice = if (animation.flights.isEmpty()) "暂时接不到，先占一位" else null
        }
    }
    fun retry(run:Boolean) {
        val action = retryAction
        retryAction = null
        panel = failedFrom
        if (run) action?.invoke()
    }
    fun open(id:Int) {
        if (invalid!=null) panel = Panel.INVALID
        else if (active && id==save.id) { page=Page.GAME; if (!finishIfSolved(save,state)) settle() }
        else start(id)
    }
    fun start(id:Int) {
        commit(save.copy(id=id,moves=emptyList()),levels[id-1].start())
    }
    fun dispatch(lane:Int) {
        if (panel!=null || page!=Page.GAME || lane !in state.actions) return
        val activeTurn=motion
        if (activeTurn==null) {
            send(lane)
            return
        }
        if (activeTurn.entries.any { it.car.lane==lane } && activeTurn.time<Timeline.SHIFT) {
            notice="等新队首到位"
            return
        }
        when (queued) {
            null -> {
                selection=Selection(state,state.lanes[lane].first())
                notice=null
            }
            lane -> {
                selection=null
                notice=null
            }
            else -> notice="已选第${queued!!+1}列，再点该列取消"
        }
    }

    private fun send(lane:Int) {
        val turn=state.step(lane) ?: return
        val candidate = save.copy(moves=save.moves+lane)
        if (!finishIfSolved(candidate,turn.next)) commit(candidate,turn.next,Timeline(state,turn.events))
    }

    private fun finishIfSolved(candidate:Save,position:State):Boolean {
        val suffix = position.autoFinish() ?: return false
        val moves = candidate.moves + suffix.moves
        commit(candidate.copy(moves=moves),position.level.replay(moves))
        return true
    }

    fun collected(track:Timeline) {
        if (motion!==track || state.result!=Result.PLAY) return
        val next=selection
        selection=null
        motion=null
        if (next!=null && next.position===state && next.car.lane in state.actions &&
            state.lanes[next.car.lane].firstOrNull()==next.car) send(next.car.lane)
    }

    fun finished(track:Timeline) {
        tracks.remove(track)
        if (motion===track) settle()
    }

    private fun cancelPlayback() {
        selection=null
        notice=null
        motion=null
        tracks.clear()
    }
    fun undo() {
        if (save.moves.isEmpty()) return
        cancelPlayback()
        val shorter = save.copy(moves=save.moves.dropLast(1))
        commit(shorter,state.level.replay(shorter.moves))
    }
    fun settle() {
        cancelPlayback()
        panel = when(state.result) {
            Result.JAM -> Panel.JAM
            Result.WIN -> Panel.WIN
            else -> null
        }
    }
    fun pause() {
        settle()
        if (panel==null) panel=Panel.PAUSE
    }
    fun confirm() { cancelPlayback(); previous=panel; panel=Panel.RESET }
    fun navigate(to:Page) { cancelPlayback(); page=to; panel=null }
    fun back() {
        when(panel) {
            Panel.RESET -> panel=previous
            Panel.ERROR -> retry(false)
            Panel.WIN -> navigate(Page.LEVELS)
            Panel.JAM, Panel.INVALID -> navigate(Page.HOME)
            Panel.PAUSE -> panel=null
            null -> if (page==Page.GAME) pause() else navigate(Page.HOME)
        }
    }
}
