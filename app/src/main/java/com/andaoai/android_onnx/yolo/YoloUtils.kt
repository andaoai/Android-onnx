package com.andaoai.android_onnx.yolo

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import kotlin.math.*

data class BoundingBox(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val confidence: Float,
    val classId: Int,
    val className: String
)

data class YoloDetection(
    val boundingBox: BoundingBox,
    val confidence: Float,
    val classId: Int,
    val className: String
)

object YoloUtils {

    // COCO class names (80 classes)
    private val COCO_CLASSES = listOf(
        "person", "bicycle", "car", "motorcycle", "airplane", "bus", "train", "truck", "boat", "traffic light",
        "fire hydrant", "stop sign", "parking meter", "bench", "bird", "cat", "dog", "horse", "sheep", "cow",
        "elephant", "bear", "zebra", "giraffe", "backpack", "umbrella", "handbag", "tie", "suitcase", "frisbee",
        "skis", "snowboard", "sports ball", "kite", "baseball bat", "baseball glove", "skateboard", "surfboard",
        "tennis racket", "bottle", "wine glass", "cup", "fork", "knife", "spoon", "bowl", "banana", "apple",
        "sandwich", "orange", "broccoli", "carrot", "hot dog", "pizza", "donut", "cake", "chair", "couch",
        "potted plant", "bed", "dining table", "toilet", "tv", "laptop", "mouse", "remote", "keyboard", "cell phone",
        "microwave", "oven", "toaster", "sink", "refrigerator", "book", "clock", "vase", "scissors", "teddy bear",
        "hair drier", "toothbrush"
    )

    fun preprocessImage(bitmap: Bitmap, targetSize: Int = 640): FloatArray {
        val scaledBitmap = Bitmap.createScaledBitmap(bitmap, targetSize, targetSize, true)
        val width = scaledBitmap.width
        val height = scaledBitmap.height

        val floatArray = FloatArray(3 * width * height)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val pixel = scaledBitmap.getPixel(x, y)
                val r = Color.red(pixel) / 255.0f
                val g = Color.green(pixel) / 255.0f
                val b = Color.blue(pixel) / 255.0f

                val index = y * width + x
                floatArray[index] = r
                floatArray[index + width * height] = g
                floatArray[index + 2 * width * height] = b
            }
        }

        scaledBitmap.recycle()
        return floatArray
    }

    fun parseYoloOutput(output: Array<FloatArray>, confidenceThreshold: Float = 0.25f,
                        iouThreshold: Float = 0.45f): List<YoloDetection> {
        val detections = mutableListOf<YoloDetection>()

        output.forEach { detection ->
            if (detection.size >= 85) {  // 4 bbox + 1 confidence + 80 classes
                val confidence = detection[4]
                if (confidence > confidenceThreshold) {
                    val classScores = detection.sliceArray(5 until 85)
                    val maxClassScore = classScores.maxOrNull() ?: 0f
                    val classId = classScores.indexOfFirst { it == maxClassScore }

                    if (maxClassScore > confidenceThreshold) {
                        val bbox = detection.sliceArray(0 until 4)
                        val className = COCO_CLASSES.getOrNull(classId) ?: "unknown"

                        detections.add(YoloDetection(
                            boundingBox = BoundingBox(
                                x1 = bbox[0] - bbox[2] / 2,  // center_x - width/2
                                y1 = bbox[1] - bbox[3] / 2,  // center_y - height/2
                                x2 = bbox[0] + bbox[2] / 2,  // center_x + width/2
                                y2 = bbox[1] + bbox[3] / 2,  // center_y + height/2
                                confidence = confidence,
                                classId = classId,
                                className = className
                            ),
                            confidence = confidence,
                            classId = classId,
                            className = className
                        ))
                    }
                }
            }
        }

        return applyNms(detections, iouThreshold)
    }

    private fun applyNms(detections: List<YoloDetection>, iouThreshold: Float): List<YoloDetection> {
        val sortedDetections = detections.sortedByDescending { it.confidence }.toMutableList()
        val keptDetections = mutableListOf<YoloDetection>()

        while (sortedDetections.isNotEmpty()) {
            val best = sortedDetections.first()
            keptDetections.add(best)

            val remaining = sortedDetections.drop(1).filter { detection ->
                calculateIoU(best.boundingBox, detection.boundingBox) <= iouThreshold
            }

            sortedDetections.clear()
            sortedDetections.addAll(remaining)
        }

        return keptDetections
    }

    private fun calculateIoU(box1: BoundingBox, box2: BoundingBox): Float {
        val x1 = max(box1.x1, box2.x1)
        val y1 = max(box1.y1, box2.y1)
        val x2 = min(box1.x2, box2.x2)
        val y2 = min(box1.y2, box2.y2)

        val intersectionArea = max(0f, x2 - x1) * max(0f, y2 - y1)
        val box1Area = (box1.x2 - box1.x1) * (box1.y2 - box1.y1)
        val box2Area = (box2.x2 - box2.x1) * (box2.y2 - box2.y1)

        val unionArea = box1Area + box2Area - intersectionArea
        return if (unionArea > 0) intersectionArea / unionArea else 0f
    }

    fun scaleBoundingBoxes(detections: List<YoloDetection>,
                          originalWidth: Int, originalHeight: Int,
                          modelSize: Int = 640): List<YoloDetection> {
        val scaleX = originalWidth.toFloat() / modelSize
        val scaleY = originalHeight.toFloat() / modelSize

        return detections.map { detection ->
            val scaledBox = detection.boundingBox.copy(
                x1 = detection.boundingBox.x1 * scaleX,
                y1 = detection.boundingBox.y1 * scaleY,
                x2 = detection.boundingBox.x2 * scaleX,
                y2 = detection.boundingBox.y2 * scaleY
            )

            detection.copy(boundingBox = scaledBox)
        }
    }

    fun drawDetections(bitmap: Bitmap, detections: List<YoloDetection>): Bitmap {
        val mutableBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = android.graphics.Canvas(mutableBitmap)
        val paint = android.graphics.Paint()
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = 3f

        detections.forEach { detection ->
            // Draw bounding box
            paint.color = getColorForClass(detection.classId)
            canvas.drawRect(
                detection.boundingBox.x1,
                detection.boundingBox.y1,
                detection.boundingBox.x2,
                detection.boundingBox.y2,
                paint
            )

            // Draw label background
            paint.style = android.graphics.Paint.Style.FILL
            paint.color = Color.BLACK
            val labelText = "${detection.className} %.2f".format(detection.confidence)
            paint.textSize = 40f
            val textWidth = paint.measureText(labelText)

            canvas.drawRect(
                detection.boundingBox.x1,
                detection.boundingBox.y1 - 50f,
                detection.boundingBox.x1 + textWidth + 10f,
                detection.boundingBox.y1,
                paint
            )

            // Draw label text
            paint.color = Color.WHITE
            paint.style = android.graphics.Paint.Style.FILL
            canvas.drawText(
                labelText,
                detection.boundingBox.x1 + 5f,
                detection.boundingBox.y1 - 10f,
                paint
            )

            paint.style = android.graphics.Paint.Style.STROKE
        }

        return mutableBitmap
    }

    private fun getColorForClass(classId: Int): Int {
        val colors = listOf(
            Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN,
            Color.MAGENTA, Color.parseColor("#FFA500"), Color.rgb(255, 192, 203),
            Color.parseColor("#800080"), Color.parseColor("#00CED1")
        )
        return colors[classId % colors.size]
    }
}