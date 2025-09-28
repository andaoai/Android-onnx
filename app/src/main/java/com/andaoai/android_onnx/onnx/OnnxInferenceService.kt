package com.andaoai.android_onnx.onnx

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OnnxInferenceService(private val context: Context) {
    private val modelManager = OnnxModelManager(context)
    private var isServiceReady = false

    companion object {
        private const val TAG = "OnnxInferenceService"
        private const val DEFAULT_MODEL = "model.onnx"
    }

    suspend fun initialize(modelPath: String = DEFAULT_MODEL): Boolean = withContext(Dispatchers.IO) {
        try {
            val success = modelManager.loadModel(modelPath)
            isServiceReady = success
            Log.i(TAG, "Inference service initialized: $success")
            
            success
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize inference service", e)
            isServiceReady = false
            false
        }
    }

    suspend fun runTextClassification(text: String): Pair<String, Float>? = withContext(Dispatchers.Default) {
        if (!isServiceReady) {
            Log.e(TAG, "Service not ready")
            return@withContext null
        }

        try {
            val features = extractTextFeatures(text)
            val result = modelManager.runInference(features)

            result?.let { predictions ->
                val maxIndex = predictions.indices.maxByOrNull { predictions[it] } ?: -1
                val confidence = predictions[maxIndex]
                val label = getClassLabel(maxIndex)

                Pair(label, confidence)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Text classification failed", e)
            null
        }
    }

    suspend fun runSentimentAnalysis(text: String): Triple<String, Float, FloatArray>? = withContext(Dispatchers.Default) {
        if (!isServiceReady) {
            Log.e(TAG, "Service not ready")
            return@withContext null
        }

        try {
            val features = extractTextFeatures(text)
            val result = modelManager.runInference(features)

            result?.let { predictions ->
                val positiveIndex = 1
                val negativeIndex = 0

                val positiveScore = predictions[positiveIndex]
                val negativeScore = predictions[negativeIndex]
                val sentiment = if (positiveScore > negativeScore) "Positive" else "Negative"
                val confidence = maxOf(positiveScore, negativeScore)

                Triple(sentiment, confidence, predictions)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Sentiment analysis failed", e)
            null
        }
    }

    suspend fun runImageClassification(pixelData: FloatArray): Triple<String, Float, Int>? = withContext(Dispatchers.Default) {
        if (!isServiceReady) {
            Log.e(TAG, "Service not ready")
            return@withContext null
        }

        try {
            val inputShape = modelManager.getModelInputShape()
            val expectedSize = inputShape?.reduce { a, b -> a * b }?.toInt() ?: 0

            if (pixelData.size != expectedSize) {
                Log.e(TAG, "Input size mismatch. Expected: $expectedSize, Got: ${pixelData.size}")
                return@withContext null
            }

            val result = modelManager.runInference(pixelData)

            result?.let { predictions ->
                val maxIndex = predictions.indices.maxByOrNull { predictions[it] } ?: -1
                val confidence = predictions[maxIndex]
                val className = getImageClassName(maxIndex)

                Triple(className, confidence, maxIndex)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Image classification failed", e)
            null
        }
    }

    suspend fun runNumericPrediction(inputData: FloatArray): FloatArray? = withContext(Dispatchers.Default) {
        if (!isServiceReady) {
            Log.e(TAG, "Service not ready")
            return@withContext null
        }

        try {
            modelManager.runInference(inputData)
        } catch (e: Exception) {
            Log.e(TAG, "Numeric prediction failed", e)
            null
        }
    }

    suspend fun runBatchPrediction(batchData: Array<FloatArray>): Array<FloatArray>? = withContext(Dispatchers.Default) {
        if (!isServiceReady) {
            Log.e(TAG, "Service not ready")
            return@withContext null
        }

        try {
            val result = modelManager.runInference(batchData)
            result?.let { output ->
                val inputShape = modelManager.getModelInputShape()
                val batchSize = inputShape?.get(0)?.toInt() ?: batchData.size
                val outputSize = output.size / batchSize

                Array(batchSize) { i ->
                    output.sliceArray(i * outputSize until (i + 1) * outputSize)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Batch prediction failed", e)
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
                    modelType = detectModelType(inputShape)
                )
            } else {
                ModelInfo(isLoaded = false, inputShape = longArrayOf(), modelType = "Unknown")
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
            Log.i(TAG, "Inference service cleaned up")
        } catch (e: Exception) {
            Log.e(TAG, "Error during cleanup", e)
        }
    }

    private fun extractTextFeatures(text: String): FloatArray {
        val words = text.lowercase().split(Regex("\\s+"))
        val vocabSize = 1000
        val features = FloatArray(vocabSize) { 0f }

        words.forEach { word ->
            val hash = word.hashCode()
            val index = Math.abs(hash) % vocabSize
            features[index] = 1f
        }

        return features
    }

    private fun getClassLabel(index: Int): String {
        val labels = listOf("Class 0", "Class 1", "Class 2", "Class 3", "Class 4")
        return labels.getOrNull(index) ?: "Unknown Class $index"
    }

    private fun getImageClassName(index: Int): String {
        val classes = listOf(
            "Airplane", "Automobile", "Bird", "Cat", "Deer",
            "Dog", "Frog", "Horse", "Ship", "Truck"
        )
        return classes.getOrNull(index) ?: "Unknown Class $index"
    }

    private fun detectModelType(inputShape: LongArray?): String {
        return when {
            inputShape == null -> "Unknown"
            inputShape.size == 1 -> "Text/Sequential"
            inputShape.size == 2 && inputShape[1] == 784L -> "Image (MNIST)"
            inputShape.size == 3 && inputShape[1] in 224L..299L -> "Image (CNN)"
            inputShape.size == 4 -> "Image (Batch)"
            else -> "Generic"
        }
    }

    data class ModelInfo(
        val isLoaded: Boolean,
        val inputShape: LongArray,
        val modelType: String
    )
}