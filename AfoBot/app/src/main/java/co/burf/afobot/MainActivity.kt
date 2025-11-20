package co.burf.afobot

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.util.Log
import android.view.View
import android.view.WindowManager
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VoskRecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import org.json.JSONObject
import java.io.File
import java.io.ByteArrayOutputStream
import androidx.activity.ComponentActivity
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import com.google.gson.Gson
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.FileOutputStream
import java.util.concurrent.Executors
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import java.util.concurrent.ExecutorService
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.random.Random

class MainActivity : ComponentActivity() {

    private var hasAudioPermission = false
    private var hasCameraPermission = false
    private var textToSpeech: TextToSpeech? = null
    private var speechService: SpeechService? = null
    private var model: Model? = null
    private var imageCapture: ImageCapture? = null

    private var isListening = mutableStateOf(false)
    private var isSpeaking = mutableStateOf(false)

    // Server configuration - UPDATE THIS WITH YOUR SERVER IP
    private val SERVER_URL = "http://192.168.0.18:3000"
    private val okHttpClient = OkHttpClient()
    private val gson = Gson()
    private val cameraExecutor = Executors.newSingleThreadExecutor()

    private val requestPermissionsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
            hasAudioPermission = permissions[Manifest.permission.RECORD_AUDIO] ?: false
            hasCameraPermission = permissions[Manifest.permission.CAMERA] ?: false

            if (hasAudioPermission) {
                // Add delay to ensure Android has fully processed the permission grant
                android.os.Handler(mainLooper).postDelayed({
                    startListening()
                }, 500)
            }

