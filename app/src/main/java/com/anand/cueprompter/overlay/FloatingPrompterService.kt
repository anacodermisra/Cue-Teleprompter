package com.anand.cueprompter.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.anand.cueprompter.MainActivity
import com.anand.cueprompter.voice.ScriptWordAligner
import com.anand.cueprompter.voice.VoiceFollowEngine

/**
 * Floating translucent teleprompter overlay that runs above the stock Camera app,
 * Instagram, or TikTok with low-latency Voice-Follow or real WPM Auto-Speed scrolling.
 */
class FloatingPrompterService : Service() {

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private lateinit var layoutParams: WindowManager.LayoutParams
    private lateinit var scriptTextView: TextView
    private lateinit var scrollView: ScrollView
    private lateinit var statusView: TextView
    private lateinit var modeButton: TextView
    private lateinit var playPauseButton: TextView

    private var aligner: ScriptWordAligner? = null
    private var voiceEngine: VoiceFollowEngine? = null
    private var isVoiceMode = true
    private var isRunning = true
    private var wpm = 140
    private val mainHandler = Handler(Looper.getMainLooper())
    private var fontSizeSp = 20f
    private var lastAutoTickNs = 0L
    private var scrollRemainder = 0f

    private val autoScrollTick = object : Runnable {
        override fun run() {
            if (isRunning && !isVoiceMode && ::scrollView.isInitialized && ::scriptTextView.isInitialized) {
                val now = System.nanoTime()
                val dtSec = if (lastAutoTickNs == 0L) 0.016f else ((now - lastAutoTickNs) / 1_000_000_000f).coerceAtMost(0.1f)
                lastAutoTickNs = now

                val maxScroll = (scriptTextView.height - scrollView.height).coerceAtLeast(0)
                val wordCount = aligner?.tokens?.size?.coerceAtLeast(1) ?: 1
                val totalDurationSec = (wordCount * 60f) / wpm.coerceAtLeast(60)
                val pxPerSec = if (maxScroll > 0) (maxScroll / totalDurationSec) else (fontSizeSp * resources.displayMetrics.density * 1.4f)

                scrollRemainder += pxPerSec * dtSec
                val deltaInt = scrollRemainder.toInt()
                if (deltaInt != 0) {
                    scrollRemainder -= deltaInt
                    scrollView.scrollBy(0, deltaInt)
                }
                mainHandler.postDelayed(this, 16L)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent == null) {
            return START_REDELIVER_INTENT
        }
        val scriptBody = intent.getStringExtra(EXTRA_SCRIPT_BODY).orEmpty()
        fontSizeSp = intent.getFloatExtra(EXTRA_FONT_SIZE, 20f)
        isVoiceMode = intent.getBooleanExtra(EXTRA_VOICE_MODE, true)
        wpm = intent.getIntExtra(EXTRA_WPM, 140)
        isRunning = true

        runCatching {
            startForeground(NOTIFICATION_ID, buildNotification())
        }.onFailure {
            stopSelf()
            return START_NOT_STICKY
        }
        aligner = ScriptWordAligner(scriptBody)

        if (overlayView == null) {
            createOverlayView()
        } else {
            scriptTextView.textSize = fontSizeSp
        }
        renderHighlightedScript()
        scrollView.post { scrollView.scrollTo(0, 0) }
        applyMode()
        return START_REDELIVER_INTENT
    }

    private fun createOverlayView() {
        val density = resources.displayMetrics.density
        val widthPx = (resources.displayMetrics.widthPixels * 0.94f).toInt()
        val heightPx = (240 * density).toInt()

        layoutParams = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (28 * density).toInt()
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.argb(210, 10, 10, 12))
                cornerRadius = 18f * density
                setStroke((1 * density).toInt(), Color.argb(120, 255, 229, 0))
            }
            setPadding((12 * density).toInt(), (9 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
        }

        // Draggable header bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (8 * density).toInt())
        }

