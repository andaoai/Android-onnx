package com.andaoai.android_onnx.onnx

import ai.onnxruntime.*
import android.content.Context
import android.util.Log
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.FloatBuffer

class OnnxModelManager(private val context: Context) {
    private var ortEnv: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var isModelLoaded = false

    companion object {
        private const val TAG = "OnnxModelManager"
        private const val MODEL_FILE = "model.onnx"
    }

    init {
        initializeOrt()
    }

    private fun initializeOrt() {
        try {
            ortEnv = OrtEnvironment.getEnvironment()
            Log.d(TAG, "ONNX Runtime environment initialized")
        } catch (e: OrtException) {
            Log.e(TAG, "Failed to initialize ONNX Runtime", e)
        }
    }

    fun loadModel(modelPath: String = MODEL_FILE): Boolean {
        return try {
            val modelInputStream = context.assets.open(modelPath)
            val modelBytes = modelInputStream.readBytes()

            val sessionOptions = OrtSession.SessionOptions()
            sessionOptions.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)

            session = ortEnv?.createSession(modelBytes, sessionOptions)
            isModelLoaded = true

            Log.d(TAG, "Model loaded successfully")
            printModelInfo()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load model", e)
            isModelLoaded = false
            false
        }
    }

    private fun printModelInfo() {
        try {
            session?.let { session ->
                Log.d(TAG, "Model Input Info:")
                session.inputInfo.values.forEach { inputInfo ->
                    val tensorInfo = inputInfo.info as TensorInfo
                    Log.d(TAG, "  Input: ${inputInfo.name}, Shape: ${tensorInfo.shape.joinToString()}, Type: ${tensorInfo.type}")
                }

                Log.d(TAG, "Model Output Info:")
                session.outputInfo.values.forEach { outputInfo ->
                    val tensorInfo = outputInfo.info as TensorInfo
                    Log.d(TAG, "  Output: ${outputInfo.name}, Shape: ${tensorInfo.shape.joinToString()}, Type: ${tensorInfo.type}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get model info", e)
        }
    }

    fun runInference(inputData: FloatArray): FloatArray? {
        if (!isModelLoaded || session == null) {
            Log.e(TAG, "Model not loaded")
            return null
        }

        return try {
            val inputName = session?.inputInfo?.keys?.firstOrNull()
            if (inputName == null) {
                Log.e(TAG, "No input names found")
                return null
            }

            val inputBuffer = FloatBuffer.wrap(inputData)
            val inputTensor = OnnxTensor.createTensor(ortEnv, inputBuffer, longArrayOf(inputData.size.toLong()))

            val inputs = mapOf(inputName to inputTensor)
            val outputs = session?.run(inputs)

            inputTensor.close()

            val outputTensor = outputs?.get(0) as? OnnxTensor
            val outputBuffer = outputTensor?.floatBuffer
            val result = outputBuffer?.array()?.clone()

            outputTensor?.close()
            outputs?.close()

            result
        } catch (e: Exception) {
            Log.e(TAG, "Inference failed", e)
            null
        }
    }

    fun runInference(inputData: Array<FloatArray>): FloatArray? {
        if (!isModelLoaded || session == null) {
            Log.e(TAG, "Model not loaded")
            return null
        }

        return try {
            val inputName = session?.inputInfo?.keys?.firstOrNull()
            if (inputName == null) {
                Log.e(TAG, "No input names found")
                return null
            }

            val shape = longArrayOf(inputData.size.toLong(), inputData[0].size.toLong())
            val flatArray = inputData.flatMap { it.asList() }.toFloatArray()
            val inputBuffer = FloatBuffer.wrap(flatArray)
            val inputTensor = OnnxTensor.createTensor(ortEnv, inputBuffer, shape)

            val inputs = mapOf(inputName to inputTensor)
            val outputs = session?.run(inputs)

            inputTensor.close()

            val outputTensor = outputs?.get(0) as? OnnxTensor
            val outputBuffer = outputTensor?.floatBuffer
            val result = outputBuffer?.array()?.clone()

            outputTensor?.close()
            outputs?.close()

            result
        } catch (e: Exception) {
            Log.e(TAG, "Inference failed", e)
            null
        }
    }

    fun getModelInputShape(): LongArray? {
        return try {
            session?.let { session ->
                val inputInfo = session.inputInfo.values.firstOrNull()
                val tensorInfo = inputInfo?.info as? TensorInfo
                tensorInfo?.shape
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get input shape", e)
            null
        }
    }

    fun runYoloInference(inputData: FloatArray): Array<FloatArray>? {
        if (!isModelLoaded || session == null) {
            Log.e(TAG, "Model not loaded")
            return null
        }

        return try {
            val inputName = session?.inputInfo?.keys?.firstOrNull()
            if (inputName == null) {
                Log.e(TAG, "No input names found")
                return null
            }

            val inputBuffer = FloatBuffer.wrap(inputData)
            val inputTensor = OnnxTensor.createTensor(ortEnv, inputBuffer, longArrayOf(1, 3, 640, 640))

            val inputs = mapOf(inputName to inputTensor)
            val outputs = session?.run(inputs)

            inputTensor.close()

            val outputTensor = outputs?.get(0) as? OnnxTensor
            val outputBuffer = outputTensor?.floatBuffer
            val result = outputBuffer?.array()?.clone()

            outputTensor?.close()
            outputs?.close()

            result?.let { flatArray ->
                val numDetections = flatArray.size / (5 + 80)  // YOLOv5: 4 bbox + 1 confidence + 80 classes
                Array(numDetections) { index ->
                    val start = index * (5 + 80)
                    flatArray.sliceArray(start until start + (5 + 80))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "YOLO inference failed", e)
            null
        }
    }

    fun isModelReady(): Boolean = isModelLoaded

    fun close() {
        try {
            session?.close()
            ortEnv?.close()
            isModelLoaded = false
            Log.d(TAG, "ONNX Runtime resources released")
        } catch (e: OrtException) {
            Log.e(TAG, "Error closing ONNX Runtime resources", e)
        }
    }
}