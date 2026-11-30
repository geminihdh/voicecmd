package com.family.voicecmd

// 영상이 재생되는 동안의 동작 규칙
object WatchPolicy {
    // 명령을 실행한 뒤 멈춰 둔 영상을 다시 재생해도 되는지: 영상 내용이 바뀌지 않는 명령(스크롤·소리 조절)이거나, 명령을 못 들었을 때만 다시 재생해요.
    // (다른 영상을 틀거나 앱·화면을 바꾸는 명령 뒤에는 자동 재생하지 않아요. 새 영상은 저절로 재생되거나, "재생"이라고 말하면 돼요.)
    fun shouldResume(text: String?): Boolean {
        if (text.isNullOrBlank()) return true
        val k = ControlParser.parse(text)?.kind ?: return false
        return k in setOf(Control.Kind.SCROLL_DOWN, Control.Kind.SCROLL_UP, Control.Kind.SCROLL_TOP, Control.Kind.SCROLL_BOTTOM, Control.Kind.VOLUME_UP, Control.Kind.VOLUME_DOWN, Control.Kind.MUTE, Control.Kind.END)
    }
}
