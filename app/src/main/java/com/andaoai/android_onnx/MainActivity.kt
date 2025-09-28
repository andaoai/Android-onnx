package com.andaoai.android_onnx

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.andaoai.android_onnx.camera.CameraCapture
import com.andaoai.android_onnx.camera.requestCameraPermission
import com.andaoai.android_onnx.camera.imageProxyToBitmap
import com.andaoai.android_onnx.yolo.YoloDetectionService
import com.andaoai.android_onnx.yolo.YoloDetection
import com.andaoai.android_onnx.ui.theme.AndroidonnxTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var yoloService: YoloDetectionService

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        // Handle permission result
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        yoloService = YoloDetectionService(this)

        // Request camera permission
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        setContent {
            AndroidonnxTheme {
                YoloCameraDemoScreen(yoloService)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        yoloService.cleanup()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YoloCameraDemoScreen(yoloService: YoloDetectionService) {
    var modelStatus by remember { mutableStateOf("Not initialized") }
    var isProcessing by remember { mutableStateOf(false) }
    var hasCameraPermission by remember { mutableStateOf(false) }
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var resultBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var detections by remember { mutableStateOf<List<YoloDetection>>(emptyList()) }
    var performanceInfo by remember { mutableStateOf<String?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var showCamera by remember { mutableStateOf(false) }
    var currentImageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    val context = LocalContext.current
    val activity = context as? ComponentActivity

    LaunchedEffect(Unit) {
        hasCameraPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasCameraPermission) {
            cameraError = "Camera permission not granted"
        }

        activity?.lifecycleScope?.launch {
            isProcessing = true
            modelStatus = "Initializing YOLO model..."
            try {
                val success = yoloService.initialize("yolov5n.onnx")
                modelStatus = if (success) {
                    val modelInfo = yoloService.getModelInfo()
                    "YOLOv5n loaded: ${modelInfo?.inputSize}x${modelInfo?.inputSize}"
                } else {
                    "Failed to load YOLOv5n model"
                }
            } catch (e: Exception) {
                modelStatus = "Error: ${e.message}"
            }
            isProcessing = false
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("YOLOv5 Camera Demo") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Model Status Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Model Status",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = modelStatus,
                        color = if (modelStatus.contains("loaded"))
                            MaterialTheme.colorScheme.primary
                        else
                            MaterialTheme.colorScheme.error
                    )
                    if (isProcessing) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                    }
                }
            }

            // Camera Control Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Camera Control",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                showCamera = true
                                cameraError = null
                            },
                            enabled = !isProcessing && hasCameraPermission,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Open Camera")
                        }

                        Button(
                            onClick = {
                                activity?.lifecycleScope?.launch {
                                    capturedBitmap?.let { bitmap ->
                                        isProcessing = true
                                        try {
                                            val result = yoloService.detectObjects(bitmap)
                                            result?.let { detectionResult ->
                                                resultBitmap = detectionResult.resultBitmap
                                                detections = detectionResult.detections
                                                performanceInfo = buildPerformanceInfo(detectionResult)
                                            }
                                        } catch (e: Exception) {
                                            cameraError = "Detection failed: ${e.message}"
                                        }
                                        isProcessing = false
                                    }
                                }
                            },
                            enabled = !isProcessing && capturedBitmap != null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Run Detection")
                        }
                    }
                }
            }

            // Camera Error
            cameraError?.let { error ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            // Camera Preview
            if (showCamera && hasCameraPermission) {
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Camera Preview",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                        ) {
                            CameraCapture(
                                onImageCaptured = { bitmap ->
                                    capturedBitmap = bitmap
                                    resultBitmap = null
                                    detections = emptyList()
                                    performanceInfo = null
                                    showCamera = false
                                },
                                onCameraError = { error ->
                                    cameraError = error
                                    showCamera = false
                                },
                                onCaptureReady = { capture ->
                                    currentImageCapture = capture
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Button(
                            onClick = {
                                currentImageCapture?.let { capture ->
                                    val executor = Executors.newSingleThreadExecutor()

                                    capture.takePicture(
                                        executor,
                                        object : ImageCapture.OnImageCapturedCallback() {
                                            override fun onCaptureSuccess(image: ImageProxy) {
                                                try {
                                                    val bitmap = imageProxyToBitmap(image)
                                                    capturedBitmap = bitmap
                                                    resultBitmap = null
                                                    detections = emptyList()
                                                    performanceInfo = null
                                                    // Don't hide camera immediately, wait a bit
                                                    activity?.lifecycleScope?.launch {
                                                        delay(500)
                                                        showCamera = false
                                                    }
                                                } catch (e: Exception) {
                                                    cameraError = "Failed to process image: ${e.message}"
                                                } finally {
                                                    image.close()
                                                    executor.shutdown()
                                                }
                                            }

                                            override fun onError(exception: ImageCaptureException) {
                                                cameraError = "Failed to capture image: ${exception.message}"
                                                executor.shutdown()
                                            }
                                        }
                                    )
                                }
                            },
                            enabled = !isProcessing && currentImageCapture != null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Capture Photo")
                        }
                    }
                }
            }

            // Captured Image
            capturedBitmap?.let { bitmap ->
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Captured Image",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        androidx.compose.foundation.Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Captured image",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            contentScale = ContentScale.Fit
                        )
                    }
                }
            }

            // Detection Result
            resultBitmap?.let { bitmap ->
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Detection Result",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        androidx.compose.foundation.Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Detection result",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            contentScale = ContentScale.Fit
                        )
                    }
                }
            }

            // Detection Info
            if (detections.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Detected Objects (${detections.size})",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        detections.forEach { detection ->
                            Text(
                                text = "${detection.className}: %.2f%%".format(detection.confidence * 100),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            // Performance Info
            performanceInfo?.let { info ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Text(
                        text = info,
                        modifier = Modifier.padding(16.dp),
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

private fun buildPerformanceInfo(result: YoloDetectionService.YoloDetectionResult): String {
    return """
        Performance:
        Preprocess: ${result.preprocessTimeMs}ms
        Inference: ${result.inferenceTimeMs}ms
        Postprocess: ${result.postprocessTimeMs}ms
        Total: ${result.totalTimeMs}ms
        Objects: ${result.detections.size}
    """.trimIndent()
}

@Preview(showBackground = true)
@Composable
fun YoloCameraDemoPreview() {
    AndroidonnxTheme {
        // Note: This preview is for layout only - service won't actually work
        Text("YOLO Camera Demo Preview")
    }
}