package com.family.voicecmd

// 등록한 내 목소리("폰아 도와줘" 등)가 들리면 알려 줘요. 조용할 때는 아무것도 계산하지 않아요.
class WakeDetector(private val model: PersonalModel, var mult: Double, private val onScore: (Int, Boolean) -> Unit, private val onWake: () -> Unit, private val now: () -> Long = { System.currentTimeMillis() }) {
    var gate = Gate(hangoverFrames = 22); private set
    private val seg = java.io.ByteArrayOutputStream()
    private var cooldownUntil = 0L
    fun reset() { gate = Gate(hangoverFrames = 22); seg.reset(); cooldownUntil = now() + 1500 }
    fun onAudio(pcm: ShortArray, n: Int) {
        gate.push(pcm, n) { c ->
            if (c is Cmd.Feed) { if (seg.size() < 16000 * 2 * 8) seg.write(c.pcm) }
            else {
                val b = seg.toByteArray(); seg.reset()
                if (b.size >= 16000 * 2 / 3) {
                    val x = ShortArray(b.size / 2) { ((b[2 * it].toInt() and 0xFF) or (b[2 * it + 1].toInt() shl 8)).toShort() }
                    val e = Personal.evaluate(model, x)
                    if (e != null) { val ok = Personal.isMatch(model, e, mult); onScore(Personal.percent(model, e, mult), ok); if (ok && now() >= cooldownUntil) { cooldownUntil = now() + 3000; onWake() } }
                }
            }
        }
    }
}
