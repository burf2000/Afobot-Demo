package co.burf.afobot

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var hasCameraPermission = false

    private val requestCameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            hasCameraPermission = granted
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)


        // Prevent screen from sleeping
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        enableEdgeToEdge()

        hasCameraPermission =
            checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (!hasCameraPermission) requestCameraPermission.launch(Manifest.permission.CAMERA)

        setContent {
            MaterialTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    AfoScreen(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        permissionGranted = hasCameraPermission
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // If permission was granted while we were paused, recompose/bind happens via setContent state
    }
}

@Composable
private fun AfoScreen(
    modifier: Modifier = Modifier,
    permissionGranted: Boolean
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Controller
    val controller = remember {
        LifecycleCameraController(context).apply {
            // Many robots expose the main lens as "front"
            cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
        }
    }

    // Bind when we have permission (and re-bind if recomposed)
    LaunchedEffect(permissionGranted) {
        if (permissionGranted) {
            runCatching { controller.bindToLifecycle(lifecycleOwner) }
        }
    }

    val scope = rememberCoroutineScope()

    fun sendMotion(action: String, stopAction: String) {
        val intent = Intent(action).apply {
            setClassName("com.qnap.afomotion", "com.qnap.afomotion.motion.MotionReceiver")
        }
        val stopIntent = Intent(stopAction).apply {
            setClassName("com.qnap.afomotion", "com.qnap.afomotion.motion.MotionReceiver")
        }
        scope.launch {
            context.sendBroadcast(intent)
            delay(1000)
            context.sendBroadcast(stopIntent)
        }
    }

    Box(modifier = modifier.background(MaterialTheme.colorScheme.background)) {
        // Camera Preview
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PreviewView(ctx).apply {
                    // Use TextureView pipeline for broader device compatibility
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    this.controller = controller
                }
            }
        )

        // D-pad overlay
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Button(
                enabled = permissionGranted,
                onClick = {
                    sendMotion("com.qnap.action.CAMERA_MOTOR_AUTO_UP", "com.qnap.action.CAMERA_STOP_MOTOR")
                }
            ) { Text("Up") }

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    enabled = permissionGranted,
                    onClick = {
                        sendMotion("com.qnap.action.DEVICE_MOTOR_AUTO_LEFT", "com.qnap.action.DEVICE_STOP_MOTOR")
                    }
                ) { Text("Left") }

                Spacer(Modifier.width(16.dp))

                Button(
                    enabled = permissionGranted,
                    onClick = {
                        sendMotion("com.qnap.action.DEVICE_MOTOR_AUTO_RIGHT", "com.qnap.action.DEVICE_STOP_MOTOR")
                    }
                ) { Text("Right") }
            }

            Button(
                enabled = permissionGranted,
                onClick = {
                    sendMotion("com.qnap.action.CAMERA_MOTOR_AUTO_DOWN", "com.qnap.action.CAMERA_STOP_MOTOR")
                }
            ) { Text("Down") }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewAfoScreen() {
    MaterialTheme { AfoScreen(permissionGranted = true) }
}