        statusView = TextView(this).apply {
            text = "● VOICE"
            textSize = 11f
            setTextColor(Color.parseColor("#10B981"))
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        playPauseButton = createChip("❚❚") {
            isRunning = !isRunning
            applyMode()
        }
        val resetBtn = createChip("↺") {
            resetScript()
        }
        modeButton = createChip("Voice") {
            isVoiceMode = !isVoiceMode
            isRunning = true
            applyMode()
        }
        val speedBtn = createChip("${wpm}w") {
            wpm = when {
                wpm < 140 -> 140
                wpm < 180 -> 180
                wpm < 220 -> 220
                wpm < 280 -> 280
                wpm < 340 -> 340
                else -> 110
            }
            (it as? TextView)?.text = "${wpm}w"
            if (!isVoiceMode) applyMode()
        }
        val minusBtn = createChip("A-") {
            fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(14f)
            scriptTextView.textSize = fontSizeSp
        }
        val plusBtn = createChip("A+") {
            fontSizeSp = (fontSizeSp + 2f).coerceAtLeast(14f).coerceAtMost(38f)
            scriptTextView.textSize = fontSizeSp
        }
        val closeBtn = createChip("✕") { stopSelf() }

        header.addView(statusView)
        header.addView(playPauseButton)
        header.addView(resetBtn)
        header.addView(modeButton)
        header.addView(speedBtn)
        header.addView(minusBtn)
        header.addView(plusBtn)
        header.addView(closeBtn)

        // Drag handler on header
        header.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f

            override fun onTouch(v: View?, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = layoutParams.x
                        startY = layoutParams.y
                        touchX = event.rawX
                        touchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val maxX = (resources.displayMetrics.widthPixels / 2)
                        val maxY = (resources.displayMetrics.heightPixels - (80 * density).toInt()).coerceAtLeast(0)
                        layoutParams.x = (startX + (event.rawX - touchX).toInt()).coerceIn(-maxX, maxX)
                        layoutParams.y = (startY + (event.rawY - touchY).toInt()).coerceIn(0, maxY)
                        runCatching { windowManager.updateViewLayout(overlayView, layoutParams) }
                        return true
                    }
                }
                return false
            }
        })

        scriptTextView = TextView(this).apply {
            textSize = fontSizeSp
            setTextColor(Color.WHITE)
            setLineSpacing(6f * density, 1.0f)
        }

        scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            addView(scriptTextView)
        }

        container.addView(header)
        container.addView(scrollView)
        overlayView = container
        windowManager.addView(overlayView, layoutParams)
    }

    private fun resetScript() {
        aligner?.reset()
        scrollRemainder = 0f
        lastAutoTickNs = 0L
        renderHighlightedScript()
        scrollView.scrollTo(0, 0)
        if (isVoiceMode && isRunning) {
            voiceEngine?.resetSession()
        }
    }

    private fun createChip(label: String, onClick: (View) -> Unit): TextView {
        val d = resources.displayMetrics.density
        return TextView(this).apply {
            text = label
            textSize = 11f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((7 * d).toInt(), (4 * d).toInt(), (7 * d).toInt(), (4 * d).toInt())
            background = GradientDrawable().apply {
                setColor(Color.argb(190, 32, 32, 40))
                cornerRadius = 9f * d
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = (4 * d).toInt()
            }
            setOnClickListener { v -> onClick(v) }
        }
    }

    private fun applyMode() {
        mainHandler.removeCallbacks(autoScrollTick)
        playPauseButton.text = if (isRunning) "❚❚" else "▶"
        modeButton.text = if (isVoiceMode) "Voice" else "Auto"

        if (!isRunning) {
            voiceEngine?.stop()
            statusView.text = "● PAUSED"
            statusView.setTextColor(Color.parseColor("#9CA3AF"))
            return
        }

        if (isVoiceMode) {
            statusView.text = "● VOICE"
            statusView.setTextColor(Color.parseColor("#10B981"))
            if (voiceEngine == null) {
                voiceEngine = VoiceFollowEngine(this) { partial ->
                    val idx = aligner?.onSpokenText(partial) ?: return@VoiceFollowEngine
                    mainHandler.post {
                        renderHighlightedScript()
                        scrollToWordIndex(idx)
                    }
                }
            }
            voiceEngine?.start()
        } else {
            voiceEngine?.stop()
            lastAutoTickNs = 0L
            scrollRemainder = 0f
            statusView.text = "▶ AUTO"
            statusView.setTextColor(Color.parseColor("#FFE500"))
            mainHandler.post(autoScrollTick)
        }
    }

    private fun renderHighlightedScript() {
        val current = aligner ?: return
        val activeIdx = current.currentIndex
        val ssb = SpannableStringBuilder()
        current.tokens.forEachIndexed { idx, token ->
            val start = ssb.length
            ssb.append(token.display)
            if (idx < current.tokens.lastIndex) ssb.append(" ")
            val color = when {
                !isVoiceMode -> Color.WHITE
                idx < activeIdx -> Color.argb(120, 200, 200, 210)
                idx == activeIdx -> Color.parseColor("#FFE500")
                else -> Color.WHITE
            }
            ssb.setSpan(ForegroundColorSpan(color), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        scriptTextView.text = ssb
    }

    private fun scrollToWordIndex(wordIdx: Int) {
        val layout = scriptTextView.layout ?: return
        val current = aligner ?: return
        if (current.tokens.isEmpty()) return
        var charOffset = 0
        for (i in 0 until wordIdx.coerceAtMost(current.tokens.size)) {
            charOffset += current.tokens[i].display.length + 1
        }
        val line = layout.getLineForOffset(charOffset.coerceAtMost(scriptTextView.text.length))
        val targetY = (layout.getLineTop(line) - (scrollView.height / 4)).coerceAtLeast(0)
        // Instant scroll eliminates sluggish catch-up lag behind live speech
        scrollView.scrollTo(0, targetY)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Cue Floating Prompter",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingPrompterService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Cue Prompter active")
            .setContentText("Floating above your camera app")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openIntent)
            .addAction(0, "Close", stopIntent)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(autoScrollTick)
        voiceEngine?.stop()
        overlayView?.let { runCatching { windowManager.removeView(it) } }
        overlayView = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "cue_overlay_channel"
        private const val NOTIFICATION_ID = 4201
        const val ACTION_STOP = "com.anand.cueprompter.STOP_OVERLAY"
        const val EXTRA_SCRIPT_BODY = "script_body"
        const val EXTRA_FONT_SIZE = "font_size"
        const val EXTRA_VOICE_MODE = "voice_mode"
        const val EXTRA_WPM = "wpm"

        fun start(context: Context, scriptBody: String, fontSizeSp: Float, voiceMode: Boolean, wpm: Int = 140) {
            val intent = Intent(context, FloatingPrompterService::class.java).apply {
                putExtra(EXTRA_SCRIPT_BODY, scriptBody)
                putExtra(EXTRA_FONT_SIZE, fontSizeSp)
                putExtra(EXTRA_VOICE_MODE, voiceMode)
                putExtra(EXTRA_WPM, wpm)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
