package com.family.voicecmd

// 화면을 말로 조작하는 명령: 스크롤, 뒤로 가기, 재생/일시정지, 글자로 누르기, N번째 항목 누르기 …
class Control(val kind: Kind, val text: String = "", val n: Int = 0, val amount: Int = 1) {
    enum class Kind { SCROLL_DOWN, SCROLL_UP, SCROLL_TOP, SCROLL_BOTTOM, BACK, HOME, RECENTS, NOTIFICATIONS, PLAY, PAUSE, NEXT, PREV, VOLUME_UP, VOLUME_DOWN, MUTE, TAP_TEXT, TAP_NTH, TYPE, ENTER, END }
    override fun toString() = when (kind) { Kind.TAP_TEXT -> "'$text' 누르기"; Kind.TAP_NTH -> "${n}번째 항목 누르기"; Kind.TYPE -> "'$text' 입력"; else -> kind.name }
}

object ControlParser {
    private val ordinals = mapOf("첫" to 1, "첫째" to 1, "한" to 1, "일" to 1, "두" to 2, "둘째" to 2, "이" to 2, "세" to 3, "셋째" to 3, "삼" to 3, "네" to 4, "넷째" to 4, "사" to 4, "다섯" to 5, "오" to 5, "여섯" to 6, "육" to 6, "일곱" to 7, "여덟" to 8, "아홉" to 9, "열" to 10)
    private val ending = "(?:\\s*(?:해\\s*줘요?|해\\s*주세요|해\\s*봐|해요?|줘요?|주세요|좀|해줄래|할래))?\\s*[.!?]?\\s*$"
    private fun c(s: String) = s.replace(Regex("\\s+"), " ").trim()
    private fun has(t: String, vararg w: String) = w.any { t.contains(it) }

    // 계속 모드 시작 말: "계속", "계속 도와줘", "계속 유튜브 손흥민 검색해줘" → (true, 나머지 명령)
    fun stripContinuous(raw: String): Pair<Boolean, String> {
        val t = c(raw); val m = Regex("^(?:계속|연속)(?:\\s*(?:모드|도와줘|도와줘요|해줘|시작|할게|할래))*[,\\s]*(.*)$").find(t) ?: return false to t
        return true to m.groupValues[1].trim()
    }

    fun isEnd(raw: String): Boolean { val t = c(raw).replace(" ", ""); return t.length <= 12 && Regex("^(그만|그만해|그만해줘|그만도와줘|끝|끝내|끝내줘|끝났어|종료|종료해줘|대기|계속모드끝|계속모드종료|계속모드그만|이제그만)$").containsMatchIn(t) }