            if (hasCameraPermission) {
                initializeCamera()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Kiosk mode setup
        setupKioskMode()

        // Prevent screen from sleeping
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        enableEdgeToEdge()

        // Initialize Text-to-Speech
        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                textToSpeech?.language = Locale.US
                Log.d("AfoBot", "TTS initialized successfully")
                // Say hello on launch
                android.os.Handler(mainLooper).postDelayed({
                    speakText("Hello! I'm ready to listen.")
                }, 500)
            } else {
                Log.e("AfoBot", "TTS initialization failed")
            }
        }

        // Check and request permissions
        hasAudioPermission =
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        hasCameraPermission =
            checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

        val permissionsToRequest = mutableListOf<String>()
        if (!hasAudioPermission) permissionsToRequest.add(Manifest.permission.RECORD_AUDIO)
        if (!hasCameraPermission) permissionsToRequest.add(Manifest.permission.CAMERA)

        if (permissionsToRequest.isNotEmpty()) {
            requestPermissionsLauncher.launch(permissionsToRequest.toTypedArray())
        } else {
            if (hasAudioPermission) {
                // Add delay to ensure audio subsystem is ready
                android.os.Handler(mainLooper).postDelayed({
                    startListening()
                }, 500)
            }
            if (hasCameraPermission) initializeCamera()
        }

        setContent {
            MaterialTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    RobotFaceScreen(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        isListening = isListening.value,
                        isSpeaking = isSpeaking.value
                    )
                }
            }
        }
    }

    private fun setupKioskMode() {
        // Hide system UI (navigation bar, status bar)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            setupKioskMode()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Disable back button to prevent exiting kiosk mode
        // Do nothing
    }

    private fun initializeCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()

                // Set up ImageCapture use case
                val imageCaptureBuilder = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                imageCapture = imageCaptureBuilder.build()

                // Select camera (front camera preferred)
                val cameraSelector = try {
                    CameraSelector.DEFAULT_FRONT_CAMERA.also {
                        Log.d("AfoBot", "Using front camera")
                    }
                } catch (e: Exception) {
                    Log.w("AfoBot", "Front camera not available, using back camera", e)
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                try {
                    // Unbind all use cases before rebinding
                    cameraProvider.unbindAll()

                    // Bind ImageCapture to lifecycle
                    cameraProvider.bindToLifecycle(
                        this,
                        cameraSelector,
                        imageCapture
                    )

                    Log.d("AfoBot", "✓ Camera initialized and ready for image capture")
                } catch (e: Exception) {
                    Log.e("AfoBot", "Failed to bind camera to lifecycle", e)
                    imageCapture = null
                }
            } catch (e: Exception) {
                Log.e("AfoBot", "Camera initialization failed", e)
                imageCapture = null
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun captureImageAndSendToServer(sentence: String) {
        val capture = imageCapture
        if (capture == null) {
            Log.w("AfoBot", "Camera not available, sending text only")
            sendToServer(sentence, null)
            return
        }

        capture.takePicture(cameraExecutor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    // Convert ImageProxy to Bitmap
                    val bitmap = imageProxyToBitmap(image)

                    // Save to file
                    val imageFile = File(cacheDir, "captured_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(imageFile).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    }

                    Log.d("AfoBot", "Image captured: ${imageFile.absolutePath}")
                    sendToServer(sentence, imageFile)
                } catch (e: Exception) {
                    Log.e("AfoBot", "Error processing captured image", e)
                    sendToServer(sentence, null)
                } finally {
                    image.close()
                }
            }

            override fun onError(exception: ImageCaptureException) {
                Log.e("AfoBot", "Image capture failed", exception)
                sendToServer(sentence, null)
            }
        })
    }

    private fun imageProxyToBitmap(image: ImageProxy): Bitmap {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private fun sendToServer(sentence: String, imageFile: File?) {
        Thread {
            try {
                val requestBody = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("sentence", sentence)

                if (imageFile != null && imageFile.exists()) {
                    requestBody.addFormDataPart(
                        "image",
                        imageFile.name,
                        imageFile.asRequestBody("image/jpeg".toMediaType())
                    )
                }

                val request = Request.Builder()
                    .url("$SERVER_URL/api/message")
                    .post(requestBody.build())
                    .build()

                Log.d("AfoBot", "Sending to server: $sentence")

                okHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body?.string()
                        Log.d("AfoBot", "Server response: $responseBody")

                        responseBody?.let {
                            val jsonResponse = JSONObject(it)
                            val botResponse = jsonResponse.optString("response", "I heard you.")

                            runOnUiThread {
                                //speakTextAndRestartListening(botResponse)
                            }
                        }

                        // Clean up image file
                        imageFile?.delete()
                    } else {
                        Log.e("AfoBot", "Server error: ${response.code}")
                        runOnUiThread {
                            speakTextAndRestartListening("Sorry, I had trouble connecting to my server.")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("AfoBot", "Error sending to server", e)
                runOnUiThread {
                    speakTextAndRestartListening("Sorry, I couldn't reach my server.")
                }
            }
        }.start()
    }

    private fun speakTextAndRestartListening(text: String) {
        isSpeaking.value = true
        speakText(text)

        // Restart listening after speaking with extra buffer to avoid hearing itself
        val wordCount = text.split(" ").size
        val estimatedSpeakTime = (wordCount * 400L) + 3000L  // Extra delay to prevent feedback loop
        android.os.Handler(mainLooper).postDelayed({
            Log.d("AfoBot", "Restarting listening after speaking...")
            isSpeaking.value = false
            // Add another small delay before actually starting to listen
            android.os.Handler(mainLooper).postDelayed({
                isListening.value = true
            }, 500L)
        }, estimatedSpeakTime)
    }

    private fun startListening() {
        if (!hasAudioPermission) {
            Log.w("AfoBot", "Cannot start listening - no audio permission")
            return
        }

        Log.d("AfoBot", "Initializing Vosk offline speech recognition...")

        // Load model from assets in background thread
        Thread {
            try {
                // Unpack model from assets
                StorageService.unpack(this, "model-en-us", "model",
                    { model ->
                        this.model = model
                        Log.d("AfoBot", "✓ Vosk model loaded successfully")

                        // Create recognizer
                        val recognizer = Recognizer(model, 16000.0f)

                        // Create speech service
                        speechService = SpeechService(recognizer, 16000.0f)

                        speechService?.startListening(object : VoskRecognitionListener {
                            override fun onPartialResult(hypothesis: String?) {
                                hypothesis?.let {
                                    try {
                                        val json = JSONObject(it)
                                        val partial = json.optString("partial", "")
                                        if (partial.isNotEmpty()) {
                                            Log.v("AfoBot", "Partial: $partial")
                                        }
                                    } catch (e: Exception) {
                                        Log.e("AfoBot", "Error parsing partial result", e)
                                    }
                                }
                            }

                            override fun onResult(hypothesis: String?) {
                                hypothesis?.let {
                                    try {
                                        val json = JSONObject(it)
                                        val text = json.optString("text", "").trim()

                                        if (text.isNotEmpty() && text.length >= 2) {
                                            runOnUiThread {
                                                isListening.value = false
                                                Log.d("AfoBot", "✓ Recognized: '$text' (${text.length} chars)")

                                                // Check for directional commands
                                                val lowerText = text.lowercase()
                                                when {
                                                    lowerText.contains("left") -> {
                                                        sendMotorCommand("DEVICE_MOTOR_STEP_LEFT")
                                                        speakTextAndRestartListening("Moving left")
                                                    }
                                                    lowerText.contains("right") -> {
                                                        sendMotorCommand("DEVICE_MOTOR_STEP_RIGHT")
                                                        speakTextAndRestartListening("Moving right")
                                                    }
                                                    lowerText.contains("up") -> {
                                                        sendMotorCommand("CAMERA_MOTOR_STEP_UP")
                                                        speakTextAndRestartListening("Looking up")
                                                    }
                                                    lowerText.contains("down") -> {
                                                        sendMotorCommand("CAMERA_MOTOR_STEP_DOWN")
                                                        speakTextAndRestartListening("Looking down")
                                                    }
                                                    else -> {
                                                        // Capture image and send to server
                                                        // Server will respond and we'll speak that response
                                                        captureImageAndSendToServer(text)
                                                    }
                                                }
                                            }
                                        }
                                    } catch (e: Exception) {
                                        Log.e("AfoBot", "Error parsing result", e)
                                    }
                                }
                            }

                            override fun onFinalResult(hypothesis: String?) {
                                Log.d("AfoBot", "Final result: $hypothesis")
                            }

                            override fun onError(exception: Exception?) {
                                Log.e("AfoBot", "Speech recognition error", exception)
                                runOnUiThread {
                                    isListening.value = false
                                }
                            }

                            override fun onTimeout() {
                                Log.d("AfoBot", "Recognition timeout - continuing to listen")
                            }
                        })

                        runOnUiThread {
                            isListening.value = true
                            Log.d("AfoBot", "✓ Ready for speech - listening now! (Vosk offline)")
                        }
                    },
                    { exception ->
                        Log.e("AfoBot", "Failed to load Vosk model", exception)
                    }
                )
            } catch (e: Exception) {
                Log.e("AfoBot", "Error initializing Vosk", e)
            }
        }.start()
    }

    private fun speakText(text: String) {
        Log.d("AfoBot", "Speaking: '$text'")
        textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, null)
    }

    private fun sendMotorCommand(command: String, repeatCount: Int = 5) {
        try {
            val intent = Intent("com.qnap.action.$command")
            // Send the command multiple times for bigger movement
            repeat(repeatCount) {
                sendBroadcast(intent)
                Thread.sleep(100) // Small delay between commands
            }
            Log.d("AfoBot", "Sent motor command: $command (x$repeatCount)")
        } catch (e: Exception) {
            Log.e("AfoBot", "Failed to send motor command: $command", e)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        speechService?.stop()
        speechService?.shutdown()
        cameraExecutor.shutdown()
    }
}

@Composable
private fun RobotFaceScreen(
    modifier: Modifier = Modifier,
    isListening: Boolean = false,
    isSpeaking: Boolean = false
) {
    // Random eye movement animation
    var targetLeftEyeX by remember { mutableFloatStateOf(0f) }
    var targetLeftEyeY by remember { mutableFloatStateOf(0f) }
    var targetRightEyeX by remember { mutableFloatStateOf(0f) }
    var targetRightEyeY by remember { mutableFloatStateOf(0f) }

    val leftEyeX by animateFloatAsState(
        targetValue = targetLeftEyeX,
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "leftEyeX"
    )
    val leftEyeY by animateFloatAsState(
        targetValue = targetLeftEyeY,
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "leftEyeY"
    )
    val rightEyeX by animateFloatAsState(
        targetValue = targetRightEyeX,
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "rightEyeX"
    )
    val rightEyeY by animateFloatAsState(
        targetValue = targetRightEyeY,
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "rightEyeY"
    )

    // Randomly move eyes every 2-4 seconds
    LaunchedEffect(Unit) {
        while (true) {
            val randomDelay = Random.nextLong(2000, 4000)
            delay(randomDelay)

            // Generate random eye positions (within a limited range)
            val moveRange = 30f
            targetLeftEyeX = Random.nextFloat() * moveRange * 2 - moveRange
            targetLeftEyeY = Random.nextFloat() * moveRange * 2 - moveRange
            targetRightEyeX = Random.nextFloat() * moveRange * 2 - moveRange
            targetRightEyeY = Random.nextFloat() * moveRange * 2 - moveRange
        }
    }

    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val eyeRadius = 100f
            val eyePupilRadius = 40f
            val eyeSpacing = 250f

            val centerY = size.height / 2

            // Left eye
            val leftEyeCenterX = size.width / 2 - eyeSpacing / 2

            // Draw left eye white
            drawCircle(
                color = Color.White,
                radius = eyeRadius,
                center = Offset(leftEyeCenterX, centerY)
            )

            // Draw left pupil
            drawCircle(
                color = Color.Black,
                radius = eyePupilRadius,
                center = Offset(leftEyeCenterX + leftEyeX, centerY + leftEyeY)
            )

            // Right eye
            val rightEyeCenterX = size.width / 2 + eyeSpacing / 2

            // Draw right eye white
            drawCircle(
                color = Color.White,
                radius = eyeRadius,
                center = Offset(rightEyeCenterX, centerY)
            )

            // Draw right pupil
            drawCircle(
                color = Color.Black,
                radius = eyePupilRadius,
                center = Offset(rightEyeCenterX + rightEyeX, centerY + rightEyeY)
            )
        }

        // Status indicator at bottom
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when {
                isSpeaking -> {
                    Text(
                        text = "Speaking...",
                        color = Color(0xFF4CAF50),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                isListening -> {
                    Text(
                        text = "Listening...",
                        color = Color(0xFF2196F3),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewRobotFaceScreen() {
    MaterialTheme { RobotFaceScreen() }
}