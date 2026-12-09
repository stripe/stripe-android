package com.stripe.android.identity.ml

import android.graphics.Bitmap
import android.graphics.Color
import com.stripe.android.camera.framework.Analyzer
import com.stripe.android.camera.framework.AnalyzerFactory
import com.stripe.android.camera.framework.image.cropCenter
import com.stripe.android.camera.framework.image.size
import com.stripe.android.camera.framework.util.maxAspectRatioInSize
import com.stripe.android.identity.analytics.IdentityAnalyticsRequestFactory
import com.stripe.android.identity.analytics.ModelPerformanceTracker
import com.stripe.android.identity.states.IdentityScanState
import com.stripe.android.identity.states.LaplacianBlurDetector
import com.stripe.android.identity.utils.roundToMaxDecimals
import com.stripe.android.mlcore.base.InterpreterOptionsWrapper
import com.stripe.android.mlcore.base.InterpreterWrapper
import com.stripe.android.mlcore.impl.InterpreterWrapperImpl
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Analyzer to run IDDetector.
 */
internal class IDDetectorAnalyzer(
    modelFile: File,
    private val idDetectorMinScore: Float,
    private val modelPerformanceTracker: ModelPerformanceTracker,
    private val laplacianBlurDetector: LaplacianBlurDetector,
    private val identityAnalyticsRequestFactory: IdentityAnalyticsRequestFactory,
) :
    Analyzer<AnalyzerInput, IdentityScanState, AnalyzerOutput> {

    private val interpreterApi: InterpreterWrapper = InterpreterWrapperImpl(
        modelFile,
        InterpreterOptionsWrapper.Builder().build()
    )

    // Reused for every frame: an analyzer analyzes one frame at a time.
    private val modelInputPixels = IntArray(INPUT_WIDTH * INPUT_HEIGHT)
    private val modelInputValues = FloatArray(INPUT_WIDTH * INPUT_HEIGHT * INPUT_CHANNELS)
    private val modelInput = ByteBuffer.allocateDirect(modelInputValues.size * Float.SIZE_BYTES)
        .order(ByteOrder.nativeOrder())
    private val modelInputFloats = modelInput.asFloatBuffer()

    override suspend fun analyze(
        data: AnalyzerInput,
        state: IdentityScanState
    ): AnalyzerOutput {
        val preprocessStat = modelPerformanceTracker.trackPreprocess()
        val croppedImage = data.cameraPreviewImage.image.cropCenter(
            maxAspectRatioInSize(
                data.cameraPreviewImage.image.size(),
                1f
            )
        )
        loadModelInput(croppedImage)
        preprocessStat.trackResult()

        val inferenceStat = modelPerformanceTracker.trackInference()
        // inference - input: (1, 224, 224, 3), output: (392, 4), (392, 4)
        val boundingBoxes = Array(OUTPUT_SIZE) { FloatArray(OUTPUT_BOUNDING_BOX_TENSOR_SIZE) }
        val categories = Array(OUTPUT_SIZE) { FloatArray(OUTPUT_CATEGORY_TENSOR_SIZE) }
        interpreterApi.runForMultipleInputsOutputs(
            arrayOf(modelInput),
            mapOf(
                OUTPUT_BOUNDING_BOX_TENSOR_INDEX to boundingBoxes,
                OUTPUT_CATEGORY_TENSOR_INDEX to categories
            )
        )
        inferenceStat.trackResult()

        // To get more results, run nonMaxSuppressionMultiClass on the categories.
        // Fut for IDDetector, we just need to find the highest score and return it's
        // corresponding box.
        var bestIndex = 0
        var bestScore = Float.MIN_VALUE
        var bestCategoryIndex = INDEX_INVALID

        // Find the best score in the output 2d array of (392, 4),
        // return its index within range [0, 392) on 1d as bestIndex.
        for (currentOutputIndex in 0 until OUTPUT_SIZE) {
            val currentScores = categories[currentOutputIndex]
            val currentBestCategoryIndex = currentScores.indices.maxBy {
                currentScores[it]
            }
            val currentBestScore = currentScores[currentBestCategoryIndex]
            if (bestScore < currentBestScore && currentBestScore > idDetectorMinScore) {
                bestScore = currentBestScore
                bestIndex = currentOutputIndex
                bestCategoryIndex = currentBestCategoryIndex
            }
        }
        val bestCategory = INDEX_CATEGORY_MAP[bestCategoryIndex] ?: Category.INVALID
        val bestBoundingBox = boundingBoxes[bestIndex]

        val categoriesMapping = LIST_OF_INDICES.map {
            categories[bestIndex][it].roundToMaxDecimals(2)
        }

        return buildOutput(
            bestBoundingBox,
            bestCategory,
            bestScore,
            categoriesMapping,
            blurScoreThenRecycle(croppedImage, data.cameraPreviewImage.image)
        )
    }

    private fun loadModelInput(image: Bitmap) {
        toModelInputValues(image, modelInputPixels, modelInputValues)
        modelInputFloats.rewind()
        modelInputFloats.put(modelInputValues)
    }

    /**
     * Nothing keeps the crop after its blur score, so free its pixels now instead of at the next
     * garbage collection.
     */
    private fun blurScoreThenRecycle(croppedImage: Bitmap, frame: Bitmap): Float =
        laplacianBlurDetector.calculateBlurOutput(croppedImage).also {
            if (croppedImage !== frame) {
                croppedImage.recycle()
            }
        }

    private fun buildOutput(
        bestBoundingBox: FloatArray,
        bestCategory: Category,
        bestScore: Float,
        categoriesMapping: List<Float>,
        blurScore: Float
    ) =
        IDDetectorOutput(
            BoundingBox(
                bestBoundingBox[0],
                bestBoundingBox[1],
                bestBoundingBox[2],
                bestBoundingBox[3]
            ),
            bestCategory,
            bestScore,
            categoriesMapping,
            blurScore
        )

    internal class Factory(
        private val modelFile: File,
        private val idDetectorMinScore: Float,
        private val modelPerformanceTracker: ModelPerformanceTracker,
        private val laplacianBlurDetector: LaplacianBlurDetector,
        private val identityAnalyticsRequestFactory: IdentityAnalyticsRequestFactory,
    ) : AnalyzerFactory<
        AnalyzerInput,
        IdentityScanState,
        AnalyzerOutput,
        Analyzer<AnalyzerInput, IdentityScanState, AnalyzerOutput>
        > {
        override suspend fun newInstance(): Analyzer<AnalyzerInput, IdentityScanState, AnalyzerOutput> {
            return IDDetectorAnalyzer(
                modelFile,
                idDetectorMinScore,
                modelPerformanceTracker,
                laplacianBlurDetector,
                identityAnalyticsRequestFactory,
            )
        }
    }

    internal companion object {
        const val OUTPUT_SIZE = 392

        const val INPUT_WIDTH = 224
        const val INPUT_HEIGHT = 224
        const val INPUT_CHANNELS = 3

        // (0, 1)
        const val NORMALIZE_MEAN = 0f
        const val NORMALIZE_STD = 255f
        const val OUTPUT_BOUNDING_BOX_TENSOR_INDEX = 0
        const val OUTPUT_CATEGORY_TENSOR_INDEX = 1
        const val OUTPUT_BOUNDING_BOX_TENSOR_SIZE = 4
        const val INDEX_PASSPORT = 0
        const val INDEX_ID_FRONT = 1
        const val INDEX_ID_BACK = 2
        const val INDEX_INVALID = 3
        val LIST_OF_INDICES = listOf(
            INDEX_PASSPORT,
            INDEX_ID_FRONT,
            INDEX_ID_BACK,
            INDEX_INVALID
        )
        val OUTPUT_CATEGORY_TENSOR_SIZE = Category.entries.size - 1 // no NO_ID
        val INDEX_CATEGORY_MAP = mapOf(
            INDEX_PASSPORT to Category.PASSPORT,
            INDEX_ID_FRONT to Category.ID_FRONT,
            INDEX_ID_BACK to Category.ID_BACK,
            INDEX_INVALID to Category.INVALID
        )
        val TAG: String = IDDetectorAnalyzer::class.java.simpleName

        const val MODEL_NAME = "id_detector_v2"

        /**
         * Resize [image] to the model's input size and write it into [values] as normalized RGB,
         * the same values as LiteRT's ResizeOp and NormalizeOp, using [pixels] as scratch space.
         */
        fun toModelInputValues(image: Bitmap, pixels: IntArray, values: FloatArray) {
            val resized = Bitmap.createScaledBitmap(image, INPUT_WIDTH, INPUT_HEIGHT, true)
            resized.getPixels(pixels, 0, INPUT_WIDTH, 0, 0, INPUT_WIDTH, INPUT_HEIGHT)
            if (resized !== image) {
                resized.recycle()
            }
            pixels.forEachIndexed { index, pixel ->
                values[index * INPUT_CHANNELS] = (Color.red(pixel) - NORMALIZE_MEAN) / NORMALIZE_STD
                values[index * INPUT_CHANNELS + 1] = (Color.green(pixel) - NORMALIZE_MEAN) / NORMALIZE_STD
                values[index * INPUT_CHANNELS + 2] = (Color.blue(pixel) - NORMALIZE_MEAN) / NORMALIZE_STD
            }
        }
    }
}
