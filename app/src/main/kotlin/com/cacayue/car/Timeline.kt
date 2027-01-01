package com.cacayue.car

import androidx.compose.runtime.*

data class Flight(val pick:Event.Pick,val start:Int)
data class Exit(val car:Car,val slot:Int,val start:Int)

// 时间线只消费已保存的事件；最后一格落下后，尾效继续独立绘制。
class Timeline(val before:State, events:List<Event>) {
    val entries = events.filterIsInstance<Event.Enter>()
    val flights = ArrayList<Flight>()
    val exits = ArrayList<Exit>()
    val cells = before.cells.toMutableStateList()
    val bays = before.parked.toMutableStateList()
    val counts = IntArray(before.level.colors.size).also { a ->
        for (c in before.cells) if (c>=0) a[c]++
    }.map { mutableIntStateOf(it) }
    var collected by mutableIntStateOf(before.level.total-counts.sumOf { it.intValue })
        private set
    var time by mutableFloatStateOf(0f)
        private set
    private var launched = 0
    private var landed = 0
    val ready:Int
    val duration:Int

    init {
        for (event in events) when(event) {
            is Event.Pick -> flights.add(Flight(event,ENTRY+22*flights.size))
            is Event.Leave -> exits.add(Exit(event.car,event.slot,flights.last().start+FLY))
            else -> Unit
        }
        ready = flights.lastOrNull()?.let { it.start+FLY } ?: ENTRY
        duration = maxOf(ready + if(flights.isEmpty()) 0 else SPARK,
            exits.lastOrNull()?.let { it.start+EXIT } ?: 0)
    }

    fun advance(now:Float, sound:GameSound?) {
        if (time<ENTRY && now>=ENTRY) entries.forEach { bays[it.slot]=it.car }
        while (launched<flights.size && flights[launched].start<=now) {
            val pick=flights[launched++].pick
            cells[pick.cell]=-1
            counts[pick.car.color].intValue--
            collected++
        }
        var tone:Int?=null
        while (landed<flights.size && flights[landed].start+FLY<=now) {
            val pick=flights[landed].pick
            bays[pick.slot]=pick.car
            if (landed%3==0) tone=landed
            landed++
        }
        for (exit in exits) if (exit.start>time && exit.start<=now) bays[exit.slot]=null
        tone?.let { sound?.play(R.raw.drop,1f+it%9*.055f) }
        if (exits.any { it.start>time && it.start<=now }) sound?.play(R.raw.depart)
        time=now
    }

    companion object {
        const val ENTRY=220
        const val SHIFT=160
        const val FLY=220
        const val SPARK=150
        const val EXIT=200
    }
}
