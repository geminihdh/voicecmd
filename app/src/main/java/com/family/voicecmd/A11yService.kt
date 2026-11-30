package com.family.voicecmd

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

// 내 폰에서 다른 앱 화면을 읽고 눌러 주는 서비스예요. (설정 → 접근성에서 직접 켜야 해요)
// 말한 명령을 실행하는 동안에만 화면을 읽고, 화면 내용을 저장하거나 밖으로 보내지 않아요.
class A11yService : AccessibilityService() {
    companion object {
        @Volatile var instance: A11yService? = null
        private val main = Handler(Looper.getMainLooper())
        fun enabled(ctx: Context): Boolean {
            val v = android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return v.contains(ctx.packageName + "/" + A11yService::class.java.name) || v.contains(ctx.packageName + "/." + A11yService::class.java.simpleName)
        }
    }
    @Volatile private var running = false

    override fun onServiceConnected() { super.onServiceConnected(); instance = this; Bus.log("접근성 서비스가 켜졌어요") }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(i: Intent?): Boolean { instance = null; return super.onUnbind(i) }
    override fun onDestroy() { instance = null; super.onDestroy() }

    // ---- 화면의 한 칸을 UiNode 로 감싸요
    private inner class ANode(val n: AccessibilityNodeInfo) : UiNode {
        override val pkg: String get() = n.packageName?.toString() ?: ""
        override val cls: String get() = n.className?.toString() ?: ""
        override val text: String get() = n.text?.toString() ?: ""
        override val desc: String get() = n.contentDescription?.toString() ?: ""
        override val id: String get() = n.viewIdResourceName ?: ""
        override val hint: String get() = if (Build.VERSION.SDK_INT >= 26) n.hintText?.toString() ?: "" else ""
        override val editable: Boolean get() = n.isEditable
        override val clickable: Boolean get() = n.isClickable
        override val enabled: Boolean get() = n.isEnabled
        override val visible: Boolean get() = n.isVisibleToUser
        private val rect: Rect get() { val r = Rect(); n.getBoundsInScreen(r); return r }
        override val l: Int get() = rect.left; override val t: Int get() = rect.top; override val r: Int get() = rect.right; override val b: Int get() = rect.bottom
        override val scrollable: Boolean get() = n.isScrollable
        override fun scroll(forward: Boolean): Boolean = n.performAction(if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
        override val children: List<UiNode> get() = (0 until n.childCount).mapNotNull { n.getChild(it) }.map { ANode(it) }
        override fun click(): Boolean {
            var cur: AccessibilityNodeInfo? = n; var depth = 0
            while (cur != null && depth < 6) { if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true; cur = cur.parent; depth++ }
            val r = Rect(); n.getBoundsInScreen(r); return if (r.width() > 0 && r.height() > 0) tap(r.centerX().toFloat(), r.centerY().toFloat()) else false   // 눌러지지 않으면 그 자리를 손가락으로 누른 것처럼 해요
        }
        override fun focus(): Boolean = n.performAction(AccessibilityNodeInfo.ACTION_FOCUS) || n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        override fun setText(s: String): Boolean { val b = Bundle(); b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, s); return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b) }
        override fun imeEnter(): Boolean = Build.VERSION.SDK_INT >= 30 && n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }
    private fun tap(x: Float, y: Float): Boolean {
        if (Build.VERSION.SDK_INT < 24) return false
        val path = Path().apply { moveTo(x, y) }
        return try { dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build(), null, null) } catch (e: Exception) { false }
    }

    private inner class RealScreen : Device {
        override fun root(): UiNode? = try { rootInActiveWindow?.let { ANode(it) } } catch (e: Exception) { null }
        override fun launch(pkg: String): Boolean = try {
            val i = packageManager.getLaunchIntentForPackage(pkg) ?: return false
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED); startActivity(i); true
        } catch (e: Exception) { false }
        override fun sleep(ms: Long) { try { Thread.sleep(ms) } catch (e: Exception) { } }
        override fun now() = SystemClock.uptimeMillis()
        override fun global(a: GlobalAct): Boolean = performGlobalAction(when (a) { GlobalAct.BACK -> GLOBAL_ACTION_BACK; GlobalAct.HOME -> GLOBAL_ACTION_HOME; GlobalAct.RECENTS -> GLOBAL_ACTION_RECENTS; GlobalAct.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS })
        override fun swipe(d: Dir): Boolean {   // 화면 가운데에서 손가락으로 쓸어요
            if (Build.VERSION.SDK_INT < 24) return false
            val m = resources.displayMetrics; val w = m.widthPixels.toFloat(); val h = m.heightPixels.toFloat(); val path = Path()
            when (d) { Dir.UP -> { path.moveTo(w / 2, h * 0.72f); path.lineTo(w / 2, h * 0.28f) }; Dir.DOWN -> { path.moveTo(w / 2, h * 0.28f); path.lineTo(w / 2, h * 0.72f) }
                Dir.LEFT -> { path.moveTo(w * 0.8f, h / 2); path.lineTo(w * 0.2f, h / 2) }; Dir.RIGHT -> { path.moveTo(w * 0.2f, h / 2); path.lineTo(w * 0.8f, h / 2) } }
            return try { dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 320)).build(), null, null) } catch (e: Exception) { false }
        }
        override fun media(k: MediaKey): Boolean = try {
            val code = when (k) { MediaKey.PLAY -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY; MediaKey.PAUSE -> android.view.KeyEvent.KEYCODE_MEDIA_PAUSE; MediaKey.NEXT -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT; MediaKey.PREV -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS }
            val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code)); true
        } catch (e: Exception) { false }
        override fun volume(v: Vol): Boolean = try {
            val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, when (v) { Vol.UP -> android.media.AudioManager.ADJUST_RAISE; Vol.DOWN -> android.media.AudioManager.ADJUST_LOWER; Vol.MUTE -> android.media.AudioManager.ADJUST_MUTE }, android.media.AudioManager.FLAG_SHOW_UI); true
        } catch (e: Exception) { false }
        override fun note(msg: String) { Bus.log("· $msg") }
        override fun ask(msg: String) { Bus.log("👉 $msg"); toast(msg) }
    }
    fun toast(m: String) { main.post { Toast.makeText(applicationContext, m, Toast.LENGTH_LONG).show() } }

    // 검색 실행 (별도 스레드에서). 끝나면 결과를 알려 줘요.
    fun search(appName: String, pkg: String, query: String, profile: String, done: (FlowResult) -> Unit) {
        if (running) { done(FlowResult(false, "이미 다른 명령을 실행 중이에요.")); return }
        running = true; Bus.set(State.WORKING, "$appName 에서 '$query' 검색 중…")
        Thread {
            val r = try { SearchFlow(RealScreen(), pkg, appName, query, profile).run() } catch (e: Throwable) { FlowResult(false, "실행 중 문제가 생겼어요: " + (e.message ?: e.javaClass.simpleName)) }
            running = false; Bus.log((if (r.ok) "✅ " else "⚠️ ") + r.message); toast(r.message); done(r)
        }.start()
    }
    // 스크롤·뒤로·재생·누르기 같은 화면 조작 (별도 스레드에서). 끝나면 done 을 불러요.
    fun control(c: Control, done: (FlowResult) -> Unit) {
        if (running) { done(FlowResult(false, "이미 다른 명령을 실행 중이에요.")); return }
        running = true
        Thread {
            val r = try { ControlRunner(RealScreen()).run(c) } catch (e: Throwable) { FlowResult(false, "실행 중 문제가 생겼어요: " + (e.message ?: e.javaClass.simpleName)) }
            running = false; Bus.log((if (r.ok) "✅ " else "⚠️ ") + r.message); toast(r.message); done(r)
        }.start()
    }
    fun open(appName: String, pkg: String): Boolean { val ok = RealScreen().launch(pkg); Bus.log(if (ok) "✅ $appName 을 열었어요." else "⚠️ $appName 을 열 수 없어요."); return ok }

    // 지금 앞에 있는 화면의 구성 요소를 글자로 보여 줘요 (어떤 앱의 검색이 안 될 때 원인을 찾는 용도)
    fun dumpScreen(): String {
        val root = try { rootInActiveWindow } catch (e: Exception) { null } ?: return "지금 화면을 읽을 수 없어요. (다른 앱을 연 뒤 3초 안에 눌러야 해요)"
        val sb = StringBuilder("앱: ${root.packageName}\n")
        fun walk(n: AccessibilityNodeInfo, d: Int) {
            if (sb.length > 9000) return
            val flags = listOfNotNull(if (n.isClickable) "누름" else null, if (n.isEditable) "입력칸" else null, if (!n.isVisibleToUser) "숨김" else null).joinToString(",")
            val t = n.text?.toString()?.take(30); val d2 = n.contentDescription?.toString()?.take(30); val id = n.viewIdResourceName?.substringAfter(":id/")
            if (t != null || d2 != null || n.isClickable || n.isEditable) sb.append("  ".repeat(d)).append(n.className?.toString()?.substringAfterLast('.')).append(" ").append(if (t != null) "글자=\"$t\" " else "").append(if (d2 != null) "설명=\"$d2\" " else "").append(if (id != null) "id=$id " else "").append(if (flags.isNotEmpty()) "[$flags]" else "").append("\n")
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, d + 1) }
        }
        walk(root, 0); return sb.toString()
    }
}
