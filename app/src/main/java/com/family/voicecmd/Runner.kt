package com.family.voicecmd

import android.content.Context
import android.content.Intent

// 말한 명령을 실제로 실행해요. (듣는 서비스와 "명령 시험"이 같이 써요)
object Runner {
    fun installedApps(ctx: Context): List<AppInfo> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return ctx.packageManager.queryIntentActivities(i, 0).map { AppInfo(it.loadLabel(ctx.packageManager).toString(), it.activityInfo.packageName) }.distinctBy { it.pkg }
    }
    // 돌려주는 글: 지금 바로 알려 줄 안내 (실행이 시작되면 null → 결과는 기록에 남아요)
    fun run(ctx: Context, cfg: Config, cmd: Command, done: (FlowResult) -> Unit = {}): String? {
        val app = AppMatcher.find(cmd.appSpoken, installedApps(ctx)) ?: return "'${cmd.appSpoken}' 앱을 찾지 못했어요."
        val a11y = A11yService.instance ?: return "접근성 서비스가 꺼져 있어요. 앱에서 먼저 켜 주세요."
        Bus.log("▶ 실행: $cmd → ${app.label}")
        if (cmd.kind == Command.Kind.OPEN) { a11y.open(app.label, app.pkg); return null }
        a11y.search(app.label, app.pkg, cmd.query, cfg.profile, done); return null
    }
}
