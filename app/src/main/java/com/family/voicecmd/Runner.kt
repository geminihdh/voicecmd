package com.family.voicecmd

import android.content.Context
import android.content.Intent

// 말한 명령을 실제로 실행해요. (듣는 서비스와 "명령 시험"이 같이 써요)
object Runner {
    fun installedApps(ctx: Context): List<AppInfo> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return ctx.packageManager.queryIntentActivities(i, 0).map { AppInfo(it.loadLabel(ctx.packageManager).toString(), it.activityInfo.packageName) }.distinctBy { it.pkg }
    }
    // 말한(쓴) 문장을 그대로 받아 실행해요. 돌려주는 글: 지금 바로 알려 줄 안내 (실행이 시작되면 null). 실행이 끝나면 done 을 불러요.
    fun runText(ctx: Context, cfg: Config, text: String, done: (FlowResult) -> Unit = {}): String? {
        val apps = installedApps(ctx)
        CommandParser.resolve(text, apps)?.let { return run(ctx, cfg, it.first, done) }
        ControlParser.parse(text)?.let { c ->
            if (c.kind == Control.Kind.END) { done(FlowResult(true, "알겠어요.")); return null }
            val a = A11yService.instance ?: return "접근성 서비스가 꺼져 있어요. 앱에서 먼저 켜 주세요."
            Bus.log("▶ 실행: $c"); a.control(c, done); return null
        }
        val c = CommandParser.parse(text)
        return if (c == null) "명령으로 이해하지 못했어요: \"$text\" (예: \"유튜브 손흥민 검색해줘\", \"스크롤 내려줘\", \"뒤로 가기\")" else "'${c.appSpoken}' 앱을 찾지 못했어요. \"앱 이름 연결 확인\"으로 확인해 보세요."
    }
    fun run(ctx: Context, cfg: Config, cmd: Command, done: (FlowResult) -> Unit = {}): String? {
        val app = AppMatcher.find(cmd.appSpoken, installedApps(ctx)) ?: return "'${cmd.appSpoken}' 앱을 찾지 못했어요."
        val a11y = A11yService.instance ?: return "접근성 서비스가 꺼져 있어요. 앱에서 먼저 켜 주세요."
        Bus.log("▶ 실행: $cmd → ${app.label}")
        if (cmd.kind == Command.Kind.OPEN) { val ok = a11y.open(app.label, app.pkg); done(FlowResult(ok, if (ok) "${app.label}을(를) 열었어요." else "${app.label}을(를) 열 수 없어요.")); return null }
        a11y.search(app.label, app.pkg, cmd.query, cfg.profile, done); return null
    }
}
