package com.anand.cueprompter.ui.screens

import android.annotation.SuppressLint
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import android.view.MotionEvent
import android.widget.Toast
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import com.anand.cueprompter.media.SharedMicRecorder
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.anand.cueprompter.data.AspectPreset
import com.anand.cueprompter.data.PrompterSettings
import com.anand.cueprompter.data.ScriptItem
import com.anand.cueprompter.data.ScrollMode
import com.anand.cueprompter.ui.theme.CueColors
import com.anand.cueprompter.voice.ScriptWordAligner
import com.anand.cueprompter.voice.VoiceFollowEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@SuppressLint("MissingPermission", "ClickableViewAccessibility")
@Composable
fun PrompterStudioScreen(
    script: ScriptItem,
    settings: PrompterSettings,
    onBack: () -> Unit,
    onLaunchOverlay: () -> Unit,
    onUpdateSettings: ((PrompterSettings) -> PrompterSettings) -> Unit,
    onToggleScrollMode: () -> Unit,
    onCycleAspect: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density

    var useFrontCamera by remember { mutableStateOf(true) }
    var isExposureLocked by remember { mutableStateOf(false) }
    var showSettingsPanel by remember { mutableStateOf(false) }
    var isRunning by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var discardNextRecording by remember { mutableStateOf(false) }
    var countdownValue by remember { mutableIntStateOf(0) }
    var recordingSeconds by remember { mutableIntStateOf(0) }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var videoCaptureRef by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var tempVideoFile by remember { mutableStateOf<File?>(null) }
    var tempAudioFile by remember { mutableStateOf<File?>(null) }
    var pendingDisplayName by remember { mutableStateOf("Cue.mp4") }
    val previewView = remember { PreviewView(context) }

    val aligner = remember(script.body) { ScriptWordAligner(script.body) }
    var activeWordIndex by remember(script.body) { mutableIntStateOf(0) }
    val scrollState = rememberScrollState()
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val voiceEngine = remember(context, aligner) {
        VoiceFollowEngine(context) { partial ->
            val nextIdx = aligner.onSpokenText(partial)
            activeWordIndex = nextIdx
        }
    }
    val voiceStatus by voiceEngine.statusText.collectAsState()
    val rmsLevel by voiceEngine.rmsLevel.collectAsState()

    fun resetScriptPosition() {
        aligner.reset()
        activeWordIndex = 0
        scope.launch { scrollState.scrollTo(0) }
        if (isRunning && settings.scrollMode == ScrollMode.VOICE_FOLLOW) {
            voiceEngine.resetSession()
        }
    }

    // Cleanup on exit
    DisposableEffect(Unit) {
        onDispose {
            activeRecording?.stop()
            voiceEngine.stop()
            tempVideoFile?.delete()
            tempAudioFile?.delete()
        }
    }

    // Bind CameraX whenever camera lens changes (guarded against active recording)
    LaunchedEffect(useFrontCamera) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrElse {
                Toast.makeText(context, "Camera init failed", Toast.LENGTH_SHORT).show()
                return@addListener
            }
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val qualitySelector = QualitySelector.fromOrderedList(
                listOf(Quality.UHD, Quality.FHD, Quality.HD),
                FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
            )
            val recorder = Recorder.Builder()
                .setQualitySelector(qualitySelector)
                .build()
            val videoCapture = VideoCapture.withOutput(recorder)
            videoCaptureRef = videoCapture

            val selector = if (useFrontCamera) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }
            runCatching {
                cameraProvider.unbindAll()
                cameraRef = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    videoCapture
                )
                isExposureLocked = false
            }.onFailure {
                Toast.makeText(context, "Camera unavailable on this lens", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    // Tap-to-focus on PreviewView
    LaunchedEffect(cameraRef) {
        previewView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                val factory = previewView.meteringPointFactory
                val point = factory.createPoint(event.x, event.y)
                val action = FocusMeteringAction.Builder(point).build()
                cameraRef?.cameraControl?.startFocusAndMetering(action)
                true
            } else {
                false
            }
        }
    }

    // Voice-Follow auto-start / stop (never kill shared mic while actively recording)
    LaunchedEffect(isRunning, settings.scrollMode, isRecording) {
        if (isRunning && settings.scrollMode == ScrollMode.VOICE_FOLLOW) {
            voiceEngine.start()
        } else if (!isRecording) {
            voiceEngine.stop()
        }
    }

    // Snappy Voice-Follow scroll keeping active word right below the front lens
    LaunchedEffect(activeWordIndex, textLayoutResult) {
        val layout = textLayoutResult ?: return@LaunchedEffect
        if (aligner.tokens.isEmpty() || settings.scrollMode != ScrollMode.VOICE_FOLLOW) return@LaunchedEffect
        var charOffset = 0
        val clamped = activeWordIndex.coerceAtMost(aligner.tokens.lastIndex)
        for (i in 0 until clamped) {
            charOffset += aligner.tokens[i].display.length + 1
        }
        val line = layout.getLineForOffset(charOffset.coerceAtMost(layout.layoutInput.text.length))
        val targetY = (layout.getLineTop(line) - 48f).coerceAtLeast(0f).toInt()
        scrollState.scrollTo(targetY)
    }

    // Accurate, touch-resilient Auto-Speed / WPM scroll loop
    LaunchedEffect(isRunning, settings.scrollMode, settings.wpm, textLayoutResult) {
        if (isRunning && settings.scrollMode == ScrollMode.AUTO_SPEED) {
            var lastNs = System.nanoTime()
            var remainder = 0f
            while (isActive) {
                delay(16L)
                val now = System.nanoTime()
                val dtSec = ((now - lastNs) / 1_000_000_000f).coerceAtMost(0.1f)
                lastNs = now

                // Pause gently while the user drags with their finger, then seamlessly resume
                if (scrollState.isScrollInProgress) {
                    remainder = 0f
                    continue
                }

                val maxScroll = scrollState.maxValue
                val wordCount = aligner.tokens.size.coerceAtLeast(1)
                val totalDurationSec = (wordCount * 60f) / settings.wpm.coerceAtLeast(60)
                val pxPerSec = if (maxScroll > 0) {
                    maxScroll / totalDurationSec
                } else {
                    settings.fontSizeSp * density * 1.6f
                }

                remainder += pxPerSec * dtSec
                if (remainder >= 1f) {
                    val step = remainder
                    remainder = 0f
                    // Safe scrollBy inside touch-resilient loop
                scrollState.scrollBy(step)
                }
            }
        }
    }

    // Recording duration timer
    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 0
            while (isRecording) {
                delay(1000L)
                recordingSeconds++
            }
        }
    }

    fun startVideoRecording() {
        val capture = videoCaptureRef ?: return
        discardNextRecording = false
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "Cue_$stamp.mp4"
        val vidFile = File(context.cacheDir, "cue_vid_$stamp.mp4")
        val audFile = File(context.cacheDir, "cue_aud_$stamp.m4a")
        tempVideoFile = vidFile
        tempAudioFile = audFile
        pendingDisplayName = name

        val fileOutput = FileOutputOptions.Builder(vidFile).build()

        activeRecording = capture.output
            .prepareRecording(context, fileOutput)
            .start(ContextCompat.getMainExecutor(context)) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> {
                        // Start audio inside Start callback so audio & video stay synced
                        voiceEngine.startAudioRecording(audFile)
                        isRecording = true
                    }
                    is VideoRecordEvent.Finalize -> {
                        val shouldDiscard = discardNextRecording
                        discardNextRecording = false
                        isRecording = false
                        val vFile = tempVideoFile
                        val aFile = tempAudioFile
                        val outName = pendingDisplayName
                        tempVideoFile = null
                        tempAudioFile = null

                        if (shouldDiscard) {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    voiceEngine.stopAudioRecordingAndAwait(1500L)
                                }
                                isRunning = false
                                vFile?.delete()
                                aFile?.delete()
                                resetScriptPosition()
                                Toast.makeText(context, "Take discarded — ready to retake", Toast.LENGTH_SHORT).show()
                            }
                        } else if (!event.hasError() && vFile != null && aFile != null) {
                            scope.launch {
                                Toast.makeText(context, "Saving video...", Toast.LENGTH_SHORT).show()
                                val result = withContext(Dispatchers.IO) {
                                    // Flush & finalize AAC .m4a (writes moov atom) BEFORE muxing!
                                    voiceEngine.stopAudioRecordingAndAwait(2500L)
                                    SharedMicRecorder.muxVideoAndAudioToGallery(context, vFile, aFile, outName)
                                }
                                isRunning = false
                                when {
                                    result.uri != null && result.hasAudio -> {
                                        Toast.makeText(context, "Saved with audio to Movies/Cue", Toast.LENGTH_SHORT).show()
                                    }
                                    result.uri != null && !result.hasAudio -> {
                                        Toast.makeText(context, "Saved (WARNING: no audio track captured)", Toast.LENGTH_LONG).show()
                                    }
                                    else -> {
                                        Toast.makeText(context, "Could not save video: ${result.error}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        } else {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    voiceEngine.stopAudioRecordingAndAwait(1500L)
                                }
                                isRunning = false
                                vFile?.delete()
                                aFile?.delete()
                                Toast.makeText(context, "Recording stopped: ${event.cause?.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
    }

    fun discardAndRetake() {
        if (isRecording) {
            discardNextRecording = true
            activeRecording?.stop()
            activeRecording = null
        } else {
            resetScriptPosition()
            Toast.makeText(context, "Script reset to start", Toast.LENGTH_SHORT).show()
        }
    }

    fun toggleRecord() {
        if (countdownValue > 0) return
        if (isRecording) {
            discardNextRecording = false
            activeRecording?.stop()
            activeRecording = null
            return
        }
        // Always start a fresh take cleanly from the top
        resetScriptPosition()
        scope.launch {
            if (settings.countdownSeconds > 0) {
                for (c in settings.countdownSeconds downTo 1) {
                    countdownValue = c
                    delay(1000L)
                }
                countdownValue = 0
            }
            isRunning = true
            startVideoRecording()
        }
    }

    val annotatedScript = remember(script.body, activeWordIndex, settings.scrollMode) {
        buildAnnotatedString {
            aligner.tokens.forEachIndexed { idx, token ->
                val color = when {
                    settings.scrollMode == ScrollMode.AUTO_SPEED -> Color.White
                    idx < activeWordIndex -> Color.White.copy(alpha = 0.42f)
                    idx == activeWordIndex -> CueColors.Accent
                    else -> Color.White
                }
                withStyle(
                    SpanStyle(
                        color = color,
                        fontWeight = if (idx == activeWordIndex && settings.scrollMode == ScrollMode.VOICE_FOLLOW) {
                            FontWeight.ExtraBold
                        } else {
                            FontWeight.SemiBold
                        }
                    )
                ) {
                    append(token.display)
                    if (idx < aligner.tokens.lastIndex) append(" ")
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // Camera Preview with real aspect ratio framing
        val previewModifier = when (settings.aspectPreset) {
            AspectPreset.FULL -> Modifier.fillMaxSize()
            AspectPreset.PORTRAIT_9_16 -> Modifier
                .fillMaxWidth()
                .aspectRatio(9f / 16f)
                .align(Alignment.Center)
            AspectPreset.LANDSCAPE_16_9 -> Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .align(Alignment.Center)
        }
        Box(
            modifier = previewModifier
                .clip(RoundedCornerShape(if (settings.aspectPreset == AspectPreset.FULL) 0.dp else 12.dp))
        ) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top-aligned Teleprompter Overlay Box (right below front camera lens)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .align(Alignment.TopCenter)
        ) {
            // Compact Top HUD Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onBack,
                    color = Color.Black.copy(alpha = 0.55f),
                    shape = CircleShape
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.padding(9.dp).size(20.dp)
                    )
                }

                // Voice status / Recording timer pill
                Surface(
                    onClick = onToggleScrollMode,
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        1.dp,
                        if (isRecording) CueColors.RecordRed
                        else if (settings.scrollMode == ScrollMode.VOICE_FOLLOW) CueColors.VoiceGreen
                        else CueColors.Accent
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isRecording) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(CueColors.RecordRed)
                            )
                            Text(
                                text = String.format(Locale.US, "%02d:%02d", recordingSeconds / 60, recordingSeconds % 60),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Icon(
                                Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = if (settings.scrollMode == ScrollMode.VOICE_FOLLOW) CueColors.VoiceGreen else CueColors.Accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (settings.scrollMode == ScrollMode.VOICE_FOLLOW) {
                                    if (isRunning) voiceStatus else "Voice-Follow"
                                } else {
                                    "${settings.wpm} WPM"
                                },
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Exposure / Focus Lock moved to top HUD so bottom shutter stays dead-center
                    Surface(
                        onClick = {
                            val locked = !isExposureLocked
                            isExposureLocked = locked
                            val camControl = cameraRef?.cameraControl
                            if (locked) {
                                if (previewView.width == 0 || previewView.height == 0) {
                                    isExposureLocked = false
                                    return@Surface
                                }
                                val center = previewView.meteringPointFactory.createPoint(
                                    previewView.width / 2f,
                                    previewView.height / 2f
                                )
                                val lockAction = FocusMeteringAction.Builder(
                                    center,
                                    FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                                ).disableAutoCancel().build()
                                camControl?.startFocusAndMetering(lockAction)
                                Toast.makeText(context, "AE/AF locked", Toast.LENGTH_SHORT).show()
                            } else {
                                camControl?.cancelFocusAndMetering()
                                Toast.makeText(context, "AE/AF unlocked", Toast.LENGTH_SHORT).show()
                            }
                        },
                        color = if (isExposureLocked) CueColors.Accent else Color.Black.copy(alpha = 0.55f),
                        shape = CircleShape
                    ) {
                        Icon(
                            if (isExposureLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = "Exposure Lock",
                            tint = if (isExposureLocked) Color.Black else Color.White,
                            modifier = Modifier.padding(9.dp).size(18.dp)
                        )
                    }
                    Surface(
                        onClick = onCycleAspect,
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = settings.aspectPreset.label,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp)
                        )
                    }
                    Surface(
                        onClick = onLaunchOverlay,
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = CircleShape
                    ) {
                        Icon(
                            Icons.Rounded.Layers,
                            contentDescription = "Float over stock camera",
                            tint = Color.White,
                            modifier = Modifier.padding(9.dp).size(19.dp)
                        )
                    }
                }
            }

            // Translucent Script Box pinned right under the lens
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = settings.overlayOpacity))
            ) {
                if (settings.showEyeLine) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 66.dp)
                            .height(1.5.dp)
                            .background(CueColors.Accent.copy(alpha = 0.28f))
                    )
                }

                if (settings.scrollMode == ScrollMode.VOICE_FOLLOW && isRunning) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(rmsLevel.coerceAtLeast(0.04f))
                            .height(3.dp)
                            .background(CueColors.VoiceGreen)
                            .align(Alignment.TopCenter)
                    )
                }

                Text(
                    text = annotatedScript,
                    fontSize = settings.fontSizeSp.sp,
                    lineHeight = (settings.fontSizeSp * 1.38f).sp,
                    textAlign = TextAlign.Center,
                    onTextLayout = { textLayoutResult = it },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = if (settings.mirrorHorizontal) -1f else 1f
                        }
                        .verticalScroll(scrollState)
                        .padding(horizontal = 18.dp, vertical = 24.dp)
                )

                // Soft bottom fade gradient so clipped lines transition smoothly
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = (settings.overlayOpacity + 0.15f).coerceAtMost(0.95f)))
                            )
                        )
                )
            }
        }

        // Giant Countdown Overlay
        if (countdownValue > 0) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$countdownValue",
                    fontSize = 112.sp,
                    fontWeight = FontWeight.Black,
                    color = CueColors.Accent
                )
            }
        }

        // Bottom Controls & Settings Drawer
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            AnimatedVisibility(visible = showSettingsPanel) {
                Surface(
                    color = Color.Black.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, CueColors.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        SettingSliderRow(
                            label = "Text Size (${settings.fontSizeSp.toInt()}sp)",
                            value = settings.fontSizeSp,
                            range = 18f..44f,
                            onValueChange = { v -> onUpdateSettings { it.copy(fontSizeSp = v) } }
                        )
                        SettingSliderRow(
                            label = "Auto Speed (${settings.wpm} WPM)",
                            value = settings.wpm.toFloat(),
                            range = 80f..400f,
                            onValueChange = { v -> onUpdateSettings { it.copy(wpm = v.toInt()) } }
                        )
                        SettingSliderRow(
                            label = "Box Opacity (${(settings.overlayOpacity * 100).toInt()}%)",
                            value = settings.overlayOpacity,
                            range = 0.25f..0.92f,
                            onValueChange = { v -> onUpdateSettings { it.copy(overlayOpacity = v) } }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                onClick = { onUpdateSettings { it.copy(mirrorHorizontal = !it.mirrorHorizontal) } },
                                color = if (settings.mirrorHorizontal) CueColors.Accent else CueColors.SurfaceElevated,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Flip,
                                        contentDescription = null,
                                        tint = if (settings.mirrorHorizontal) Color.Black else Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        "Mirror",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (settings.mirrorHorizontal) Color.Black else Color.White
                                    )
                                }
                            }

                            Surface(
                                onClick = { onUpdateSettings { it.copy(showEyeLine = !it.showEyeLine) } },
                                color = if (settings.showEyeLine) CueColors.Accent else CueColors.SurfaceElevated,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    "Eye-Line",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (settings.showEyeLine) Color.Black else Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }

                            Surface(
                                onClick = {
                                    val next = when (settings.countdownSeconds) {
                                        0 -> 3
                                        3 -> 5
                                        else -> 0
                                    }
                                    onUpdateSettings { it.copy(countdownSeconds = next) }
                                },
                                color = CueColors.SurfaceElevated,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    "Timer: ${settings.countdownSeconds}s",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Symmetrical Primary Action Row (Record shutter dead-center)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Retake / Discard current take without saving (or reset to top)
                IconButton(
                    onClick = { discardAndRetake() },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (isRecording) CueColors.RecordRed.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(
                        if (isRecording) Icons.Rounded.DeleteSweep else Icons.Rounded.Refresh,
                        contentDescription = if (isRecording) "Discard & Retake" else "Reset Script",
                        tint = Color.White
                    )
                }

                // Play/Pause Rehearsal (without recording)
                IconButton(
                    onClick = { isRunning = !isRunning },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                ) {
                    Icon(
                        if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Rehearse Scroll",
                        tint = CueColors.Accent,
                        modifier = Modifier.size(28.dp)
                    )
                }

                // Main Record Shutter Button (Dead Center)
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.25f))
                        .clickable { toggleRecord() },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isRecording) 30.dp else 60.dp)
                            .clip(if (isRecording) RoundedCornerShape(8.dp) else CircleShape)
                            .background(CueColors.RecordRed)
                    )
                }

                // Tune / Settings Drawer
                IconButton(
                    onClick = { showSettingsPanel = !showSettingsPanel },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (showSettingsPanel) CueColors.Accent else Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = "Settings",
                        tint = if (showSettingsPanel) Color.Black else Color.White
                    )
                }

                // Switch Front / Back Camera (blocked during recording to prevent lost takes)
                IconButton(
                    onClick = {
                        if (isRecording) {
                            Toast.makeText(context, "Stop recording to switch camera", Toast.LENGTH_SHORT).show()
                        } else {
                            useFrontCamera = !useFrontCamera
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Rounded.Cameraswitch, contentDescription = "Switch Camera", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun SettingSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = CueColors.Accent,
                activeTrackColor = CueColors.Accent,
                inactiveTrackColor = CueColors.Border
            )
        )
    }
}
