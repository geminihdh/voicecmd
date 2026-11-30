package com.family.voicecmd

import android.content.Context

class Config(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("config", Context.MODE_PRIVATE)
    var wakePhrase: String get() = p.getString("wake", "대현폰 도와줘") ?: ""; set(v) { p.edit().putString("wake", v.trim().take(20)).apply() }
    var wakeSens: Int get() = p.getInt("wsens", 2); set(v) { p.edit().putInt("wsens", v.coerceIn(1, 5)).apply() }
    var idleSec: Int get() = p.getInt("idle", 60); set(v) { p.edit().putInt("idle", v).apply() }     // 계속 모드에서 이만큼 말이 없으면 끝내요
    var profile: String get() = p.getString("profile", "") ?: ""; set(v) { p.edit().putString("profile", v.trim().take(20)).apply() }   // 넷플릭스 프로필 이름(비우면 직접 고르기)
    var runWhenLocked: Boolean get() = p.getBoolean("queue", true); set(v) { p.edit().putBoolean("queue", v).apply() }     // 잠겨 있으면 기억해 두었다가 풀면 실행
}
