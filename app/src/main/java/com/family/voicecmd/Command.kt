package com.family.voicecmd

// 말한 문장을 "어느 앱에서 무엇을 검색할지"로 나눠요.
class Command(val kind: Kind, val appSpoken: String, val query: String) {
    enum class Kind { SEARCH, OPEN }
    override fun toString() = if (kind == Kind.SEARCH) "$appSpoken 에서 '$query' 검색" else "$appSpoken 열기"
}

object CommandParser {
    // 끝말: "검색해줘 / 검색해 줘 / 검색해 주세요 / 찾아줘 / 검색 / 검색해 봐"
    private val tail = "(?:\\s*(?:을|를))?\\s*(?:검색|서치|찾아|찾기)\\s*(?:해\\s*줘요?|해\\s*주세요|해\\s*봐|해요?|줘요?|주세요|좀|할래|하자)?\\s*[.!?]?\\s*$"
    private val search = Regex("^\\s*(.+?)\\s*(?:에서|에서는|에)\\s+(.+?)$tail")
    private val bare = Regex("^\\s*(.+?)$tail")
    private val open = Regex("^\\s*(.+?)\\s*(?:을|를)?\\s*(?:켜|열어|실행해?|틀어|켜줘|열어줘)\\s*(?:줘요?|주세요|봐)?\\s*[.!?]?\\s*$")
    private fun clean(raw: String) = raw.replace(Regex("\\s+"), " ").trim()

    // 글자만으로 나눈 결과 (앱이 실제로 있는지는 보지 않아요). "에서"가 있으면 그것을 따라요.
    fun parse(raw: String): Command? {
        val t = clean(raw); if (t.isEmpty()) return null
        search.find(t)?.let { m -> val app = m.groupValues[1].trim(); val q = m.groupValues[2].trim(); if (q.isNotEmpty() && app.isNotEmpty()) return Command(Command.Kind.SEARCH, app, q) }
        open.find(t)?.let { m -> val app = m.groupValues[1].trim(); if (app.isNotEmpty() && app.length <= 12) return Command(Command.Kind.OPEN, app, "") }
        bare.find(t)?.let { m -> val w = m.groupValues[1].trim().split(" ").filter { it.isNotEmpty() }; if (w.size >= 2) return Command(Command.Kind.SEARCH, w[0], w.drop(1).joinToString(" ")) }
        return null
    }

    // 설치된 앱과 맞춰 보면서 가장 알맞게 나눠요. ("유튜브 뮤직 아이유 검색해줘"는 앱=유튜브 뮤직, 검색어=아이유)
    fun resolve(raw: String, apps: List<AppInfo>): Pair<Command, AppInfo>? {
        val t = clean(raw); if (t.isEmpty()) return null
        search.find(t)?.let { m -> val app = m.groupValues[1].trim(); val q = m.groupValues[2].trim(); AppMatcher.find(app, apps)?.let { if (q.isNotEmpty()) return Command(Command.Kind.SEARCH, app, q) to it } }
        open.find(t)?.let { m -> val app = m.groupValues[1].trim(); if (app.length <= 12) AppMatcher.find(app, apps)?.let { return Command(Command.Kind.OPEN, app, "") to it } }
        bare.find(t)?.let { m ->
            val w = m.groupValues[1].trim().split(" ").filter { it.isNotEmpty() }
            for (k in Math.min(3, w.size - 1) downTo 1) { val app = w.take(k).joinToString(" "); AppMatcher.findStrict(app, apps)?.let { return Command(Command.Kind.SEARCH, app, w.drop(k).joinToString(" ")) to it } }   // 앱 이름이 가장 긴 쪽을 먼저
            if (w.size >= 2) AppMatcher.find(w[0], apps)?.let { return Command(Command.Kind.SEARCH, w[0], w.drop(1).joinToString(" ")) to it }
        }
        return null
    }
}

class AppInfo(val label: String, val pkg: String)

object AppMatcher {
    // 말한 앱 이름 → 설치된 앱 이름에 들어 있을 만한 글자들 (영문 앱 이름을 한글로 말하는 경우)
    private val alias = mapOf(
        "넷플릭스" to listOf("netflix", "넷플릭스"), "유튜브" to listOf("youtube", "유튜브"), "유튜브뮤직" to listOf("youtube music", "유튜브 뮤직"), "유튜브키즈" to listOf("youtube kids", "유튜브 키즈"), "유튜브스튜디오" to listOf("youtube studio", "유튜브 스튜디오"),
        "티빙" to listOf("tving", "티빙"), "웨이브" to listOf("wavve", "웨이브"), "디즈니" to listOf("disney", "디즈니"), "디즈니플러스" to listOf("disney", "디즈니"),
        "왓챠" to listOf("watcha", "왓챠"), "쿠팡플레이" to listOf("coupang play", "쿠팡플레이"), "쿠팡" to listOf("coupang", "쿠팡"), "네이버" to listOf("naver", "네이버"),
        "멜론" to listOf("melon", "멜론"), "지니" to listOf("genie", "지니"), "스포티파이" to listOf("spotify", "스포티파이"), "인스타" to listOf("instagram", "인스타"), "인스타그램" to listOf("instagram", "인스타그램"),
        "크롬" to listOf("chrome", "크롬"), "지도" to listOf("maps", "지도"), "구글지도" to listOf("maps", "지도"), "플레이스토어" to listOf("play store", "플레이 스토어"), "구글" to listOf("google"),
    )
    private fun norm(s: String) = s.lowercase().replace(Regex("[\\s\\-_.+]"), "")

    // 엄격하게: 별명이거나 앱 이름이 똑같을 때만 (여러 낱말 중 어디까지가 앱 이름인지 가를 때 써요)
    fun findStrict(spoken: String, apps: List<AppInfo>): AppInfo? {
        val s = norm(spoken); if (s.isEmpty()) return null
        alias[s]?.let { keys -> for (k in keys) { val nk = norm(k); apps.firstOrNull { norm(it.label) == nk }?.let { return it }; apps.filter { norm(it.label).contains(nk) }.minByOrNull { norm(it.label).length }?.let { return it } } }
        return apps.firstOrNull { norm(it.label) == s }
    }

    // 가장 잘 맞는 앱 하나 (없으면 null). 우선순위: 이름이 똑같음 → 별명이 들어 있음(가장 짧은 이름) → 말한 글자가 들어 있음(가장 짧은 이름)
    // ("유튜브"라고 했을 때 YouTube Music, YouTube Kids 보다 YouTube 가 먼저 열리게 하려는 거예요.)
    fun find(spoken: String, apps: List<AppInfo>): AppInfo? {
        val s = norm(spoken); if (s.isEmpty()) return null
        alias[s]?.let { keys ->
            for (k in keys) { val nk = norm(k)
                apps.firstOrNull { norm(it.label) == nk }?.let { return it }
                apps.filter { norm(it.label).contains(nk) }.minByOrNull { norm(it.label).length }?.let { return it } }
        }
        apps.firstOrNull { norm(it.label) == s }?.let { return it }
        return apps.filter { norm(it.label).contains(s) || (norm(it.label).length >= 2 && s.contains(norm(it.label))) }.minByOrNull { norm(it.label).length }
    }
}
