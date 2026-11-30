package com.family.voicecmd

// 다른 앱 화면의 한 칸(버튼·글자·입력칸)을 나타내요. 실제 폰에서는 접근성 서비스가 이걸 채워 주고, 시험에서는 가짜 화면을 써요.
interface UiNode {
    val pkg: String; val cls: String; val text: String; val desc: String; val id: String; val hint: String
    val editable: Boolean; val clickable: Boolean; val enabled: Boolean; val visible: Boolean
    val children: List<UiNode>
    val l: Int get() = 0; val t: Int get() = 0; val r: Int get() = 0; val b: Int get() = 0     // 화면에서의 위치(픽셀)
    val scrollable: Boolean get() = false
    fun scroll(forward: Boolean): Boolean = false
    fun click(): Boolean
    fun focus(): Boolean
    fun setText(s: String): Boolean
    fun imeEnter(): Boolean
}
interface Screen {
    fun root(): UiNode?
    fun launch(pkg: String): Boolean
    fun sleep(ms: Long)
    fun now(): Long
    fun note(msg: String) {}      // 진행 상황 기록(화면에는 안 보여요)
    fun ask(msg: String) {}       // 사용자가 직접 해야 할 일 안내(예: 프로필 고르기)
}

class FlowResult(val ok: Boolean, val message: String)

// 앱을 열고 → 검색 버튼을 누르고 → 검색칸에 글자를 넣고 → 검색을 눌러요.
class SearchFlow(private val s: Screen, private val pkg: String, private val appName: String, private val query: String, private val profileName: String = "", private val timeoutMs: Long = 30000) {
    private fun flat(n: UiNode, out: MutableList<UiNode> = ArrayList()): MutableList<UiNode> { out.add(n); n.children.forEach { flat(it, out) }; return out }
    private val searchWords = listOf("검색", "search", "찾기", "찾아")
    private fun looksSearch(n: UiNode): Int {   // 검색 버튼 같은 정도 (높을수록 비슷)
        if (n.editable || !n.visible || !n.enabled) return 0
        val d = n.desc.lowercase(); val t = n.text.lowercase(); val i = n.id.lowercase()
        var sc = 0
        if (d == "검색" || d == "search") sc += 6 else if (searchWords.any { d.contains(it) }) sc += 4
        if (t == "검색" || t == "search") sc += 5 else if (searchWords.any { t.contains(it) } && t.length <= 8) sc += 3
        if (i.contains("search")) sc += 3
        return sc
    }
    private fun isProfileScreen(nodes: List<UiNode>) = nodes.any { val t = (it.text + " " + it.desc).lowercase(); t.contains("프로필") || t.contains("who's watching") || t.contains("who is watching") }

    fun run(): FlowResult {
        if (!s.launch(pkg)) return FlowResult(false, "$appName 앱을 열 수 없어요.")
        val start = s.now(); var typed = false; var lastClick = -10000L; var asked = false; var seenApp = false; var typeTries = 0; var sawProfile = false
        var openedWith: UiNode? = null
        while (s.now() - start < (if (sawProfile) timeoutMs + 30000 else timeoutMs)) {
            val root = s.root()
            if (root == null || root.pkg != pkg) { s.sleep(300); continue }
            seenApp = true
            val nodes = flat(root)
            val edit = nodes.firstOrNull { it.editable && it.visible && it.enabled }
            if (edit != null) {
                if (!typed) {
                    edit.focus()
                    val okSet = edit.setText(query); s.sleep(350)
                    val now = s.root()?.let { r -> flat(r).firstOrNull { it.editable && it.visible } }
                    if (okSet && now != null && now.text.trim() == query) { typed = true; s.note("글자를 넣었어요") }
                    else { typeTries++; s.note("글자 넣기 다시 시도($typeTries)"); if (typeTries >= 3) return FlowResult(false, "검색칸에 글자를 넣지 못했어요. ($appName 앱이 글자 입력을 막고 있을 수 있어요)") }
                    continue
                }
                // 검색 누르기: 키보드의 검색(엔터) → 안 되면 화면의 검색 버튼
                if (edit.imeEnter()) { s.sleep(600); return FlowResult(true, "${appName}에서 '$query' 검색을 눌렀어요.") }
                val btn = nodes.filter { it !== edit && it !== openedWith }.map { it to looksSearch(it) }.filter { it.second >= 3 }.maxByOrNull { it.second }?.first
                if (btn != null && btn.click()) { s.sleep(600); return FlowResult(true, "${appName}에서 '$query' 검색을 눌렀어요.") }
                return FlowResult(false, "글자는 넣었지만 검색 버튼을 누르지 못했어요. 키보드의 검색(돋보기) 키를 눌러 주세요.")
            }
            if (isProfileScreen(nodes)) {
                sawProfile = true
                if (profileName.isNotBlank()) {
                    val p = nodes.firstOrNull { it.text == profileName || it.desc == profileName || it.desc.contains(profileName) }
                    if (p != null && s.now() - lastClick > 1500) { p.click(); lastClick = s.now(); s.note("프로필 '$profileName' 선택") }
                } else if (!asked) { asked = true; s.ask("프로필을 직접 눌러 주세요. 고르면 이어서 검색할게요.") }
                s.sleep(400); continue
            }
            val btn = nodes.map { it to looksSearch(it) }.filter { it.second >= 3 }.maxByOrNull { it.second }?.first
            if (btn != null && s.now() - lastClick > 1500) { openedWith = btn; btn.click(); lastClick = s.now(); s.note("검색 버튼을 눌렀어요") }
            s.sleep(350)
        }
        return FlowResult(false, if (!seenApp) "$appName 앱 화면이 나타나지 않았어요. (앱이 안 열렸거나 잠금 화면일 수 있어요)" else if (sawProfile) "프로필 선택 화면에서 멈췄어요." else "검색 버튼이나 검색칸을 찾지 못했어요. 앱의 화면 구조가 달라서일 수 있어요. 앱의 \"화면 요소 보기\"로 내용을 확인해 주세요.")
    }
}
