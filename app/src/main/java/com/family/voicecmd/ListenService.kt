package com.family.voicecmd

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import android.view.KeyEvent
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// 화면이 꺼져 있어도 "호출어"를 듣고 있다가, 호출어가 들리면 짧은 신호음 뒤에 명령을 받아서(구글 음성 인식) 실행해요.
class ListenService : Service() {
    companion object {
        const val ACTION_STOP = "com.family.voicecmd.STOP"
        const val ACTION_SPEAK = "com.family.voicecmd.SPEAK"
        private const val CH = "listen"; private const val ID = 21
        @Volatile var instance: ListenService? = null
        fun start(ctx: Context) { val i = Intent(ctx, ListenService::class.java); if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i) }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, ListenService::class.java)) }
        fun speakNow(ctx: Context) { val i = Intent(ctx, ListenService::class.java).setAction(ACTION_SPEAK); if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i) }
        fun reload() { instance?.cfg = instance?.let { Config(it) } ?: return; instance?.reloadModel() }
    }
    lateinit var cfg: Config
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    @Volatile private var wantSpeak = false
    @Volatile private var model: PersonalModel? = null
    private var thread: Thread? = null
    private var wake: PowerManager.WakeLock? = null
    private var pendingText: String? = null
    private var unlockReceiver: BroadcastReceiver? = null

    override fun onBind(i: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); instance = this; cfg = Config(this); channel() }
    fun reloadModel() { model = PersonalStore.load(filesDir) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        try {
            val n = notification()
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(ID, n)
        } catch (e: Exception) { Bus.set(State.ERROR, "듣기를 시작하지 못했어요: " + (e.message ?: "")); stopSelf(); return START_NOT_STICKY }
        if (intent?.action == ACTION_SPEAK) wantSpeak = true
        if (!running) { running = true; thread = Thread { loop() }.also { it.start() } }
        return START_STICKY
    }

    // ---- 듣기: 호출어가 들릴 때까지 마이크를 지켜봐요
    private fun open(): AudioRecord? {
        val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 16000 * 2))
        return if (r.state == AudioRecord.STATE_INITIALIZED) { r.startRecording(); r } else { r.release(); null }
    }
    private fun loop() {
        var rec: AudioRecord? = null
        try {
            wake = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "voicecmd:listen").also { it.acquire() }
            reloadModel()
            var det: WakeDetector? = null
            fun makeDet() { det = model?.let { m -> WakeDetector(m, Personal.multFor(cfg.wakeSens), { pct, ok -> Bus.log("🎙 호출어 비교: 일치도 ${pct}%" + if (ok) " ✅" else "") }, { wantSpeak = true }) } }
            makeDet()
            Bus.set(State.LISTENING, if (model == null) "호출어를 아직 등록하지 않았어요. 알림의 \"말하기\"로는 쓸 수 있어요." else "\"${cfg.wakePhrase}\" 라고 불러 보세요")
            val buf = ShortArray(1600); var failures = 0
            rec = open(); if (rec == null) Bus.set(State.ERROR, "마이크를 열지 못했어요")
            var loadedAt = model
            while (running) {
                if (loadedAt !== model) { loadedAt = model; makeDet() }
                if (wantSpeak) {
                    wantSpeak = false
                    try { rec?.stop() } catch (e: Exception) { }; try { rec?.release() } catch (e: Exception) { }; rec = null   // 마이크를 구글 음성 인식에 넘겨요
                    session()
                    det?.reset(); rec = open(); Bus.set(State.LISTENING, "\"${cfg.wakePhrase}\" 라고 불러 보세요"); continue
                }
                val r = rec
                if (r == null) { Thread.sleep(2500); rec = open(); continue }
                val n = r.read(buf, 0, buf.size)
                if (n <= 0) { failures++; if (failures > 20) { try { r.release() } catch (e: Exception) { }; rec = null; failures = 0; Bus.set(State.ERROR, "마이크를 쓸 수 없어요. (통화 중이거나 다른 앱이 쓰는 중일 수 있어요)") }; Thread.sleep(50); continue }
                failures = 0; if (Bus.state == State.ERROR) Bus.set(State.LISTENING, "듣는 중이에요")
                det?.onAudio(buf, n); det?.let { Bus.db = it.gate.lastDb; Bus.thr = it.gate.speechThresholdDb() }
            }
        } catch (e: Throwable) { Bus.set(State.ERROR, "오류가 났어요: " + (e.message ?: e.javaClass.simpleName)) }
        finally { try { rec?.stop() } catch (e: Exception) { }; try { rec?.release() } catch (e: Exception) { }; try { wake?.release() } catch (e: Exception) { }; wake = null; running = false }
    }

    // ---- 명령 받기: 신호음 → 구글 음성 인식 → 해석 → 실행
    private fun beep() {
        try { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90).startTone(ToneGenerator.TONE_PROP_BEEP, 150) } catch (e: Exception) { }
        try { @Suppress("DEPRECATION") val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator; v.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE)) } catch (e: Exception) { }
    }
    private fun captureText(first: Boolean): String? {
        Bus.set(State.COMMAND, if (first) "말씀하세요…" else "계속 모드: 말씀하세요 (\"그만\"이라고 하면 끝나요)"); if (first) Bus.log("🔔 불렀어요. 명령을 말해 주세요")
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { Bus.set(State.ERROR, "이 폰에는 음성 인식 서비스가 없어요."); Bus.log("⚠️ 음성 인식 서비스(Google)가 없어요"); return null }
        beep(); try { Thread.sleep(250) } catch (e: Exception) { }
        val latch = CountDownLatch(1); var text = ""; var err = ""
        main.post {
            try {
                val sr = SpeechRecognizer.createSpeechRecognizer(this)
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(p: android.os.Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(v: Float) {}
                    override fun onBufferReceived(b: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(p: android.os.Bundle?) {}
                    override fun onEvent(t: Int, p: android.os.Bundle?) {}
                    override fun onError(e: Int) { err = when (e) { SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "말씀을 못 들었어요"; SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "인터넷 연결이 필요해요"; SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "마이크 권한이 필요해요"; SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "음성 인식이 바빠요"; else -> "음성 인식 오류($e)" }; sr.destroy(); latch.countDown() }
                    override fun onResults(r: android.os.Bundle?) { text = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""; sr.destroy(); latch.countDown() }
                })
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR").putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3).putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1300L).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                sr.startListening(i)
            } catch (e: Throwable) { err = "음성 인식을 시작하지 못했어요: " + (e.message ?: ""); latch.countDown() }
        }
        if (!latch.await(14, TimeUnit.SECONDS)) err = "시간이 지났어요"
        if (text.isEmpty()) { Bus.log("⚠️ " + (err.ifEmpty { "말씀을 못 들었어요" })); return null }
        Bus.log("👂 들은 말: \"$text\""); return text
    }


    private fun am() = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private fun playing(): Boolean = try { am().isMusicActive } catch (e: Exception) { false }
    private fun mediaKey(code: Int) { try { am().dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); am().dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) } catch (e: Exception) { } }

    // 호출어가 들린 뒤의 대화. "계속"으로 시작하면 계속 모드: 호출어 없이 명령을 이어서 받고, "그만"이나 말이 없는 시간이 길면 끝나요.
    // 영상이 재생 중이면: ① 잠깐 멈추고 들어요 (영상 소리 때문에 말이 안 들리고, 음성 인식이 소리를 끊는 걸 막으려고요) ② 스크롤·소리 조절 뒤에는 다시 재생해요 ③ 계속 모드에서 새 영상이 재생되면 계속 모드를 끝내고 호출어 모드로 돌아가요.
    private fun session() {
        var continuous = false; var lastOk = android.os.SystemClock.uptimeMillis(); var first = true
        var paused = false
        if (cfg.watchMode && playing()) { mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE); paused = true; Bus.log("⏸ 영상을 잠깐 멈췄어요"); try { Thread.sleep(400) } catch (e: Exception) { } }
        fun resume() { if (paused && !playing()) { mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY); Bus.log("▶ 영상을 다시 재생해요") }; paused = false }
        while (running) {
            val text = captureText(first); first = false
            if (text == null) {
                if (!continuous) { Bus.set(State.LISTENING, ""); resume(); return }
                if (android.os.SystemClock.uptimeMillis() - lastOk > cfg.idleSec * 1000L) { Bus.log("⏹ 계속 모드를 끝냈어요 (말이 없어서)"); toast("계속 모드를 끝냈어요"); resume(); return }
                continue
            }
            val (cont, rest) = ControlParser.stripContinuous(text)
            if (cont && !continuous) { continuous = true; Bus.log("🔁 계속 모드 시작 — \"그만\"이라고 하면 끝나요"); toast("계속 모드: 명령을 이어서 말씀하세요") }
            if (rest.isEmpty()) { lastOk = android.os.SystemClock.uptimeMillis(); if (!continuous) { resume(); return }; continue }   // "계속"만 말했으면 다음 명령을 기다려요
            if (continuous && ControlParser.isEnd(rest)) { Bus.log("⏹ 계속 모드를 끝냈어요"); toast("계속 모드를 끝냈어요"); resume(); return }
            val understood = handleBlocking(rest)
            if (understood) lastOk = android.os.SystemClock.uptimeMillis()
            if (!continuous) { if (cfg.resumeAfter && WatchPolicy.shouldResume(if (understood) rest else null)) resume(); return }
            try { Thread.sleep(2200) } catch (e: Exception) { }   // 화면이 바뀌고 새 영상이 재생되기 시작할 때까지 잠깐 기다려요
            if (playing()) { Bus.log("▶ 영상이 재생돼서 계속 모드를 끝냈어요. 다시 부르면 영상을 잠깐 멈추고 들을게요."); toast("영상이 재생돼서 계속 모드를 끝냈어요"); return }
        }
    }
    // 명령을 실행하고 끝날 때까지 기다려요. 이해했으면 true.
    private fun handleBlocking(text: String): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (km.isKeyguardLocked) { Bus.log("🔒 잠겨 있어서 실행하지 못했어요. 잠금을 풀어 주세요."); toast("잠겨 있어요. 잠금을 풀어 주세요"); return false }
        val latch = CountDownLatch(1)
        Bus.set(State.WORKING, "실행 중…")
        val msg = Runner.runText(this, cfg, text) { _ -> latch.countDown() }
        if (msg != null) { Bus.log("⚠️ $msg"); toast(msg); return false }
        latch.await(90, TimeUnit.SECONDS)
        return true
    }

    fun handle(text: String) {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (km.isKeyguardLocked) {
            if (cfg.runWhenLocked) { pendingText = text; Bus.log("🔒 잠겨 있어요. 잠금을 풀면 실행할게요: \"$text\""); toast("잠금을 풀면 실행할게요"); registerUnlock() } else Bus.log("🔒 잠겨 있어서 실행하지 못했어요")
            return
        }
        run(text)
    }
    private fun registerUnlock() {
        if (unlockReceiver != null) return
        unlockReceiver = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { val t = pendingText; pendingText = null; try { unregisterReceiver(this) } catch (e: Exception) { }; unlockReceiver = null; if (t != null) main.postDelayed({ run(t) }, 1200) } }
        registerReceiver(unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT))
    }
    fun run(text: String) {
        val msg = Runner.runText(this, cfg, text) { r -> Bus.set(State.LISTENING, "\"${cfg.wakePhrase}\" 라고 불러 보세요") }
        if (msg != null) { Bus.log("⚠️ $msg"); toast(msg) }
    }
    private fun toast(m: String) { main.post { Toast.makeText(applicationContext, m, Toast.LENGTH_LONG).show() } }

    // ---- 알림 ----
    private fun channel() { if (Build.VERSION.SDK_INT >= 26) (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(NotificationChannel(CH, "듣는 중 표시", NotificationManager.IMPORTANCE_LOW)) }
    private fun pi(a: String, c: Int) = PendingIntent.getService(this, c, Intent(this, ListenService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_stat).setContentTitle("듣는 중이에요").setContentText("\"${cfg.wakePhrase}\" 라고 부르거나 \"말하기\"를 누르세요").setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "🎙 말하기", pi(ACTION_SPEAK, 1)).build()).addAction(Notification.Action.Builder(null, "듣기 끄기", pi(ACTION_STOP, 2)).build()).build()
    }
    override fun onDestroy() { running = false; try { unlockReceiver?.let { unregisterReceiver(it) } } catch (e: Exception) { }; try { thread?.join(1500) } catch (e: Exception) { }; Bus.set(State.OFF); instance = null; super.onDestroy() }
}
