package com.family.voicecmd

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var cfg: Config
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var pill: TextView; private lateinit var msg: TextView; private lateinit var mainBtn: TextView
    private lateinit var wakeStatus: TextView; private lateinit var a11yStatus: TextView; private lateinit var result: TextView; private lateinit var logBox: LinearLayout
    private var enrolling = false
    private val tick = object : Runnable { override fun run() { refresh(); handler.postDelayed(this, 700) } }
    companion object { const val REQ_PERM = 31; const val REQ_PERM_ENROLL = 32 }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); cfg = Config(this)
        window.statusBarColor = C.BG; window.navigationBarColor = C.BG
        @Suppress("DEPRECATION") window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        setContentView(build()); refresh()
    }
    override fun onResume() { super.onResume(); handler.removeCallbacks(tick); handler.post(tick) }
    override fun onPause() { handler.removeCallbacks(tick); super.onPause() }

    private fun card(title: String, sub: String? = null): LinearLayout {
        val c = card(16); c.addView(tv(title, 18f, C.INK, 2))
        if (sub != null) c.addView(tv(sub, 13.5f, C.MUTED).apply { setLineSpacing(0f, 1.25f) }, lp(MATCH, WRAP, 0f, 0, 4, 0, 10)) else c.addView(View(this), lp(MATCH, 10))
        return c
    }
    private fun seek(max: Int, value: Int, onChange: (Int) -> Unit): SeekBar = SeekBar(this).apply {
        this.max = max; progress = value; progressTintList = ColorStateList.valueOf(C.PRIMARY); thumbTintList = ColorStateList.valueOf(C.PRIMARY_DARK)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { if (u) onChange(p) }; override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {} })
    }
    private fun watch(et: EditText, f: (String) -> Unit) { et.addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable?) { f(s?.toString() ?: "") }; override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {} }) }
    private fun note(t: String) = tv(t, 12.5f, C.MUTED).apply { setLineSpacing(0f, 1.25f) }

    private fun build(): View {
        val sv = ScrollView(this).apply { setBackgroundColor(C.BG); isVerticalScrollBarEnabled = false }
        val col = vbox(16).apply { setPadding(dp(16), dp(20), dp(16), dp(32)) }
        sv.addView(col, android.widget.FrameLayout.LayoutParams(MATCH, WRAP))
        col.addView(tv("말로 시키기", 28f, C.INK, 2), lp(MATCH, WRAP, 0f, 2, 0, 2, 4))
        col.addView(tv("호출어로 부른 뒤 \"넷플릭스에서 ○○ 검색해줘\"처럼 말하면, 폰이 앱을 열고 검색까지 해 줘요.", 14f, C.MUTED).apply { setLineSpacing(0f, 1.25f) }, lp(MATCH, WRAP, 0f, 2, 0, 2, 16))

        // ----- 상태 -----
        val st = card(18)
        pill = pill("꺼져 있어요", C.MUTED, C.FIELD, 13f); st.addView(hbox().apply { addView(pill) })
        msg = tv("", 14.5f, C.MUTED).apply { setLineSpacing(0f, 1.25f) }; st.addView(msg, lp(MATCH, WRAP, 0f, 0, 10, 0, 10))
        mainBtn = button("듣기 시작") { toggleListen() }; st.addView(mainBtn, lp(MATCH, WRAP))
        st.addView(button("🎙 지금 말하기 (호출어 없이)", false) { speakNow() }, lp(MATCH, WRAP, 0f, 0, 10, 0, 0))
        col.addView(st, lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        // ----- 필수 설정 -----
        val se = card("먼저 켜야 하는 것", "다른 앱 화면을 눌러 주려면 \"접근성\"을 켜야 해요.")
        a11yStatus = tv("", 15f, C.INK, 1); se.addView(a11yStatus, lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
        se.addView(button("♿ 접근성 설정 열기") { try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (e: Exception) { toast(this, "설정을 열 수 없어요.") } }, lp(MATCH, WRAP))
        se.addView(note("1) 설정 화면에서 \"설치된 앱\"(또는 \"다운로드한 앱\") → \"말로 시키기\"를 눌러 켜요.\n2) 켜지지 않고 \"제한된 설정\" 안내가 뜨면: 폰 설정 → 앱 → 말로 시키기 → 오른쪽 위 ⋮ → \"제한된 설정 허용\"을 먼저 누르고 다시 켜요. (안드로이드 13 이상)\n3) 이 권한은 화면을 읽고 누를 수 있는 강한 권한이에요. 이 앱은 명령을 실행하는 동안 해당 앱 화면만 읽고, 내용을 저장하거나 밖으로 보내지 않아요."), lp(MATCH, WRAP, 0f, 0, 10, 0, 0))
        col.addView(se, lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        // ----- 호출어 -----
        val wk = card("호출어 (내 목소리로 등록)", "이 말을 하면 폰이 \"띠\" 소리를 내고 명령을 기다려요. 세 글자 이상, 평소 잘 안 쓰는 말이 좋아요.")
        val et = input("호출어 (예: 폰아 도와줘)", cfg.wakePhrase, max = 20); watch(et) { cfg.wakePhrase = it }
        wk.addView(label("호출어")); wk.addView(et, lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        wakeStatus = tv("", 14.5f, C.INK, 1); wk.addView(wakeStatus, lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        wk.addView(hbox().apply {
            addView(button("🎙️ 등록하기") { openEnroll() }, LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(button("삭제", false, true) { PersonalStore.delete(filesDir); ListenService.reload(); toast(this@MainActivity, "등록한 목소리를 지웠어요.") }, LinearLayout.LayoutParams(WRAP, WRAP).also { it.leftMargin = dp(8) })
        })
        val sTxt = tv("", 14f, C.MUTED, 1); fun sLabel() { sTxt.text = "민감도 ${cfg.wakeSens} / 5  (" + listOf("아주 엄격", "엄격 · 추천", "보통", "민감", "아주 민감")[cfg.wakeSens - 1] + ")" }; sLabel()
        wk.addView(sTxt, lp(MATCH, WRAP, 0f, 0, 12, 0, 0)); wk.addView(seek(4, cfg.wakeSens - 1) { p -> cfg.wakeSens = p + 1; sLabel(); ListenService.reload() }, lp(MATCH, WRAP, 0f, 0, 2, 0, 6))
        wk.addView(note("호출어를 바꾸면 다시 등록해야 해요. 등록한 소리는 폰 안에만 저장돼요. 등록한 사람의 목소리에 맞춰져요."))
        col.addView(wk, lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        // ----- 계속 모드 + 말할 수 있는 명령 -----
        val co = card("계속 모드 (손 안 쓰고 이어서 말하기)", "호출어를 부른 뒤 \"계속\"이라고 먼저 말하면, 호출어 없이 명령을 이어서 받아요. \"그만\"이나 \"끝\"이라고 하면 끝나요.")
        co.addView(tv("예) \"${cfg.wakePhrase}\" → (띠) → \"계속 유튜브 손흥민 검색해줘\" → (띠) → \"첫 번째 영상 틀어줘\" → (띠) → \"스크롤 내려줘\" → … → \"그만\"", 13.5f, C.PRIMARY_DARK, 1).apply { setPadding(dp(12), dp(10), dp(12), dp(10)); fill(C.PRIMARY_SOFT, 12); setLineSpacing(0f, 1.25f) }, lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        co.addView(tv("말이 없으면 끝나는 시간", 14f, C.MUTED, 1), lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
        val idleChips = FlowLayout(this, 8, 8); fun drawIdle() { idleChips.removeAllViews(); listOf(30 to "30초", 60 to "1분", 120 to "2분", 300 to "5분").forEach { d -> idleChips.addView(chip(d.second, cfg.idleSec == d.first) { cfg.idleSec = d.first; drawIdle() }) } }; drawIdle()
        co.addView(idleChips, lp(MATCH, WRAP, 0f, 0, 0, 0, 12))
        co.addView(tv("말할 수 있는 명령", 15f, C.INK, 2), lp(MATCH, WRAP, 0f, 0, 4, 0, 6))
        for (t in listOf("앱: \"유튜브 손흥민 검색해줘\", \"넷플릭스에서 ○○ 검색해줘\", \"유튜브 열어줘\"", "스크롤: \"스크롤 내려줘\", \"위로 올려줘\", \"많이 내려줘\", \"맨 위로 가줘\"", "이동: \"뒤로 가기\", \"홈 화면\", \"최근 앱\", \"알림창 열어줘\"", "재생: \"일시정지\", \"재생\", \"다음 영상\", \"이전 영상\", \"소리 키워줘\", \"음소거\"", "누르기: \"구독 눌러줘\", \"좋아요 눌러줘\" (화면에 보이는 글자로), \"첫 번째 영상 틀어줘\", \"세 번째 항목 눌러줘\" (시험 기능)", "입력: \"입력창에 손흥민 써줘\", \"엔터\"", "끝내기: \"그만\", \"끝\", \"종료\""))
            co.addView(tv("• $t", 13f, C.MUTED).apply { setLineSpacing(0f, 1.25f) }, lp(MATCH, WRAP, 0f, 0, 0, 0, 4))
        col.addView(co, lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        // ----- 영상 볼 때 -----
        val wv = card("영상을 보는 동안", "영상 소리가 폰 마이크로 들어가면 호출어와 명령을 알아듣기 어렵고, 음성 인식이 영상 소리를 끊을 수 있어요.")
        wv.addView(row("호출하면 영상을 잠깐 멈추기", "영상이 재생 중일 때 호출어가 들리면 일시정지하고 명령을 들어요", switchView(cfg.watchMode) { cfg.watchMode = it }), lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        wv.addView(row("스크롤·소리 조절 뒤 자동 재생", "다른 영상을 틀거나 화면을 옮기는 명령 뒤에는 자동으로 재생하지 않아요", switchView(cfg.resumeAfter) { cfg.resumeAfter = it }), lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        wv.addView(note("계속 모드에서 새 영상이 재생되면 계속 모드를 자동으로 끝내고 호출어 모드로 돌아가요. 이어폰(블루투스 포함)으로 영상을 들으면 마이크에 영상 소리가 안 들어가서 호출어도 훨씬 잘 알아들어요."))
        col.addView(wv, lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        // ----- 명령 시험 -----
        val te = card("명령 시험 (말 대신 글자로)", "호출어나 음성 인식 없이, 글자로 쓴 명령이 제대로 실행되는지 먼저 확인해 보세요. (\"스크롤 내려줘\", \"뒤로 가기\", \"일시정지\"도 시험할 수 있어요)")
        val cmd = input("명령", "넷플릭스에서 냉장고를 부탁해 검색해줘", max = 60)
        te.addView(cmd, lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        result = tv("", 14f, C.MUTED).apply { setLineSpacing(0f, 1.25f) }
        te.addView(button("▶ 실행해 보기") {
            val text = cmd.text.toString(); result.text = "실행 중… (\"$text\")"
            val msg = Runner.runText(this, cfg, text) { r -> runOnUiThread { result.text = (if (r.ok) "✅ " else "⚠️ ") + r.message } }
            if (msg != null) result.text = "⚠️ $msg"
        }, lp(MATCH, WRAP))
        te.addView(result, lp(MATCH, WRAP, 0f, 0, 10, 0, 10))
        val an = input("앱 이름 연결 확인 (예: 넷플릭스)", "", max = 20); te.addView(an, lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
        te.addView(button("🔎 이 이름으로 어떤 앱이 열리는지 보기", false) { val a = AppMatcher.find(an.text.toString(), Runner.installedApps(this)); toast(this, if (a == null) "이 이름의 앱을 찾지 못했어요." else "${a.label}  (${a.pkg})") }, lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
        te.addView(button("🧩 화면 요소 보기 (안 될 때 원인 찾기)", false) { dumpScreen() }, lp(MATCH, WRAP))
        te.addView(note("검색이 안 되는 앱이 있으면: 버튼을 누르고 → 4초 안에 그 앱을 열어 검색 화면을 띄워 두세요. 읽은 내용이 나오면 \"복사\"해서 알려 주시면 그 앱에 맞게 고칠 수 있어요."), lp(MATCH, WRAP, 0f, 0, 8, 0, 0))
        col.addView(te, lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        // ----- 설정 -----
        val op = card("넷플릭스 프로필", "넷플릭스를 열면 \"누가 시청하나요?\" 화면이 뜰 때가 있어요. 프로필 이름을 적어 두면 자동으로 눌러요. 비워 두면 직접 눌러 주세요.")
        val pf = input("프로필 이름 (예: 지환)", cfg.profile, max = 20); watch(pf) { cfg.profile = it }; op.addView(pf, lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        op.addView(row("잠겨 있으면 풀 때 실행", "화면이 잠겨 있으면 명령을 기억해 두었다가, 잠금을 풀면 실행해요", switchView(cfg.runWhenLocked) { cfg.runWhenLocked = it; ListenService.reload() }))
        op.addView(button("🔋 절전 설정 열기 (삼성은 \"제한 없음\")", false) { try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (e: Exception) { toast(this, "설정을 열 수 없어요.") } }, lp(MATCH, WRAP, 0f, 10, 0, 0, 0))
        col.addView(op, lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        // ----- 기록 -----
        val lg = card("최근 기록", "무슨 말을 들었고 무엇을 했는지 보여요."); logBox = vbox(); lg.addView(logBox); col.addView(lg, lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        // ----- 알아두기 -----
        val he = card("꼭 알아두기")
        for (t in listOf("호출어를 듣는 동안 알림 표시줄에 \"듣는 중\" 알림이 떠 있어요. 지우면 안 돼요.", "폰을 껐다 켜면 자동으로 듣지 않아요. 앱을 열고 \"듣기 시작\"을 한 번 눌러야 해요.", "명령 말은 구글 음성 인식으로 받아서 인터넷이 필요해요. 호출어는 폰 안에서만 처리해요.", "화면이 잠겨 있으면 다른 앱을 조작할 수 없어서, 잠금을 풀 때까지 기억해 두었다가 실행해요.", "앱 화면 구조가 바뀌면 검색이 안 될 수 있어요. 그땐 \"화면 요소 보기\"로 알려 주세요.", "계속 듣기 때문에 배터리를 더 써요. 삼성 폰은 절전 설정에서 \"제한 없음\"으로 바꿔 주세요."))
            he.addView(tv("• $t", 13.5f, C.MUTED).apply { setLineSpacing(0f, 1.3f) }, lp(MATCH, WRAP, 0f, 0, 0, 0, 6))
        col.addView(he)
        return sv
    }
    private fun row(title: String, sub: String, right: View): LinearLayout = hbox().apply { addView(vbox().apply { addView(tv(title, 16f, C.INK, 1)); if (sub.isNotEmpty()) addView(tv(sub, 12.5f, C.MUTED), lp(WRAP, WRAP, 0f, 0, 2, 0, 0)) }, LinearLayout.LayoutParams(0, WRAP, 1f)); addView(right) }

    private fun refresh() {
        val s = Bus.state; val on = ListenService.instance != null
        val (fg, bg, label) = when { !on -> Triple(C.MUTED, C.FIELD, "꺼져 있어요"); s == State.COMMAND -> Triple(C.WARN, C.WARN_SOFT, "명령 듣는 중"); s == State.WORKING -> Triple(C.PRIMARY_DARK, C.PRIMARY_SOFT, "실행 중"); s == State.ERROR -> Triple(C.DANGER, C.DANGER_SOFT, "문제가 있어요"); else -> Triple(C.OK, C.OK_SOFT, "듣는 중") }
        pill.text = label; pill.setTextColor(fg); pill.fill(bg, 99)
        msg.text = if (!on) "\"듣기 시작\"을 누르면 화면이 꺼져 있어도 호출어를 들어요." else Bus.message
        mainBtn.text = if (on) "듣기 끄기" else "듣기 시작"
        val ok = A11yService.enabled(this) && A11yService.instance != null
        a11yStatus.text = if (ok) "✅ 접근성 켜짐" else if (A11yService.enabled(this)) "⏳ 켜는 중이에요… (잠시 뒤 다시 확인)" else "⛔ 접근성이 꺼져 있어요 — 아래 버튼으로 켜 주세요"
        a11yStatus.setTextColor(if (ok) C.OK else C.DANGER)
        val m = PersonalStore.load(filesDir)
        wakeStatus.text = if (m == null) "아직 등록하지 않았어요. (등록하기 전에도 \"지금 말하기\"는 쓸 수 있어요)" else "✅ 등록됨: \"${m.phrase}\""
        wakeStatus.setTextColor(if (m == null) C.MUTED else C.OK)
        logBox.removeAllViews(); val items = Bus.recent().reversed().take(12)
        if (items.isEmpty()) logBox.addView(tv("아직 기록이 없어요.", 14f, C.MUTED)) else items.forEach { logBox.addView(tv(it, 13f, C.INK).apply { setPadding(0, dp(3), 0, dp(3)) }) }
    }

    // ---------- 시작/멈춤 ----------
    private fun needPerms(): Array<String> { val n = ArrayList<String>(); if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) n.add(Manifest.permission.RECORD_AUDIO); if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) n.add(Manifest.permission.POST_NOTIFICATIONS); return n.toTypedArray() }
    private fun toggleListen() {
        if (ListenService.instance != null) { ListenService.stop(this); Bus.set(State.OFF); refresh(); return }
        val need = needPerms(); if (need.isNotEmpty()) { requestPermissions(need, REQ_PERM); return }
        ListenService.start(this)
    }
    private fun speakNow() {
        val need = needPerms(); if (need.isNotEmpty()) { requestPermissions(need, REQ_PERM); return }
        ListenService.speakNow(this); toast(this, "신호음이 나면 명령을 말해 주세요.")
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!granted) { toast(this, "마이크 권한이 있어야 들을 수 있어요. 폰 설정 → 앱 → 말로 시키기 → 권한에서 허용해 주세요."); return }
        if (requestCode == REQ_PERM) ListenService.start(this) else if (requestCode == REQ_PERM_ENROLL) openEnroll()
    }

    // ---------- 화면 요소 보기 ----------
    private fun dumpScreen() {
        val a = A11yService.instance; if (a == null) { toast(this, "먼저 접근성을 켜 주세요."); return }
        toast(this, "4초 안에 확인하고 싶은 앱의 화면을 열어 주세요.")
        handler.postDelayed({ Thread { val t = a.dumpScreen(); runOnUiThread {
            val sh = Sheet(this, "읽은 화면", tall = true)
            sh.body.addView(tv(t, 12f, C.INK).apply { setTextIsSelectable(true); typeface = android.graphics.Typeface.MONOSPACE })
            sh.footer.addView(button("복사") { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("화면", t)); toast(this, "복사했어요."); sh.dismiss() }, LinearLayout.LayoutParams(MATCH, WRAP)); sh.show() } }.start() }, 4000)
    }

    // ---------- 호출어 등록 ----------
    private fun openEnroll() {
        if (enrolling) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_PERM_ENROLL); return }
        val phrase = cfg.wakePhrase.trim(); if (Jamo3(phrase) < 3) { toast(this, "호출어를 세 글자 이상 입력해 주세요."); return }
        enrolling = true; val wasOn = ListenService.instance != null
        if (wasOn) { ListenService.stop(this); Bus.set(State.OFF) }
        val w = phrase.split(" ").filter { it.isNotBlank() }
        val prompts = ArrayList<Pair<String, Boolean>>(); repeat(5) { prompts.add(phrase to true) }
        prompts.add((if (w.size >= 2) "엄마 " + w.drop(1).joinToString(" ") else "엄마 $phrase") to false); prompts.add(w.first() + " 뭐 해" to false); prompts.add((if (w.size >= 2) w.drop(1).joinToString(" ") else "응 그래") to false)
        val pos = ArrayList<ShortArray>(); val neg = ArrayList<ShortArray>(); var step = 0; var busy = false
        val sh = Sheet(this, "호출어 등록", tall = true)
        val head = tv("", 13.5f, C.MUTED).apply { setLineSpacing(0f, 1.25f) }; sh.body.addView(head, lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        val say = tv("", 24f, C.PRIMARY_DARK, 2).apply { gravity = Gravity.CENTER; setPadding(dp(12), dp(18), dp(12), dp(18)); fill(C.PRIMARY_SOFT, 18) }; sh.body.addView(say, lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 60; progressTintList = ColorStateList.valueOf(C.PRIMARY) }; sh.body.addView(bar, lp(MATCH, 8, 0f, 0, 0, 0, 10))
        val info = tv("", 14.5f, C.INK, 1).apply { setLineSpacing(0f, 1.25f) }; sh.body.addView(info, lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        val rec = Recorder(); lateinit var recBtn: TextView
        fun finish() {
            say.text = "저장하는 중…"; info.text = "멀리서 들리는 소리를 만들고 있어요. 몇 초 걸려요."; recBtn.visibility = View.GONE
            Thread {
                val rep = Personal.build(phrase, pos, neg) { m -> runOnUiThread { info.text = m } }
                runOnUiThread {
                    if (rep.model != null) PersonalStore.save(filesDir, rep.model)
                    say.text = if (rep.model != null) (if (rep.ok) "등록 완료!" else "등록했어요 (주의)") else "등록하지 못했어요"
                    info.text = rep.message + (if (rep.model != null) "\n이제 \"듣기 시작\"을 누르고 불러 보세요." else ""); enrolling = false
                    sh.footer.removeAllViews(); sh.footer.addView(button("닫기") { sh.dismiss() }, LinearLayout.LayoutParams(MATCH, WRAP))
                }
            }.start()
        }
        fun show() {
            val (text, isPos) = prompts[step]
            head.text = if (isPos) "① 조용한 곳에서 평소 부르듯이 아래 말을 또박또박 말해 주세요. (${step + 1} / 5)\n폰은 평소 놓아 둘 거리(팔 길이쯤)에 두세요." else "② 이번에는 일부러 비슷하지만 다른 말이에요. 잘못 반응하는 걸 막는 데 써요. (${step - 4} / 3)"
            say.text = "\"$text\""; info.text = "버튼을 누르고 말해 주세요."
        }
        recBtn = button("🎙️ 녹음하기") {
            if (busy) return@button; busy = true; recBtn.text = "듣는 중… 말해 주세요"; info.text = ""
            rec.record({ db, _ -> bar.progress = (db + 60).toInt().coerceIn(0, 60) }) { pcm, m ->
                busy = false; recBtn.text = "🎙️ 녹음하기"; bar.progress = 0
                if (pcm == null) info.text = "⚠️ $m" else { if (prompts[step].second) pos.add(pcm) else neg.add(pcm); info.text = "✅ $m"; step++; if (step >= prompts.size) finish() else show() }
            }
        }
        sh.footer.addView(recBtn, LinearLayout.LayoutParams(MATCH, WRAP))
        sh.onClose = { rec.cancel(); enrolling = false; ListenService.reload(); if (wasOn) ListenService.start(this) }
        show(); sh.show()
    }
    private fun Jamo3(s: String): Int = s.count { it in '가'..'힣' || it.isLetterOrDigit() }
}
