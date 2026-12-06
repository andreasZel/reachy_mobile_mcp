package io.github.andreaszel.reachymobile.mood

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector

// BlazeFace short range, the detector training/crop_faces.py uses
class MediaPipeFaceCropper(private val context: Context) : FaceCropper {
    private val detector: FaceDetector by lazy {
        val options = FaceDetector.FaceDetectorOptions.builder().setBaseOptions(BaseOptions.builder().setModelAssetPath(DETECTOR_ASSET).build()).setRunningMode(RunningMode.IMAGE).setMinDetectionConfidence(CropRule.MIN_SCORE).build()
        FaceDetector.createFromOptions(context, options)
    }

    override fun crop(jpeg: ByteArray): FaceCrop? {
        val image = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }) ?: throw IllegalArgumentException("Not a decodable image")
        try {
            val best = detector.detect(BitmapImageBuilder(image).build()).detections().maxByOrNull { it.categories().firstOrNull()?.score() ?: 0f } ?: return null
            val box = best.boundingBox()
            val rect = CropRule.square(box.left.toDouble(), box.top.toDouble(), box.width().toDouble(), box.height().toDouble(), image.width, image.height)
            if (rect.width <= 0 || rect.height <= 0) return null
            val face = Bitmap.createBitmap(image, rect.left, rect.top, rect.width, rect.height)
            val scaled = face.scale(CropRule.SIZE, CropRule.SIZE)
            val pixels = IntArray(CropRule.SIZE * CropRule.SIZE)
            scaled.getPixels(pixels, 0, CropRule.SIZE, 0, 0, CropRule.SIZE, CropRule.SIZE)
            if (scaled !== face) scaled.recycle()
            if (face !== image) face.recycle()
            return FaceCrop(pixels, best.categories().firstOrNull()?.score() ?: 0f)
        } finally {
            image.recycle()
        }
    }

    companion object {
        const val DETECTOR_ASSET = "blaze_face_short_range.tflite"
    }
}
