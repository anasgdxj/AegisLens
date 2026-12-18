package com.example.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector

/**
 * Local COCO person detector. Frames are processed in memory and never uploaded.
 */
class PersonDetectionEngine(context: Context) : AutoCloseable {
    private val detector: ObjectDetector

    init {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath(MODEL_ASSET)
            .build()
        val options = ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.IMAGE)
            .setScoreThreshold(MIN_CONFIDENCE)
            .setMaxResults(MAX_RESULTS)
            .setCategoryAllowlist(listOf(PERSON_LABEL))
            .build()
        detector = ObjectDetector.createFromOptions(context, options)
    }

    fun detectPeople(bitmap: Bitmap): List<RectF> {
        val mpImage = BitmapImageBuilder(bitmap).build()
        return try {
            detector.detect(mpImage).detections().mapNotNull { detection ->
                val isPerson = detection.categories().any { category ->
                    category.categoryName().equals(PERSON_LABEL, ignoreCase = true)
                }
                if (isPerson) RectF(detection.boundingBox()) else null
            }
        } finally {
            mpImage.close()
        }
    }

    override fun close() {
        detector.close()
    }

    companion object {
        const val MODEL_ASSET = "efficientdet_lite0_int8.tflite"
        private const val PERSON_LABEL = "person"
        private const val MIN_CONFIDENCE = 0.35f
        private const val MAX_RESULTS = 40
    }
}
