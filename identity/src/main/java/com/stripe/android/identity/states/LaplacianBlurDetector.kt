package com.stripe.android.identity.states

import android.content.Context
import android.graphics.Bitmap
import android.renderscript.Allocation
import android.renderscript.Element
import android.renderscript.RenderScript
import android.renderscript.ScriptIntrinsicBlur
import android.renderscript.ScriptIntrinsicColorMatrix
import android.renderscript.ScriptIntrinsicConvolve3x3
import android.renderscript.Type
import android.util.Log
import com.stripe.android.identity.analytics.IdentityAnalyticsRequestFactory
import javax.inject.Inject

/**
 * Detector to determine if an image is blurry based on variance of the laplacian method.
 */
internal class LaplacianBlurDetector @Inject constructor(
    context: Context,
    private val identityAnalyticsRequestFactory: IdentityAnalyticsRequestFactory
) {

    private val renderScriptDelegate = lazy {
        RenderScript.create(context)
    }
    private val renderScript by renderScriptDelegate

    // Analyzers run in parallel, so each calculation takes a workspace of its own and returns it.
    private val workspaces = ArrayDeque<Workspace>()
    private var destroyed = false

    /**
     * Release the underlying [RenderScript] context. No-op if a blur score was never calculated.
     */
    fun destroy() {
        synchronized(workspaces) {
            destroyed = true
            workspaces.forEach(Workspace::destroy)
            workspaces.clear()
        }
        if (renderScriptDelegate.isInitialized()) {
            renderScript.destroy()
        }
    }

    /**
     * Calculate the blur score of an image with laplacian method, return DEFAULT_SCORE if
     * error occurs.
     *
     * @param sourceBitmap original image bitmap
     *
     * @return The most luminous greyscale color value from 0x00 to 0xFF, scaled from 0 to 1.
     *         The higher the value, the more prominent the laplacian edge, the less blurry.
     */
    fun calculateBlurOutput(sourceBitmap: Bitmap): Float {
        var workspace: Workspace? = null
        try {
            workspace = takeWorkspace(sourceBitmap.width, sourceBitmap.height)
            return workspace.mostLuminousEdge(sourceBitmap).toFloat() / COLOR_MAX
        } catch (e: Exception) {
            Log.e(TAG, "Failed to calculate blur score. $e")
            identityAnalyticsRequestFactory.genericError(
                throwable = e,
                overrideMessage = "Failed to calculate blur score"
            )
            return DEFAULT_SCORE
        } finally {
            workspace?.let(::returnWorkspace)
        }
    }

    private fun takeWorkspace(width: Int, height: Int): Workspace {
        val workspace = synchronized(workspaces) { workspaces.removeFirstOrNull() }
        if (workspace != null && workspace.width == width && workspace.height == height) {
            return workspace
        }
        workspace?.destroy()
        return Workspace(renderScript, width, height)
    }

    private fun returnWorkspace(workspace: Workspace) {
        synchronized(workspaces) {
            if (destroyed) {
                workspace.destroy()
            } else {
                workspaces.addLast(workspace)
            }
        }
    }

    /**
     * The RenderScript objects and buffers for images of one size.
     */
    private class Workspace(renderScript: RenderScript, val width: Int, val height: Int) {
        private val type = Type.createXY(renderScript, Element.RGBA_8888(renderScript), width, height)
        private val first = Allocation.createTyped(renderScript, type)
        private val second = Allocation.createTyped(renderScript, type)
        private val blur = ScriptIntrinsicBlur.create(renderScript, Element.RGBA_8888(renderScript)).apply {
            setRadius(1f)
        }
        private val greyscale = ScriptIntrinsicColorMatrix.create(renderScript).apply {
            setGreyscale()
        }
        private val laplacian = ScriptIntrinsicConvolve3x3.create(renderScript, Element.U8_4(renderScript)).apply {
            setCoefficients(CLASSIC_MATRIX)
        }
        private val pixels = ByteArray(width * height * BYTES_PER_PIXEL)

        /**
         * Returns the most luminous pixel, from 0x00 to 0xFF, of the edges detected in [bitmap].
         */
        fun mostLuminousEdge(bitmap: Bitmap): Int {
            first.copyFrom(bitmap)

            // First apply a soft blur to smoothen out visual artifacts
            blur.setInput(first)
            blur.forEach(second)

            // Greyscale so we only need to detect pixel luminosity
            greyscale.forEach(second, first)

            // Run edge detection with a laplacian 3x3 convolution
            laplacian.setInput(first)
            laplacian.forEach(second)
            second.copyTo(pixels)

            // Every color channel holds the same greyscale value, so read the red one.
            var maxIntensity = 0
            for (index in pixels.indices step BYTES_PER_PIXEL) {
                maxIntensity = maxOf(maxIntensity, pixels[index].toInt() and COLOR_MAX)
            }
            return maxIntensity
        }

        fun destroy() {
            listOf(blur, greyscale, laplacian, first, second, type).forEach {
                runCatching { it.destroy() }
            }
        }
    }

    companion object {
        private const val TAG = "LaplacianBlurDetector"
        private val CLASSIC_MATRIX = floatArrayOf(
            -1.0f,
            -1.0f,
            -1.0f,
            -1.0f,
            8.0f,
            -1.0f,
            -1.0f,
            -1.0f,
            -1.0f
        )

        private const val DEFAULT_SCORE = 1.0f
        private const val COLOR_MAX = 0xFF
        private const val BYTES_PER_PIXEL = 4
    }
}