    fun parse(raw: String): Control? {
        val t = c(raw); if (t.isEmpty()) return null; val n = t.replace(" ", "")
        if (isEnd(t)) return Control(Control.Kind.END)
        // N번째 (첫 번째 영상 틀어줘, 3번째 눌러줘)
        Regex("^(?:현재\\s*화면에서\\s*)?(?:(\\d+)|(첫|첫째|한|두|둘째|세|셋째|네|넷째|다섯|여섯|일곱|여덟|아홉|열))\\s*번째\\s*(?:영상|동영상|비디오|항목|결과|것|거|동영|링크|줄)?\\s*(?:을|를)?\\s*(?:틀어|재생|눌러|클릭|선택|열어|보여)$ending".replace("$ending", ending)).find(t)?.let { m ->
            val k = m.groupValues[1].toIntOrNull() ?: ordinals[m.groupValues[2]] ?: return@let; return Control(Control.Kind.TAP_NTH, n = k) }
        // 입력: "입력창에 손흥민 써줘" / "손흥민이라고 입력해줘"
        Regex("^(?:입력창|검색창|입력칸|검색칸|입력란)에\\s*(.+?)\\s*(?:이?라고\\s*)?(?:입력|써|적어|타이핑)$ending".replace("$ending", ending)).find(t)?.let { return Control(Control.Kind.TYPE, text = it.groupValues[1].trim()) }
        Regex("^(.+?)\\s*(?:이?라고)\\s*(?:입력|써|적어|타이핑)$ending".replace("$ending", ending)).find(t)?.let { return Control(Control.Kind.TYPE, text = it.groupValues[1].trim()) }
        if (n == "엔터" || n == "엔터눌러줘" || n == "검색실행") return Control(Control.Kind.ENTER)
        // 글자로 누르기: "구독 눌러줘"
        Regex("^(.+?)\\s*(?:을|를)?\\s*(?:눌러|클릭|터치|탭|선택)$ending".replace("$ending", ending)).find(t)?.let { val x = it.groupValues[1].trim(); if (x.isNotEmpty()) return Control(Control.Kind.TAP_TEXT, text = x) }
        // 소리
        if (has(n, "음소거", "무음으로", "소리꺼")) return Control(Control.Kind.MUTE)
        if (Regex("(소리|볼륨).*(키워|올려|크게|높여|높게)|(크게|소리크게|볼륨업)").containsMatchIn(n)) return Control(Control.Kind.VOLUME_UP, amount = if (has(n, "많이", "더")) 3 else 1)
        if (Regex("(소리|볼륨).*(줄여|내려|작게|낮춰|낮게)|(소리작게|볼륨다운)").containsMatchIn(n)) return Control(Control.Kind.VOLUME_DOWN, amount = if (has(n, "많이", "더")) 3 else 1)
        // 스크롤
        if (has(n, "맨위", "맨처음", "처음으로", "제일위")) return Control(Control.Kind.SCROLL_TOP)
        if (has(n, "맨아래", "맨밑", "제일아래", "끝으로")) return Control(Control.Kind.SCROLL_BOTTOM)
        val up = has(n, "위로", "올려", "올리", "위쪽"); val down = has(n, "아래", "밑으로", "내려", "다음페이지", "더보여", "스크롤")
        val amt = if (has(n, "많이", "쭉", "빨리")) 3 else 1
        if (has(n, "스크롤", "내려", "올려", "올리", "위로", "아래로", "밑으로", "다음페이지")) return if (up && !has(n, "내려", "아래")) Control(Control.Kind.SCROLL_UP, amount = amt) else if (down || !up) Control(Control.Kind.SCROLL_DOWN, amount = amt) else Control(Control.Kind.SCROLL_UP, amount = amt)
        // 이동
        if (Regex("^(뒤로|뒤로가기|뒤로가|뒤로가줘|이전화면|이전화면으로|취소)$").containsMatchIn(n) || n.startsWith("뒤로")) return Control(Control.Kind.BACK)
        if (Regex("^(홈|홈화면|홈으로|처음화면|홈으로가|홈으로가줘|홈화면으로)").containsMatchIn(n)) return Control(Control.Kind.HOME)
        if (has(n, "최근앱", "최근실행", "앱목록", "열린앱")) return Control(Control.Kind.RECENTS)
        if (has(n, "알림창", "알림열어", "알림보여", "알림내려")) return Control(Control.Kind.NOTIFICATIONS)
        // 재생
        if (Regex("^(일시정지|일시멈춤|정지|멈춰|멈춤|잠깐멈춰|멈춰줘|일시정지해줘|정지해줘)").containsMatchIn(n)) return Control(Control.Kind.PAUSE)
        if (Regex("^(다음곡|다음영상|다음동영상|다음노래|다음편|다음화|다음|넘겨|다음으로)").containsMatchIn(n)) return Control(Control.Kind.NEXT)
        if (Regex("^(이전곡|이전영상|이전동영상|이전노래|이전편|이전화|이전으로)").containsMatchIn(n)) return Control(Control.Kind.PREV)
        if (Regex("^(다시|계속|이어서)?(재생|틀어|플레이)(해줘요?|해주세요|해요?|줘요?|주세요)?$").containsMatchIn(n)) return Control(Control.Kind.PLAY)
        return null
    }
}

