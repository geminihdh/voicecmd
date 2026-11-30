package com.family.voicecmd

enum class State { OFF, LISTENING, COMMAND, WORKING, ERROR }
object Bus {
    @Volatile var state = State.OFF
    @Volatile var message = ""
    @Volatile var db = -90.0
    @Volatile var thr = -54.0
    private val log = ArrayList<String>()
    @Synchronized fun log(s: String) { val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.KOREA).format(java.util.Date()); log.add("$t  $s"); while (log.size > 30) log.removeAt(0) }
    @Synchronized fun recent(): List<String> = log.toList()
    fun set(s: State, m: String = "") { state = s; message = m }
}
