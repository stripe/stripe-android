package com.stripe.android.identity.camera

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.camera.view.PreviewView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.google.android.material.R as MaterialR
import com.stripe.android.camera.framework.Analyzer
import com.stripe.android.camera.framework.AnalyzerLoopErrorListener
import com.stripe.android.camera.framework.AnalyzerPool
import com.stripe.android.camera.framework.ProcessBoundAnalyzerLoop
import com.stripe.android.camera.framework.StatefulResultHandler
import com.stripe.android.camera.scanui.CameraView
import com.stripe.android.camera.scanui.util.asRect
import com.stripe.android.identity.IdentityVerificationSheetContract
import com.stripe.android.identity.R
import com.stripe.android.identity.analytics.IdentityAnalyticsRequestFactory
import com.stripe.android.identity.analytics.ModelPerformanceTracker
import com.stripe.android.identity.ml.AnalyzerInput
import com.stripe.android.identity.ml.AnalyzerOutput
import com.stripe.android.identity.ml.IDDetectorAnalyzer
import com.stripe.android.identity.networking.IdentityRepository
import com.stripe.android.identity.states.IDDetectorTransitioner
import com.stripe.android.identity.states.IdentityScanState
import com.stripe.android.identity.states.LaplacianBlurDetector
import com.stripe.android.testing.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.lang.reflect.Proxy
import java.net.URL
import java.util.Locale
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Measures document scanning on the device it runs on: time to camera preview, scan speed and peak
 * memory. It opens the camera and runs the ID detector loop the way the document scan screen does,
 * then logs the results under the [TAG] logcat tag.
 *
 * Compare numbers only between runs on the same device: emulators and debuggable builds are slower
 * than release builds on phones.
 */
@RunWith(AndroidJUnit4::class)
internal class DocumentScanBenchmarkTest {

