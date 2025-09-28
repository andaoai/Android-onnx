package com.andaoai.android_onnx.yolo

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.andaoai.android_onnx.onnx.OnnxModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class YoloDetectionService(private val context: Context) {
    private val modelManager = OnnxModelManager(context)
    private var isServiceReady = false

    companion object {
        private const val TAG = "YoloDetectionService"
        private const val MODEL_FILE = "yolov5n.onnx"
        private const val CONFIDENCE_THRESHOLD = 0.25f
        private const val IOU_THRESHOLD = 0.45f
        private const val MODEL_SIZE = 640
    }

    suspend fun initialize(modelPath: String = MODEL_FILE): Boolean = withContext(Dispatchers.IO) {
        try {
            val success = modelManager.loadModel(modelPath)
            isServiceReady = success
            Log.i(TAG, "YOLO detection service initialized: $success")
            success
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize YOLO detection service", e)
            isServiceReady = false
            false
        }
    }

    suspend fun detectObjects(bitmap: Bitmap): YoloDetectionResult? = withContext(Dispatchers.Default) {
        if (!isServiceReady) {
            Log.e(TAG, "Service not ready")
            return@withContext null
        }

        try {
            // Preprocess image
            val preprocessStartTime = System.currentTimeMillis()
            val inputArray = YoloUtils.preprocessImage(bitmap, MODEL_SIZE)
            val preprocessTime = System.currentTimeMillis() - preprocessStartTime

            // Run inference
            val inferenceStartTime = System.currentTimeMillis()
            val rawOutput = modelManager.runYoloInference(inputArray)
            val inferenceTime = System.currentTimeMillis() - inferenceStartTime

            if (rawOutput == null) {
                Log.e(TAG, "Inference returned null")
                return@withContext null
            }

            // Parse output
            val parseStartTime = System.currentTimeMillis()
            val detections = YoloUtils.parseYoloOutput(rawOutput, CONFIDENCE_THRESHOLD, IOU_THRESHOLD)
            val scaledDetections = YoloUtils.scaleBoundingBoxes(detections, bitmap.width, bitmap.height, MODEL_SIZE)
            val parseTime = System.currentTimeMillis() - parseStartTime

            // Draw detections on bitmap
            val drawStartTime = System.currentTimeMillis()
            val resultBitmap = YoloUtils.drawDetections(bitmap, scaledDetections)
            val drawTime = System.currentTimeMillis() - drawStartTime

            YoloDetectionResult(
                resultBitmap = resultBitmap,
                detections = scaledDetections,
                preprocessTimeMs = preprocessTime,
                inferenceTimeMs = inferenceTime,
                postprocessTimeMs = parseTime + drawTime,
                totalTimeMs = System.currentTimeMillis() - preprocessStartTime,
                inputSize = MODEL_SIZE
            ).also {
                Log.d(TAG, "Detection completed in ${it.totalTimeMs}ms (${scaledDetections.size} objects)")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Object detection failed", e)
            null
        }
    }

    suspend fun detectObjectsWithBenchmark(bitmap: Bitmap, benchmarkRuns: Int = 10): YoloBenchmarkResult? =
        withContext(Dispatchers.Default) {
            if (!isServiceReady) {
                Log.e(TAG, "Service not ready")
                return@withContext null
            }

            try {
                val inferenceTimes = mutableListOf<Long>()
                val preprocessTimes = mutableListOf<Long>()
                val postprocessTimes = mutableListOf<Long>()

                // Warm-up run
                detectObjects(bitmap)

                // Benchmark runs
                repeat(benchmarkRuns) {
                    val startTime = System.currentTimeMillis()

                    val preprocessStart = System.currentTimeMillis()
                    val inputArray = YoloUtils.preprocessImage(bitmap, MODEL_SIZE)
                    val preprocessTime = System.currentTimeMillis() - preprocessStart

                    val inferenceStart = System.currentTimeMillis()
                    val rawOutput = modelManager.runYoloInference(inputArray)
                    val inferenceTime = System.currentTimeMillis() - inferenceStart

                    if (rawOutput != null) {
                        val postprocessStart = System.currentTimeMillis()
                        val detections = YoloUtils.parseYoloOutput(rawOutput, CONFIDENCE_THRESHOLD, IOU_THRESHOLD)
                        val scaledDetections = YoloUtils.scaleBoundingBoxes(detections, bitmap.width, bitmap.height, MODEL_SIZE)
                        YoloUtils.drawDetections(bitmap, scaledDetections)
                        val postprocessTime = System.currentTimeMillis() - postprocessStart

                        inferenceTimes.add(inferenceTime)
                        preprocessTimes.add(preprocessTime)
                        postprocessTimes.add(postprocessTime)
                    }

                    val totalTime = System.currentTimeMillis() - startTime
                    Log.d(TAG, "Benchmark run ${it + 1}/$benchmarkRuns: ${totalTime}ms")
                }

                if (inferenceTimes.isNotEmpty()) {
                    YoloBenchmarkResult(
                        avgInferenceTimeMs = inferenceTimes.average(),
                        avgPreprocessTimeMs = preprocessTimes.average(),
                        avgPostprocessTimeMs = postprocessTimes.average(),
                        avgTotalTimeMs = (preprocessTimes.sum() + inferenceTimes.sum() + postprocessTimes.sum()) / benchmarkRuns.toDouble(),
                        minInferenceTimeMs = inferenceTimes.min(),
                        maxInferenceTimeMs = inferenceTimes.max(),
                        benchmarkRuns = benchmarkRuns,
                        inputSize = MODEL_SIZE
                    ).also {
                        Log.i(TAG, "Benchmark completed: avg ${it.avgTotalTimeMs}ms (${it.avgInferenceTimeMs}ms inference)")
                    }
                } else {
                    null
                }
            } catch (e: Exception) {
                Log.e(TAG, "Benchmark failed", e)
                null
            }
        }

    fun getModelInfo(): ModelInfo? {
        return try {
            if (isServiceReady) {
                val inputShape = modelManager.getModelInputShape()
                ModelInfo(
                    isLoaded = true,
                    inputShape = inputShape ?: longArrayOf(),
                    modelType = "YOLOv5 Object Detection",
                    inputSize = MODEL_SIZE
                )
            } else {
                ModelInfo(isLoaded = false, inputShape = longArrayOf(), modelType = "Unknown", inputSize = MODEL_SIZE)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get model info", e)
            null
        }
    }

    fun isServiceReady(): Boolean = isServiceReady

    fun cleanup() {
        try {
            modelManager.close()
            isServiceReady = false
            Log.i(TAG, "YOLO detection service cleaned up")
        } catch (e: Exception) {
            Log.e(TAG, "Error during cleanup", e)
        }
    }

    data class YoloDetectionResult(
        val resultBitmap: Bitmap,
        val detections: List<YoloDetection>,
        val preprocessTimeMs: Long,
        val inferenceTimeMs: Long,
        val postprocessTimeMs: Long,
        val totalTimeMs: Long,
        val inputSize: Int
    )

    data class YoloBenchmarkResult(
        val avgInferenceTimeMs: Double,
        val avgPreprocessTimeMs: Double,
        val avgPostprocessTimeMs: Double,
        val avgTotalTimeMs: Double,
        val minInferenceTimeMs: Long,
        val maxInferenceTimeMs: Long,
        val benchmarkRuns: Int,
        val inputSize: Int
    )

    data class ModelInfo(
        val isLoaded: Boolean,
        val inputShape: LongArray,
        val modelType: String,
        val inputSize: Int
    )
}