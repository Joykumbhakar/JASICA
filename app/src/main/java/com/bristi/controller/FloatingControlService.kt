package com.bristi.controller

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

class FloatingControlService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var composeView: ComposeView
    private lateinit var params: WindowManager.LayoutParams
    private var isViewAttached = false
    private var mediaPlayer: MediaPlayer? = null
    private var bottomBlobView: ComposeView? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var liveRecognizer: SpeechRecognizer? = null

    private enum class LiveModeState { LISTENING, PROCESSING, CONFIRMED, PAUSED, ERROR }
    private var liveModeState = mutableStateOf(LiveModeState.PAUSED)
    private var liveTranscript = mutableStateOf("")
    private var liveStatusText = mutableStateOf("")
    private var liveVoiceLevel = mutableFloatStateOf(0f)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundServiceNotification()
        setupFloatingView()
    }

    private fun startForegroundServiceNotification() {
        val channelId = "floating_control_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Quick Access",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("Jasica Quick Access Active")
                .setContentText("Tap the floating icon to control devices.")
                .setSmallIcon(R.drawable.ic_ai_waves)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Jasica Quick Access Active")
                .setContentText("Tap the floating icon to control devices.")
                .setSmallIcon(R.drawable.ic_ai_waves)
                .build()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                1003,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(1003, notification)
        }
    }

    private fun attachComposeLifecycle(view: ComposeView) {
        val lifecycleOwner = MyLifecycleOwner()
        lifecycleOwner.performRestore(null)
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        view.setViewTreeLifecycleOwner(lifecycleOwner)
        view.setViewTreeViewModelStoreOwner(object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        })
        view.setViewTreeSavedStateRegistryOwner(lifecycleOwner)
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun setupFloatingView() {
        composeView = ComposeView(this).apply {
            setContent {
                FloatingWidgetContent(
                    onClose = { stopSelf() },
                    onDeviceTap = { idx -> toggleDevice(idx) },
                    onMicTap = { showBottomVoiceBlob() }
                )
            }
        }
        attachComposeLifecycle(composeView)

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 48
            y = 320
        }

        windowManager.addView(composeView, params)
        isViewAttached = true
    }

    private fun playStartSound() {
        try {
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer.create(this, R.raw.start)
            mediaPlayer?.setOnCompletionListener {
                it.release()
                mediaPlayer = null
            }
            mediaPlayer?.start()
        } catch (e: Exception) {
            android.util.Log.e("FloatingService", "Could not play sound: ${e.message}")
        }
    }

    private fun toggleDevice(deviceIndex: Int) {
        val prefs = getSharedPreferences("JasicaSettings", Context.MODE_PRIVATE)
        val devId = deviceConfigForIndex(deviceIndex).id
        val isOn = JasicaBluetoothManager.deviceStates[devId] ?: prefs.getBoolean("DEV_$devId", false)
        val nextState = !isOn
        val (_, command) = resolvePinCommand(prefs, deviceIndex, turnOn = nextState)

        JasicaBluetoothManager.sendRawCommand(command)
        JasicaBluetoothManager.deviceStates[devId] = nextState
        prefs.edit().putBoolean("DEV_$devId", nextState).apply()
    }

    private fun showBottomVoiceBlob() {
        if (bottomBlobView != null) return

        playStartSound()
        liveTranscript.value = ""
        liveStatusText.value = ""
        liveVoiceLevel.floatValue = 0f

        val hasMicPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (hasMicPermission && SpeechRecognizer.isRecognitionAvailable(this)) {
            startLiveListening()
        } else {
            liveModeState.value = LiveModeState.PAUSED
            liveStatusText.value = if (!hasMicPermission) {
                "Tap the open button to enable microphone"
            } else {
                "Tap the mic to speak"
            }
        }

        val auroraView = ComposeView(this).apply {
            setContent {
                LiveAssistantAuroraOverlay(
                    onToggleListen = {
                        when (liveModeState.value) {
                            LiveModeState.LISTENING -> pauseLiveListening()
                            LiveModeState.PROCESSING -> Unit
                            else -> {
                                if (hasMicPermission && SpeechRecognizer.isRecognitionAvailable(this@FloatingControlService)) {
                                    startLiveListening()
                                } else {
                                    launchAppWithMic()
                                }
                            }
                        }
                    },
                    onOpenApp = { launchAppWithMic() },
                    onDismissComplete = {
                        mainHandler.post { removeBottomBlob() }
                    }
                )
            }
        }
        bottomBlobView = auroraView
        attachComposeLifecycle(auroraView)

        val auroraParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        windowManager.addView(auroraView, auroraParams)
    }

    private fun launchAppWithMic(queryText: String? = null) {
        stopLiveRecognizer()
        val intent = Intent(this@FloatingControlService, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (!queryText.isNullOrBlank()) {
                putExtra("LIVE_QUERY_TEXT", queryText)
            } else {
                putExtra("START_MIC_FROM_WIDGET", true)
            }
        }
        startActivity(intent)
    }

    private fun stopLiveRecognizer() {
        try {
            liveRecognizer?.cancel()
            liveRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            liveRecognizer = null
        }
        liveVoiceLevel.floatValue = 0f
    }

    private fun pauseLiveListening() {
        stopLiveRecognizer()
        liveModeState.value = LiveModeState.PAUSED
        liveStatusText.value = "Paused • Tap mic to resume"
    }

    private fun startLiveListening() {
        stopLiveRecognizer()
        liveTranscript.value = ""
        liveStatusText.value = "Listening…"
        liveModeState.value = LiveModeState.LISTENING

        try {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    liveModeState.value = LiveModeState.LISTENING
                    liveStatusText.value = "Listening…"
                }

                override fun onBeginningOfSpeech() {
                    liveModeState.value = LiveModeState.LISTENING
                }

                override fun onRmsChanged(rmsdB: Float) {
                    // Normalize typical SpeechRecognizer rmsdB (-2..10) into 0f..1f
                    val normalized = ((rmsdB + 2f) / 11f).coerceIn(0f, 1f)
                    liveVoiceLevel.floatValue = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    liveVoiceLevel.floatValue = 0f
                    if (liveModeState.value == LiveModeState.LISTENING) {
                        liveModeState.value = LiveModeState.PROCESSING
                        liveStatusText.value = "Thinking…"
                    }
                }

                override fun onError(error: Int) {
                    liveVoiceLevel.floatValue = 0f
                    liveModeState.value = LiveModeState.ERROR
                    liveStatusText.value = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that • Tap mic to try again"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                        SpeechRecognizer.ERROR_AUDIO -> "Audio unavailable • Tap mic to retry"
                        else -> "Tap mic to try again"
                    }
                }

                override fun onResults(results: Bundle?) {
                    liveVoiceLevel.floatValue = 0f
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (spoken.isEmpty()) {
                        liveModeState.value = LiveModeState.ERROR
                        liveStatusText.value = "Didn't catch that • Tap mic to try again"
                        return
                    }
                    liveTranscript.value = spoken
                    handleLiveCommand(spoken)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        liveTranscript.value = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            liveRecognizer = recognizer
            recognizer.startListening(intent)
        } catch (e: Exception) {
            android.util.Log.e("FloatingService", "Live speech recognizer failed: ${e.message}")
            liveModeState.value = LiveModeState.ERROR
            liveStatusText.value = "Tap open to speak in JASICA"
        }
    }

    private fun handleLiveCommand(rawText: String) {
        val text = rawText.lowercase().trim()
        val prefs = getSharedPreferences("JasicaSettings", Context.MODE_PRIVATE)

        // Instant global commands
        if (Regex("\\b(all on|turn on all|everything on|lights on|turn on lights)\\b").containsMatchIn(text)) {
            DEFAULT_DEVICES.forEachIndexed { idx, dev ->
                val (_, cmd) = resolvePinCommand(prefs, idx + 1, turnOn = true)
                JasicaBluetoothManager.sendRawCommand(cmd)
                JasicaBluetoothManager.deviceStates[dev.id] = true
                prefs.edit().putBoolean("DEV_${dev.id}", true).apply()
            }
            confirmAndResume("All devices turned ON")
            return
        }
        if (Regex("\\b(all off|turn off all|everything off|lights off|turn off lights)\\b").containsMatchIn(text)) {
            DEFAULT_DEVICES.forEachIndexed { idx, dev ->
                val (_, cmd) = resolvePinCommand(prefs, idx + 1, turnOn = false)
                JasicaBluetoothManager.sendRawCommand(cmd)
                JasicaBluetoothManager.deviceStates[dev.id] = false
                prefs.edit().putBoolean("DEV_${dev.id}", false).apply()
            }
            confirmAndResume("All devices turned OFF")
            return
        }

        // Instant per-device ON / OFF matching using custom or default device names
        val wantsOn = Regex("\\b(on|enable|activate|start|open)\\b").containsMatchIn(text)
        val wantsOff = Regex("\\b(off|disable|deactivate|stop|close|shut)\\b").containsMatchIn(text)
        if (wantsOn xor wantsOff) {
            val turnOn = wantsOn
            for ((index, dev) in DEFAULT_DEVICES.withIndex()) {
                val customName = (prefs.getString("DEV_${dev.id}_NAME", dev.defaultName) ?: dev.defaultName).trim()
                val num = index + 1
                val matchesName = customName.isNotEmpty() && text.contains(customName.lowercase())
                val matchesNumber = Regex("\\b(led|light|device|switch|pin)?\\s*$num\\b").containsMatchIn(text) &&
                    Regex("\\b(led|light|device|switch|pin)\\b").containsMatchIn(text)
                if (matchesName || matchesNumber) {
                    val (_, cmd) = resolvePinCommand(prefs, num, turnOn = turnOn)
                    JasicaBluetoothManager.sendRawCommand(cmd)
                    JasicaBluetoothManager.deviceStates[dev.id] = turnOn
                    prefs.edit().putBoolean("DEV_${dev.id}", turnOn).apply()
                    confirmAndResume("$customName turned ${if (turnOn) "ON" else "OFF"}")
                    return
                }
            }
        }

        // Complex / conversational query -> seamlessly hand off to MainActivity AI assistant
        liveModeState.value = LiveModeState.PROCESSING
        liveStatusText.value = "Opening JASICA…"
        mainHandler.postDelayed({
            launchAppWithMic(queryText = rawText)
            removeBottomBlob()
        }, 380)
    }

    private fun confirmAndResume(message: String) {
        liveModeState.value = LiveModeState.CONFIRMED
        liveStatusText.value = message
        vibrateBrief()
        mainHandler.postDelayed({
            if (bottomBlobView != null && liveModeState.value == LiveModeState.CONFIRMED) {
                startLiveListening()
            }
        }, 1450)
    }

    private fun vibrateBrief() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager
                mgr.defaultVibrator.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(45)
                }
            }
        } catch (_: Exception) {}
    }

    @Composable
    private fun LiveAssistantAuroraOverlay(
        onToggleListen: () -> Unit,
        onOpenApp: () -> Unit,
        onDismissComplete: () -> Unit
    ) {
        var visible by remember { mutableStateOf(false) }
        var isDismissing by remember { mutableStateOf(false) }
        val mode by liveModeState
        val transcript by liveTranscript
        val statusText by liveStatusText
        val rawVoiceLevel by liveVoiceLevel

        // Smooth voice amplitude response so aurora and equalizer never jitter
        val smoothVoice by animateFloatAsState(
            targetValue = if (mode == LiveModeState.LISTENING) rawVoiceLevel else 0f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
            label = "smoothVoice"
        )

        LaunchedEffect(Unit) { visible = true }

        val transition = updateTransition(targetState = visible, label = "aurora_visibility")
        val overlayAlpha by transition.animateFloat(
            transitionSpec = { tween(durationMillis = 360, easing = FastOutSlowInEasing) },
            label = "auroraAlpha"
        ) { if (it) 1f else 0f }
        val contentSlideY by transition.animateFloat(
            transitionSpec = { spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessLow) },
            label = "auroraSlide"
        ) { if (it) 0f else 140f }

        var phase by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(Unit) {
            var lastNanos = 0L
            while (true) {
                withFrameNanos { frameNanos ->
                    if (lastNanos != 0L) {
                        val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceAtMost(0.05f)
                        val speed = when (mode) {
                            LiveModeState.LISTENING -> 1.15f + smoothVoice * 1.4f
                            LiveModeState.PROCESSING -> 2.1f
                            LiveModeState.CONFIRMED -> 1.35f
                            else -> 0.55f
                        }
                        phase += dt * speed
                    }
                    lastNanos = frameNanos
                }
            }
        }

        // Subtle reactive accent palette shifts by state
        val huePrimary by animateColorAsState(
            targetValue = when (mode) {
                LiveModeState.CONFIRMED -> Color(0xFF34D399)
                LiveModeState.PAUSED -> Color(0xFF60A5FA)
                LiveModeState.ERROR -> Color(0xFFF59E0B)
                else -> Color(0xFF4F9CFF)
            },
            animationSpec = tween(420),
            label = "huePrimary"
        )
        val hueSecondary by animateColorAsState(
            targetValue = when (mode) {
                LiveModeState.CONFIRMED -> Color(0xFF10B981)
                LiveModeState.PAUSED -> Color(0xFF6366F1)
                LiveModeState.ERROR -> Color(0xFF818CF8)
                else -> Color(0xFF8B6CF6)
            },
            animationSpec = tween(420),
            label = "hueSecondary"
        )
        val hueAccent by animateColorAsState(
            targetValue = when (mode) {
                LiveModeState.CONFIRMED -> Color(0xFF6EE7B7)
                else -> Color(0xFF5CE1FF)
            },
            animationSpec = tween(420),
            label = "hueAccent"
        )

        fun dismiss(afterExit: (() -> Unit)? = null) {
            if (isDismissing) return
            isDismissing = true
            stopLiveRecognizer()
            visible = false
            mainHandler.postDelayed({
                afterExit?.invoke()
                onDismissComplete()
            }, 320)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = overlayAlpha }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { dismiss() }
        ) {
            // ── Deep obsidian-indigo horizon scrim (transparent above) ─────────
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.36f to Color.Transparent,
                            0.64f to Color(0xFF040712).copy(alpha = 0.28f),
                            0.84f to Color(0xFF050817).copy(alpha = 0.72f),
                            1.00f to Color(0xFF03050F).copy(alpha = 0.92f)
                        )
                    )
            )

            // ── Soft Feathered Volumetric Aurora & Perimeter Edge Wash ─────────
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = contentSlideY * 0.35f }
            ) {
                val w = size.width
                val h = size.height
                val amp = 0.85f + smoothVoice * 0.55f

                // Feathered side/top/bottom edge glow (soft wash instead of harsh stroke)
                val edgeThickBottom = h * (0.14f + smoothVoice * 0.06f)
                val edgeThickSide = w * (0.09f + smoothVoice * 0.03f)
                val edgeThickTop = h * 0.055f

                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            huePrimary.copy(alpha = 0.24f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = edgeThickTop
                    ),
                    size = Size(w, edgeThickTop)
                )
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            hueAccent.copy(alpha = 0.22f + smoothVoice * 0.14f),
                            Color.Transparent
                        ),
                        startX = 0f,
                        endX = edgeThickSide
                    ),
                    size = Size(edgeThickSide, h)
                )
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            hueSecondary.copy(alpha = 0.22f + smoothVoice * 0.14f)
                        ),
                        startX = w - edgeThickSide,
                        endX = w
                    ),
                    topLeft = Offset(w - edgeThickSide, 0f),
                    size = Size(edgeThickSide, h)
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            huePrimary.copy(alpha = 0.26f + smoothVoice * 0.16f)
                        ),
                        startY = h - edgeThickBottom,
                        endY = h
                    ),
                    topLeft = Offset(0f, h - edgeThickBottom),
                    size = Size(w, edgeThickBottom)
                )

                // Softly drifting volumetric aurora plumes rising from the bottom horizon
                val p1x = w * (0.18f + 0.15f * sin(phase * 0.80f))
                val p1y = h * (0.98f - 0.05f * cos(phase * 0.65f) - smoothVoice * 0.05f)
                val p1r = w * 0.82f * amp

                val p2x = w * (0.50f + 0.18f * cos(phase * 0.68f + 1.2f))
                val p2y = h * (1.00f - 0.06f * sin(phase * 0.88f) - smoothVoice * 0.06f)
                val p2r = w * 0.78f * (0.92f + smoothVoice * 0.45f)

                val p3x = w * (0.84f + 0.13f * sin(phase * 0.92f + 2.3f))
                val p3y = h * (0.97f - 0.04f * cos(phase * 0.74f + 0.5f) - smoothVoice * 0.05f)
                val p3r = w * 0.80f * amp

                val p4x = w * (0.50f + 0.22f * sin(phase * 0.52f))
                val p4y = h * (0.94f - smoothVoice * 0.04f)
                val p4r = w * 0.56f * (0.95f + smoothVoice * 0.4f)

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            hueAccent.copy(alpha = 0.52f + smoothVoice * 0.18f),
                            huePrimary.copy(alpha = 0.24f),
                            Color.Transparent
                        ),
                        center = Offset(p1x, p1y),
                        radius = p1r
                    ),
                    radius = p1r,
                    center = Offset(p1x, p1y)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            huePrimary.copy(alpha = 0.58f + smoothVoice * 0.16f),
                            hueSecondary.copy(alpha = 0.28f),
                            Color.Transparent
                        ),
                        center = Offset(p2x, p2y),
                        radius = p2r
                    ),
                    radius = p2r,
                    center = Offset(p2x, p2y)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            hueSecondary.copy(alpha = 0.54f + smoothVoice * 0.16f),
                            Color(0xFFD96570).copy(alpha = if (mode == LiveModeState.CONFIRMED) 0.06f else 0.18f),
                            Color.Transparent
                        ),
                        center = Offset(p3x, p3y),
                        radius = p3r
                    ),
                    radius = p3r,
                    center = Offset(p3x, p3y)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.18f + smoothVoice * 0.20f),
                            hueAccent.copy(alpha = 0.12f),
                            Color.Transparent
                        ),
                        center = Offset(p4x, p4y),
                        radius = p4r
                    ),
                    radius = p4r,
                    center = Offset(p4x, p4y)
                )

                // Graceful layered silk aurora wave curves gliding along the lower edge
                val waveBaseY = h * (0.955f - smoothVoice * 0.028f)
                val waveAmp = (18.dp.toPx() + smoothVoice * 28.dp.toPx())
                val silkCurves = 3
                for (layer in 0 until silkCurves) {
                    val path = Path()
                    val phaseOffset = layer * 1.15f
                    val yOffset = (layer - 1) * 10.dp.toPx()
                    val steps = 40
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = w * t
                        val envelope = sin(t * PI).toFloat()
                        val y = waveBaseY + yOffset +
                            sin(t * 2.4 * PI + phase + phaseOffset).toFloat() * waveAmp * envelope * 0.7f +
                            cos(t * 1.3 * PI - phase * 0.7 + phaseOffset).toFloat() * waveAmp * envelope * 0.35f
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                hueAccent.copy(alpha = if (layer == 1) 0.58f else 0.28f),
                                Color.White.copy(alpha = if (layer == 1) 0.65f else 0.22f),
                                hueSecondary.copy(alpha = if (layer == 1) 0.58f else 0.28f),
                                Color.Transparent
                            )
                        ),
                        style = Stroke(
                            width = if (layer == 1) 2.2.dp.toPx() else 1.2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    )
                }

                // Hairline luminous glass rim at the very bottom edge
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            hueAccent.copy(alpha = 0.85f),
                            Color.White.copy(alpha = 0.92f),
                            hueSecondary.copy(alpha = 0.85f),
                            Color.Transparent
                        )
                    ),
                    topLeft = Offset(0f, h - 2.5.dp.toPx()),
                    size = Size(w, 2.5.dp.toPx())
                )
            }

            // ── Top Minimal Brand Pill ─────────────────────────────────────────
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp)
                    .graphicsLayer { translationY = -contentSlideY * 0.25f }
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x660B1020))
                    .border(
                        width = 0.8.dp,
                        color = Color.White.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(50)
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                FourPointSparkleIcon(
                    phase = phase,
                    primary = hueAccent,
                    secondary = hueSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "JASICA Live",
                    color = Color.White.copy(alpha = 0.96f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.2.sp
                )
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            when (mode) {
                                LiveModeState.CONFIRMED -> Color(0xFF34D399)
                                LiveModeState.LISTENING -> Color(0xFF60A5FA)
                                LiveModeState.ERROR -> Color(0xFFF59E0B)
                                else -> Color(0xFF9CA3AF)
                            }
                        )
                )
            }

            // ── Lower Transcript + Action Dock ─────────────────────────────────
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer { translationY = contentSlideY }
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 46.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Live transcript / feedback area
                AnimatedContent(
                    targetState = when {
                        mode == LiveModeState.CONFIRMED -> "CONFIRMED"
                        transcript.isNotEmpty() -> "TRANSCRIPT"
                        else -> "STATUS"
                    },
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "liveTextContent"
                ) { kind ->
                    when (kind) {
                        "CONFIRMED" -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF065F46).copy(alpha = 0.65f))
                                .border(1.dp, Color(0xFF34D399).copy(alpha = 0.55f), RoundedCornerShape(50))
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color(0xFF6EE7B7),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = statusText,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        "TRANSCRIPT" -> Text(
                            text = transcript,
                            color = Color.White,
                            fontSize = 21.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )

                        else -> Text(
                            text = statusText.ifEmpty { "Listening…" },
                            color = Color.White.copy(alpha = 0.86f),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(Modifier.height(26.dp))

                // 3-Button Frosted Glass Action Dock
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { /* prevent background scrim dismiss */ }
                ) {
                    // Left: Open full JASICA app
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(0.9.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            .clickable {
                                dismiss(afterExit = onOpenApp)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInFull,
                            contentDescription = "Open JASICA",
                            tint = Color.White,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    // Center: Reactive Live Voice Pill (Equalizer / Pause / Retry)
                    val orbInteraction = remember { MutableInteractionSource() }
                    val isOrbPressed by orbInteraction.collectIsPressedAsState()
                    val orbScale by animateFloatAsState(
                        targetValue = if (isOrbPressed) 0.92f else (1f + smoothVoice * 0.08f),
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
                        label = "liveOrbScale"
                    )

                    Box(
                        modifier = Modifier
                            .size(width = 86.dp, height = 62.dp)
                            .scale(orbScale)
                            .shadow(
                                elevation = 20.dp,
                                shape = RoundedCornerShape(32.dp),
                                ambientColor = huePrimary,
                                spotColor = hueSecondary
                            )
                            .clip(RoundedCornerShape(32.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        hueAccent.copy(alpha = 0.95f),
                                        huePrimary.copy(alpha = 0.95f),
                                        hueSecondary.copy(alpha = 0.95f)
                                    )
                                )
                            )
                            .border(
                                width = 1.2.dp,
                                brush = Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.78f),
                                        Color.White.copy(alpha = 0.20f)
                                    )
                                ),
                                shape = RoundedCornerShape(32.dp)
                            )
                            .clickable(
                                interactionSource = orbInteraction,
                                indication = null
                            ) { onToggleListen() },
                        contentAlignment = Alignment.Center
                    ) {
                        when (mode) {
                            LiveModeState.LISTENING -> {
                                // Live voice-reactive 5-bar capsule equalizer
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    for (i in 0 until 5) {
                                        val idleWave = 0.28f + 0.35f * ((sin(phase * 2.8f + i * 0.95f) + 1f) * 0.5f)
                                        val voiceBoost = smoothVoice * (0.65f + 0.35f * ((cos(phase * 4.5f + i * 1.1f) + 1f) * 0.5f))
                                        val level = (idleWave + voiceBoost).coerceIn(0.22f, 1.0f)
                                        val centerWeight = 1f - abs(i - 2) * 0.16f
                                        Box(
                                            modifier = Modifier
                                                .width(4.5.dp)
                                                .height((30.dp * level * centerWeight).coerceAtLeast(7.dp))
                                                .clip(RoundedCornerShape(50))
                                                .background(Color.White)
                                        )
                                    }
                                }
                            }
                            LiveModeState.PROCESSING -> {
                                FourPointSparkleIcon(
                                    phase = phase * 1.8f,
                                    primary = Color.White,
                                    secondary = Color(0xFFE0F2FE),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            LiveModeState.CONFIRMED -> {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Done",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            LiveModeState.PAUSED -> {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Resume listening",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            LiveModeState.ERROR -> {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Retry listening",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }

                    // Right: Close Live Mode (soft coral-frosted pill)
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEF4444).copy(alpha = 0.28f))
                            .border(
                                width = 0.9.dp,
                                color = Color(0xFFFCA5A5).copy(alpha = 0.45f),
                                shape = CircleShape
                            )
                            .clickable { dismiss() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "End Live Mode",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun FourPointSparkleIcon(
        phase: Float,
        primary: Color,
        secondary: Color,
        modifier: Modifier = Modifier
    ) {
        val pulse = 0.92f + 0.08f * sin(phase * 2.1f)
        Canvas(modifier = modifier.scale(pulse)) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val r = minOf(w, h) * 0.48f
            val inner = r * 0.26f

            val star = Path().apply {
                moveTo(cx, cy - r)
                quadraticBezierTo(cx + inner * 0.35f, cy - inner * 0.35f, cx + r, cy)
                quadraticBezierTo(cx + inner * 0.35f, cy + inner * 0.35f, cx, cy + r)
                quadraticBezierTo(cx - inner * 0.35f, cy + inner * 0.35f, cx - r, cy)
                quadraticBezierTo(cx - inner * 0.35f, cy - inner * 0.35f, cx, cy - r)
                close()
            }
            drawPath(
                path = star,
                brush = Brush.linearGradient(
                    colors = listOf(primary, secondary),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
            )
        }
    }

    private fun removeBottomBlob() {
        stopLiveRecognizer()
        bottomBlobView?.let {
            if (it.isAttachedToWindow) {
                windowManager.removeView(it)
            }
        }
        bottomBlobView = null
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        removeBottomBlob()
        mediaPlayer?.release()
        mediaPlayer = null
        if (isViewAttached && composeView.isAttachedToWindow) {
            windowManager.removeView(composeView)
            isViewAttached = false
        }
    }

    @Composable
    fun FloatingWidgetContent(
        onClose: () -> Unit,
        onDeviceTap: (Int) -> Unit,
        onMicTap: () -> Unit
    ) {
        val context = LocalContext.current
        val prefs = remember { context.getSharedPreferences("JasicaSettings", Context.MODE_PRIVATE) }
        var prefsVersion by remember { mutableIntStateOf(0) }

        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                prefsVersion++
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }

        val isDark = remember(prefsVersion) { prefs.getBoolean("DARK_MODE", false) }
        val isBtConnected by JasicaBluetoothManager.isBtConnected
        var expanded by remember { mutableStateOf(false) }

        val deviceNames = remember(prefsVersion) {
            DEFAULT_DEVICES.map { dev ->
                prefs.getString("DEV_${dev.id}_NAME", dev.defaultName) ?: dev.defaultName
            }
        }

        // Hydrate state map from prefs so initial ON/OFF indicators match persisted state.
        LaunchedEffect(prefsVersion) {
            DEFAULT_DEVICES.forEach { dev ->
                if (!JasicaBluetoothManager.deviceStates.containsKey(dev.id)) {
                    JasicaBluetoothManager.deviceStates[dev.id] = prefs.getBoolean("DEV_${dev.id}", false)
                }
            }
        }

        val displayMetrics = context.resources.displayMetrics
        val orbSizePx = (56 * displayMetrics.density).toInt()
        val orbInteraction = remember { MutableInteractionSource() }
        val isOrbPressed by orbInteraction.collectIsPressedAsState()
        val orbScale by animateFloatAsState(
            targetValue = if (isOrbPressed) 0.9f else 1f,
            animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
            label = "orbScale"
        )

        val panelBg = if (isDark) Color(0xF01C1C1E) else Color(0xF7FFFFFF)
        val panelBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
        val titleColor = if (isDark) Color(0xFFF5F5F7) else Color(0xFF1C1C1E)
        val subtitleColor = if (isDark) Color(0xFFAEAEB2) else Color(0xFF6E6E73)
        val dividerColor = if (isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE5E5EA)
        val closeBg = if (isDark) Color(0xFF2C2C2E) else Color(0xFFEEEEF0)
        val closeTint = if (isDark) Color(0xFFD1D1D6) else Color(0xFF636366)

        Box(
            modifier = Modifier.pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val maxX = (displayMetrics.widthPixels - orbSizePx).coerceAtLeast(0)
                    val maxY = (displayMetrics.heightPixels - orbSizePx).coerceAtLeast(0)
                    params.x = (params.x + dragAmount.x).toInt().coerceIn(0, maxX)
                    params.y = (params.y + dragAmount.y).toInt().coerceIn(0, maxY)
                    if (isViewAttached && composeView.isAttachedToWindow) {
                        windowManager.updateViewLayout(composeView, params)
                    }
                }
            }
        ) {
            Row(verticalAlignment = Alignment.Top) {
                // ── Floating Jasica Orb ─────────────────────────────────────────
                Box(modifier = Modifier.size(58.dp)) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .align(Alignment.Center)
                            .scale(orbScale)
                            .shadow(
                                elevation = if (expanded) 12.dp else 10.dp,
                                shape = CircleShape,
                                ambientColor = Color(0xFF007AFF),
                                spotColor = Color(0xFF5E5CE6)
                            )
                            .clip(CircleShape)
                            .background(
                                brush = Brush.linearGradient(
                                    if (expanded) {
                                        listOf(Color(0xFF2C2C2E), Color(0xFF1C1C1E))
                                    } else {
                                        listOf(Color(0xFF3399FF), Color(0xFF007AFF), Color(0xFF5E5CE6))
                                    }
                                )
                            )
                            .border(
                                width = 1.2.dp,
                                brush = Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.6f),
                                        Color.White.copy(alpha = 0.15f)
                                    )
                                ),
                                shape = CircleShape
                            )
                            .clickable(
                                interactionSource = orbInteraction,
                                indication = null
                            ) { expanded = !expanded },
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = expanded,
                            transitionSpec = {
                                (fadeIn(tween(150)) + scaleIn(initialScale = 0.7f)) togetherWith
                                    (fadeOut(tween(120)) + scaleOut(targetScale = 0.7f))
                            },
                            label = "orbIcon"
                        ) { isExpanded ->
                            if (isExpanded) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Collapse Quick Access",
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            } else {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_ai_waves),
                                    contentDescription = "Quick Access",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }

                    // Live Bluetooth status dot
                    val statusColor by animateColorAsState(
                        targetValue = if (isBtConnected) Color(0xFF34C759) else Color(0xFF8E8E93),
                        label = "btStatusDot"
                    )
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .align(Alignment.BottomEnd)
                            .padding(1.dp)
                            .clip(CircleShape)
                            .background(if (isDark) Color(0xFF1C1C1E) else Color.White)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                }

                // ── Expandable Frosted Glass Control Panel ──────────────────────
                AnimatedVisibility(
                    visible = expanded,
                    enter = fadeIn(tween(180)) +
                        scaleIn(
                            initialScale = 0.88f,
                            animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)
                        ) +
                        slideInHorizontally(
                            initialOffsetX = { -it / 5 },
                            animationSpec = tween(220, easing = FastOutSlowInEasing)
                        ),
                    exit = fadeOut(tween(140)) +
                        scaleOut(targetScale = 0.9f) +
                        slideOutHorizontally(
                            targetOffsetX = { -it / 5 },
                            animationSpec = tween(160)
                        )
                ) {
                    Surface(
                        modifier = Modifier
                            .padding(start = 10.dp)
                            .width(236.dp)
                            .border(0.8.dp, panelBorder, RoundedCornerShape(22.dp)),
                        shape = RoundedCornerShape(22.dp),
                        color = panelBg,
                        shadowElevation = 14.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp)
                        ) {
                            // Header row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Quick Controls",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = titleColor,
                                        maxLines = 1
                                    )
                                    Spacer(Modifier.height(1.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isBtConnected) Color(0xFF34C759) else Color(0xFFFF9500)
                                                )
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = if (isBtConnected) "Connected" else "Disconnected",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = subtitleColor,
                                            maxLines = 1
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(closeBg)
                                        .clickable { onClose() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Hide floating widget",
                                        tint = closeTint,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            // 2-column grid for all 6 devices
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (rowStart in DEFAULT_DEVICES.indices step 2) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        for (offset in 0..1) {
                                            val index = rowStart + offset
                                            if (index < DEFAULT_DEVICES.size) {
                                                val dev = DEFAULT_DEVICES[index]
                                                val isOn = JasicaBluetoothManager.deviceStates[dev.id]
                                                    ?: prefs.getBoolean("DEV_${dev.id}", false)
                                                QuickDeviceTile(
                                                    name = deviceNames[index],
                                                    isOn = isOn,
                                                    isDark = isDark,
                                                    modifier = Modifier.weight(1f),
                                                    onClick = { onDeviceTap(index + 1) }
                                                )
                                            } else {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider(thickness = 0.6.dp, color = dividerColor)
                            Spacer(Modifier.height(10.dp))

                            // Voice command pill button
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        brush = Brush.horizontalGradient(
                                            listOf(Color(0xFF007AFF), Color(0xFF5E5CE6))
                                        )
                                    )
                                    .clickable {
                                        expanded = false
                                        onMicTap()
                                    }
                                    .padding(vertical = 10.dp, horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Voice Command",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = "Ask JASICA",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun QuickDeviceTile(
        name: String,
        isOn: Boolean,
        isDark: Boolean,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        val bgColor by animateColorAsState(
            targetValue = when {
                isOn -> Color(0xFF007AFF)
                isDark -> Color(0xFF2C2C2E)
                else -> Color(0xFFF2F2F7)
            },
            animationSpec = tween(200),
            label = "tileBg"
        )
        val borderColor by animateColorAsState(
            targetValue = when {
                isOn -> Color(0xFF4DA3FF).copy(alpha = 0.8f)
                isDark -> Color.White.copy(alpha = 0.06f)
                else -> Color.Black.copy(alpha = 0.04f)
            },
            animationSpec = tween(200),
            label = "tileBorder"
        )
        val contentColor by animateColorAsState(
            targetValue = when {
                isOn -> Color.White
                isDark -> Color(0xFFF2F2F7)
                else -> Color(0xFF1C1C1E)
            },
            animationSpec = tween(200),
            label = "tileText"
        )
        val statusColor by animateColorAsState(
            targetValue = when {
                isOn -> Color.White.copy(alpha = 0.85f)
                isDark -> Color(0xFF8E8E93)
                else -> Color(0xFF8E8E93)
            },
            animationSpec = tween(200),
            label = "tileStatus"
        )
        val iconBg by animateColorAsState(
            targetValue = when {
                isOn -> Color.White.copy(alpha = 0.24f)
                isDark -> Color.White.copy(alpha = 0.08f)
                else -> Color.White
            },
            animationSpec = tween(200),
            label = "tileIconBg"
        )

        Column(
            modifier = modifier
                .clip(RoundedCornerShape(14.dp))
                .background(bgColor)
                .border(0.8.dp, borderColor, RoundedCornerShape(14.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 9.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(iconBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        tint = if (isOn) Color.White else Color(0xFF007AFF),
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = if (isOn) "ON" else "OFF",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusColor,
                    letterSpacing = 0.4.sp
                )
            }
            Text(
                text = name,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    private class MyLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateRegistryController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

        fun handleLifecycleEvent(event: Lifecycle.Event) = lifecycleRegistry.handleLifecycleEvent(event)
        fun performRestore(savedState: android.os.Bundle?) = savedStateRegistryController.performRestore(savedState)
    }
}