enum class Dir { UP, DOWN, LEFT, RIGHT }   // 손가락이 움직이는 방향
enum class MediaKey { PLAY, PAUSE, NEXT, PREV }
enum class GlobalAct { BACK, HOME, RECENTS, NOTIFICATIONS }
enum class Vol { UP, DOWN, MUTE }

// 폰 전체를 조작하는 기능 (실제 폰에서는 접근성 서비스가, 시험에서는 가짜가 채워 줘요)
interface Device : Screen {
    fun global(a: GlobalAct): Boolean
    fun swipe(d: Dir): Boolean
    fun media(k: MediaKey): Boolean
    fun volume(v: Vol): Boolean
}

class ControlRunner(private val d: Device) {
    private fun flat(n: UiNode, out: MutableList<UiNode> = ArrayList()): MutableList<UiNode> { out.add(n); n.children.forEach { flat(it, out) }; return out }
    private fun norm(s: String) = s.lowercase().replace(Regex("\\s+"), "")
    private fun area(n: UiNode) = Math.max(0, n.r - n.l) * Math.max(0, n.b - n.t)

    fun run(c: Control): FlowResult = when (c.kind) {
        Control.Kind.BACK -> res(d.global(GlobalAct.BACK), "뒤로 갔어요.", "뒤로 가지 못했어요.")
        Control.Kind.HOME -> res(d.global(GlobalAct.HOME), "홈 화면으로 갔어요.", "홈으로 가지 못했어요.")
        Control.Kind.RECENTS -> res(d.global(GlobalAct.RECENTS), "최근 앱을 보여 드려요.", "최근 앱을 열지 못했어요.")
        Control.Kind.NOTIFICATIONS -> res(d.global(GlobalAct.NOTIFICATIONS), "알림창을 열었어요.", "알림창을 열지 못했어요.")
        Control.Kind.PLAY -> res(d.media(MediaKey.PLAY), "재생했어요.", "재생 신호를 보내지 못했어요.")
        Control.Kind.PAUSE -> res(d.media(MediaKey.PAUSE), "일시정지했어요.", "일시정지 신호를 보내지 못했어요.")
        Control.Kind.NEXT -> res(d.media(MediaKey.NEXT), "다음으로 넘겼어요.", "다음으로 넘기지 못했어요.")
        Control.Kind.PREV -> res(d.media(MediaKey.PREV), "이전으로 돌아갔어요.", "이전으로 가지 못했어요.")
        Control.Kind.VOLUME_UP -> { repeat(c.amount) { d.volume(Vol.UP) }; FlowResult(true, "소리를 키웠어요.") }
        Control.Kind.VOLUME_DOWN -> { repeat(c.amount) { d.volume(Vol.DOWN) }; FlowResult(true, "소리를 줄였어요.") }
        Control.Kind.MUTE -> res(d.volume(Vol.MUTE), "음소거했어요.", "음소거하지 못했어요.")
        Control.Kind.SCROLL_DOWN -> scroll(true, c.amount, "아래로 내렸어요.")
        Control.Kind.SCROLL_UP -> scroll(false, c.amount, "위로 올렸어요.")
        Control.Kind.SCROLL_TOP -> scroll(false, 8, "맨 위로 갔어요.")
        Control.Kind.SCROLL_BOTTOM -> scroll(true, 8, "맨 아래로 갔어요.")
        Control.Kind.TAP_TEXT -> tapText(c.text)
        Control.Kind.TAP_NTH -> tapNth(c.n)
        Control.Kind.TYPE -> type(c.text)
        Control.Kind.ENTER -> enter()
        Control.Kind.END -> FlowResult(true, "알겠어요.")
    }
    private fun res(ok: Boolean, y: String, n: String) = FlowResult(ok, if (ok) y else n)