    @get:Rule
    val cameraPermissionRule: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.CAMERA)

    @Test
    fun documentScan(): Unit = runBlocking {
        // It needs network access and a camera, so it runs by hand only.
        Assume.assumeFalse(BuildConfig.IS_RUNNING_IN_CI)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val analyticsRequestFactory = analyticsRequestFactory(context, scope = this)
        val laplacianBlurDetector = LaplacianBlurDetector(context, analyticsRequestFactory)
        val analyzerFactory = IDDetectorAnalyzer.Factory(
            modelFile = downloadIdDetector(context),
            idDetectorMinScore = ID_DETECTOR_MIN_SCORE,
            modelPerformanceTracker = ModelPerformanceTracker(analyticsRequestFactory),
            laplacianBlurDetector = laplacianBlurDetector,
            identityAnalyticsRequestFactory = analyticsRequestFactory,
        )

        val previewStreamingAt = CompletableDeferred<Long>()
        val firstResultAt = CompletableDeferred<Long>()
        val failure = CompletableDeferred<Unit>()
        val frames = mutableListOf<Frame>()
        val fail: (Throwable?) -> Unit = { error ->
            val exception = error ?: IllegalStateException("The camera failed")
            previewStreamingAt.completeExceptionally(exception)
            firstResultAt.completeExceptionally(exception)
            failure.completeExceptionally(exception)
        }
        val scanJob = SupervisorJob()
        val scanScope = CoroutineScope(Dispatchers.Main + scanJob)
        val rssBeforeCameraKb = procStatusKb("VmRSS")
        var cameraStartedAt = 0L

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            // Mirrors DocumentScanScreen and IdentityScanViewModel.startScan.
            scenario.onActivity { activity ->
                // Camera errors show an AppCompat dialog, which needs an AppCompat theme.
                activity.setTheme(MaterialR.style.Theme_MaterialComponents_DayNight_NoActionBar)
                val cameraView = CameraView(
                    activity,
                    CameraView.ViewFinderType.ID,
                    R.drawable.stripe_viewfinder_border_initial
                )
                activity.setContentView(cameraView)
                cameraStartedAt = SystemClock.elapsedRealtimeNanos()
                val cameraManager = DocumentScanCameraManager(activity, fail)
                cameraManager.onCameraViewUpdate(cameraView)
                val cameraAdapter = cameraManager.requireCameraAdapter()
                cameraAdapter.bindToLifecycle(activity)
                cameraManager.toggleInitial()
                val viewFinder = cameraView.viewFinderWindowView.asRect()
                scanScope.launch {
                    val pool = AnalyzerPool.of(analyzerFactory)
                    ProcessBoundAnalyzerLoop(
                        analyzerPool = pool.copy(analyzers = pool.analyzers.map { TimedAnalyzer(it, frames) }),
                        resultHandler = ResultHandler(firstResultAt),
                        analyzerLoopErrorListener = LoopErrorListener(fail),
                    ).subscribeTo(cameraAdapter.getImageStream().map { AnalyzerInput(it, viewFinder) }, scanScope)
                }
                // bindToLifecycle adds the PreviewView in a post, so this post runs after it.
                cameraView.previewFrame.post {
                    (cameraView.previewFrame.getChildAt(0) as PreviewView).previewStreamState
                        .observe(activity) { state ->
                            if (state == PreviewView.StreamState.STREAMING) {
                                previewStreamingAt.complete(SystemClock.elapsedRealtimeNanos())
                            }
                        }
                }
            }

            val previewAt = withTimeout(CAMERA_TIMEOUT) { previewStreamingAt.await() }
            val scanStart = withTimeout(CAMERA_TIMEOUT) { firstResultAt.await() }
            val gcCountBefore = runtimeStat("art.gc.gc-count")
            val gcTimeBefore = runtimeStat("art.gc.gc-time")
            // A camera or analyzer failure ends the scan early and fails the test.
            withTimeoutOrNull(SCAN_DURATION) { failure.await() }
            val scanEnd = SystemClock.elapsedRealtimeNanos()
            val gcCount = runtimeStat("art.gc.gc-count") - gcCountBefore
            val gcTimeMs = runtimeStat("art.gc.gc-time") - gcTimeBefore
            // Joins the analyzers before the blur detector releases RenderScript.
            scanJob.cancelAndJoin()
            laplacianBlurDetector.destroy()

            val analyzeMs = synchronized(frames) {
                frames.filter { it.endNanos in scanStart..scanEnd }.map { it.durationNanos / NANOS_PER_MS }
            }.sorted()
            check(analyzeMs.isNotEmpty()) { "No frame was analyzed while scanning" }

            val previewMs = (previewAt - cameraStartedAt) / NANOS_PER_MS
            val firstFrameMs = (scanStart - cameraStartedAt) / NANOS_PER_MS
            val framesPerSecond = analyzeMs.size / SCAN_DURATION.inWholeSeconds.toDouble()
            val medianMs = analyzeMs.percentile(0.5)
            val p90Ms = analyzeMs.percentile(0.9)
            val peakRssMb = procStatusKb("VmHWM") / KB_PER_MB
            Log.i(
                TAG,
                """
                |Document scan on ${Build.MANUFACTURER} ${Build.MODEL}, API ${Build.VERSION.SDK_INT}
                |time to camera preview: ${previewMs.format()} ms
                |time to first scanned frame: ${firstFrameMs.format()} ms
                |scan speed: ${framesPerSecond.format()} frames/s
                |frame analysis: median ${medianMs.format()} ms, p90 ${p90Ms.format()} ms
                |peak memory (RSS): $peakRssMb MB, ${rssBeforeCameraKb / KB_PER_MB} MB before the camera opened
                |garbage collections while scanning: $gcCount, taking $gcTimeMs ms
                """.trimMargin()
            )
        }
    }

    private class TimedAnalyzer(
        private val analyzer: Analyzer<AnalyzerInput, IdentityScanState, AnalyzerOutput>,
        private val frames: MutableList<Frame>,
    ) : Analyzer<AnalyzerInput, IdentityScanState, AnalyzerOutput> {
        override suspend fun analyze(data: AnalyzerInput, state: IdentityScanState): AnalyzerOutput {
            val startNanos = SystemClock.elapsedRealtimeNanos()
            return analyzer.analyze(data, state).also {
                val endNanos = SystemClock.elapsedRealtimeNanos()
                synchronized(frames) { frames += Frame(endNanos, endNanos - startNanos) }
            }
        }
    }

    private class ResultHandler(
        private val firstResultAt: CompletableDeferred<Long>,
    ) : StatefulResultHandler<AnalyzerInput, IdentityScanState, AnalyzerOutput, Boolean>(
        IdentityScanState.Initial(
            type = IdentityScanState.ScanType.DOC_FRONT,
            transitioner = IDDetectorTransitioner(timeout = 1.minutes),
        )
    ) {
        override suspend fun onResult(result: AnalyzerOutput, data: AnalyzerInput): Boolean {
            firstResultAt.complete(SystemClock.elapsedRealtimeNanos())
            return false
        }
    }

    private class LoopErrorListener(private val fail: (Throwable?) -> Unit) : AnalyzerLoopErrorListener {
        override fun onAnalyzerFailure(t: Throwable): Boolean {
            fail(t)
            return true
        }

        override fun onResultFailure(t: Throwable): Boolean {
            fail(t)
            return true
        }
    }

    private data class Frame(val endNanos: Long, val durationNanos: Long)

    private companion object {
        const val TAG = "IdentityScanBenchmark"

        const val ID_DETECTOR_URL = "https://b.stripecdn.com/gelato-statics-srv/assets/" +
            "d137be6ecc86477800ea4ef82154174092dc4c16/assets/id_detectors/tflite/2022-08-19/model.tflite"
        const val ID_DETECTOR_MIN_SCORE = 0.7f

        val CAMERA_TIMEOUT = 30.seconds
        val SCAN_DURATION = 10.seconds
        const val NANOS_PER_MS = 1_000_000.0
        const val KB_PER_MB = 1024

        fun downloadIdDetector(context: Context) = File(context.cacheDir, "id_detector.tflite").apply {
            URL(ID_DETECTOR_URL).openStream().use { input -> outputStream().use { input.copyTo(it) } }
        }

        fun analyticsRequestFactory(context: Context, scope: CoroutineScope) = IdentityAnalyticsRequestFactory(
            context = context,
            args = IdentityVerificationSheetContract.Args(
                verificationSessionId = "vs_benchmark",
                ephemeralKeySecret = "ek_benchmark",
                brandLogo = Uri.EMPTY,
                brandColor = null,
                biometricConsent = null,
                primaryButtonStyle = null,
                secondaryButtonStyle = null,
                injectorKey = "benchmark",
                presentTime = 0L,
            ),
            // Analytics are only sent on errors, which fail the benchmark anyway.
            identityRepository = Proxy.newProxyInstance(
                IdentityRepository::class.java.classLoader,
                arrayOf(IdentityRepository::class.java),
            ) { _, method, _ ->
                error("The benchmark sends no Identity requests, but ${method.name} was called")
            } as IdentityRepository,
            scope = scope,
        )

        fun List<Double>.percentile(fraction: Double) = this[((size - 1) * fraction).toInt()]

        fun Double.format() = "%.1f".format(Locale.ROOT, this)

        fun runtimeStat(name: String) = Debug.getRuntimeStat(name).toLong()

        // VmHWM is the kernel's high-water mark of resident memory, so no sampling is needed.
        fun procStatusKb(field: String) = File("/proc/self/status").readLines()
            .first { it.startsWith("$field:") }
            .filter(Char::isDigit)
            .toInt()
    }
}
