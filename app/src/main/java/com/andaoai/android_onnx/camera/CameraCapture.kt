package com.andaoai.android_onnx.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@Composable
fun CameraCapture(
    onImageCaptured: (Bitmap) -> Unit,
    modifier: Modifier = Modifier,
    onCameraError: (String) -> Unit = {},
    onCaptureReady: (ImageCapture) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    if (!hasCameraPermission) {
        LaunchedEffect(Unit) {
            onCameraError("Camera permission not granted")
        }
        return
    }

    Box(modifier = modifier) {
        CameraPreview(
            onImageCaptured = onImageCaptured,
            onCameraError = onCameraError,
            onCaptureReady = onCaptureReady,
            lifecycleOwner = lifecycleOwner,
            context = context,
            cameraExecutor = cameraExecutor
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
        }
    }
}

@Composable
private fun CameraPreview(
    onImageCaptured: (Bitmap) -> Unit,
    onCameraError: (String) -> Unit,
    onCaptureReady: (ImageCapture) -> Unit,
    lifecycleOwner: LifecycleOwner,
    context: Context,
    cameraExecutor: ExecutorService
) {
    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    val imageCapture = remember { ImageCapture.Builder().build() }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var isInitialized by remember { mutableStateOf(false) }

    // Notify parent when imageCapture is ready
    LaunchedEffect(imageCapture) {
        onCaptureReady(imageCapture)
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            PreviewView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
        }
    ) { previewView ->
        if (!isInitialized) {
            try {
                cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                try {
                    cameraProvider?.unbindAll()
                    cameraProvider?.bindToLifecycle(
                        lifecycleOwner,
                        cameraSelector,
                        preview,
                        imageCapture
                    )

                    // Set up image analysis for real-time processing
                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()

                    imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                        // This is for real-time analysis if needed
                        imageProxy.close()
                    }

                    cameraProvider?.bindToLifecycle(
                        lifecycleOwner,
                        cameraSelector,
                        preview,
                        imageCapture,
                        imageAnalysis
                    )

                    isInitialized = true
                    Log.d("CameraPreview", "Camera initialized successfully")

                } catch (e: Exception) {
                    Log.e("CameraPreview", "Use case binding failed", e)
                    onCameraError("Failed to start camera: ${e.message}")
                }
            } catch (e: Exception) {
                Log.e("CameraPreview", "Camera provider failed", e)
                onCameraError("Failed to initialize camera: ${e.message}")
            }
        }
    }

    // Add capture button logic outside of AndroidView
    DisposableEffect(Unit) {
        onDispose {
            try {
                cameraProvider?.unbindAll()
                Log.d("CameraPreview", "Camera unbound")
            } catch (e: Exception) {
                Log.e("CameraPreview", "Error unbinding camera", e)
            }
        }
    }
}

private fun captureImage(
    imageCapture: ImageCapture,
    context: Context,
    executor: ExecutorService,
    onImageCaptured: (Bitmap) -> Unit,
    onCameraError: (String) -> Unit
) {
    imageCapture.takePicture(
        executor,
        object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    val bitmap = imageProxyToBitmap(image)
                    onImageCaptured(bitmap)
                } catch (e: Exception) {
                    Log.e("CameraCapture", "Failed to process captured image", e)
                    onCameraError("Failed to process image: ${e.message}")
                } finally {
                    image.close()
                }
            }

            override fun onError(exception: ImageCaptureException) {
                Log.e("CameraCapture", "Image capture failed", exception)
                onCameraError("Failed to capture image: ${exception.message}")
            }
        }
    )
}

fun imageProxyToBitmap(image: ImageProxy): Bitmap {
    val planeProxy = image.planes[0]
    val buffer = planeProxy.buffer
    val bytes = ByteArray(buffer.remaining())
    buffer.get(bytes)

    var bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

    // Rotate bitmap to match device orientation
    val matrix = Matrix()
    when (image.imageInfo.rotationDegrees) {
        90 -> matrix.postRotate(90f)
        180 -> matrix.postRotate(180f)
        270 -> matrix.postRotate(270f)
    }

    bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    return bitmap
}

suspend fun requestCameraPermission(context: Context): Boolean = withContext(Dispatchers.Main) {
    return@withContext ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED
}