    private fun scroll(forward: Boolean, times: Int, ok: String): FlowResult {
        var moved = 0
        repeat(times) {
            val root = d.root()
            val target = root?.let { r -> flat(r).filter { it.scrollable && it.visible && it.enabled }.maxByOrNull { area(it) } }
            val done = if (target != null && target.scroll(forward)) true else d.swipe(if (forward) Dir.UP else Dir.DOWN)   // 스크롤 영역이 없거나 안 되면 손가락으로 쓸어요
            if (done) moved++; d.sleep(if (times > 1) 350 else 150)
        }
        return if (moved > 0) FlowResult(true, ok) else FlowResult(false, "스크롤하지 못했어요.")
    }

    private fun tapText(target: String): FlowResult {
        val key = norm(target); if (key.isEmpty()) return FlowResult(false, "무엇을 누를지 못 들었어요.")
        val root = d.root() ?: return FlowResult(false, "화면을 읽을 수 없어요.")
        val nodes = flat(root).filter { it.visible && it.enabled }
        val hits = nodes.filter { norm(it.text).contains(key) || norm(it.desc).contains(key) }
        val best = hits.firstOrNull { norm(it.text) == key || norm(it.desc) == key } ?: hits.minByOrNull { Math.min(if (norm(it.text).contains(key)) norm(it.text).length else 999, if (norm(it.desc).contains(key)) norm(it.desc).length else 999) }
        if (best == null) return FlowResult(false, "화면에서 '$target'을(를) 찾지 못했어요.")
        return if (best.click()) FlowResult(true, "'$target'을(를) 눌렀어요.") else FlowResult(false, "'$target'을(를) 찾았지만 누르지 못했어요.")
    }

    // 화면에서 "큰 항목"(영상 목록처럼 가로로 넓은 누를 수 있는 칸)을 위에서부터 N번째로 눌러요
    private fun tapNth(n: Int): FlowResult {
        val root = d.root() ?: return FlowResult(false, "화면을 읽을 수 없어요.")
        val W = root.r - root.l; val H = root.b - root.t; if (W <= 0 || H <= 0) return FlowResult(false, "화면 크기를 알 수 없어요.")
        val cand = flat(root).filter { it.clickable && it.visible && it.enabled && !it.editable && (it.r - it.l) >= W * 0.35 && (it.b - it.t) >= H * 0.07 && it.t >= root.t + H * 0.08 && it.b <= root.t + H * 0.97 }
            .sortedWith(compareBy({ it.t }, { it.l }))
        val items = ArrayList<UiNode>()
        for (x in cand) if (items.none { o -> x.l >= o.l && x.r <= o.r && x.t >= o.t && x.b <= o.b }) items.add(x)   // 다른 칸 안에 들어 있는 칸은 건너뛰어요
        if (items.size < n) return FlowResult(false, "화면에서 ${n}번째 큰 항목을 찾지 못했어요. (찾은 큰 항목 ${items.size}개)")
        return if (items[n - 1].click()) FlowResult(true, "${n}번째 항목을 눌렀어요.") else FlowResult(false, "${n}번째 항목을 누르지 못했어요.")
    }

    private fun type(text: String): FlowResult {
        val root = d.root() ?: return FlowResult(false, "화면을 읽을 수 없어요.")
        val e = flat(root).firstOrNull { it.editable && it.visible && it.enabled } ?: return FlowResult(false, "화면에 입력칸이 없어요.")
        e.focus(); return if (e.setText(text)) FlowResult(true, "'$text'을(를) 입력했어요.") else FlowResult(false, "글자를 입력하지 못했어요.")
    }
    private fun enter(): FlowResult {
        val root = d.root() ?: return FlowResult(false, "화면을 읽을 수 없어요.")
        val e = flat(root).firstOrNull { it.editable && it.visible && it.enabled } ?: return FlowResult(false, "화면에 입력칸이 없어요.")
        return if (e.imeEnter()) FlowResult(true, "엔터를 눌렀어요.") else FlowResult(false, "엔터를 누르지 못했어요. \"검색 눌러줘\"처럼 버튼 이름으로 눌러 보세요.")
    }
}
