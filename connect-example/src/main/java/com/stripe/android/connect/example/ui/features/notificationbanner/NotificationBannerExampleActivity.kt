package com.stripe.android.connect.example.ui.features.notificationbanner

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.transition.ChangeBounds
import android.transition.TransitionManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import com.stripe.android.connect.EmbeddedComponentManager
import com.stripe.android.connect.NotificationBannerListener
import com.stripe.android.connect.PrivatePreviewConnectSDK
import com.stripe.android.connect.example.R
import com.stripe.android.connect.example.data.AccountRequirementsResponse
import com.stripe.android.connect.example.data.EmbeddedComponentService
import com.stripe.android.connect.example.data.SettingsService
import com.stripe.android.connect.example.ui.appearance.AppearanceInfo
import com.stripe.android.connect.example.ui.common.BasicExampleComponentActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * A sample home screen with the notification banner above the app's own content, which is placeholder data.
 * The screen takes its colors and corner radius from the selected appearance, so the banner blends in.
 * Debug details under the banner tell testers what it should show for the account.
 */
@AndroidEntryPoint
@OptIn(PrivatePreviewConnectSDK::class)
@Suppress("MagicNumber")
class NotificationBannerExampleActivity : BasicExampleComponentActivity() {
    override val titleRes: Int = R.string.notification_banner_home

    @Inject
    lateinit var settingsService: SettingsService

    @Inject
    lateinit var embeddedComponentService: EmbeddedComponentService

    override fun createComponentView(context: Context, embeddedComponentManager: EmbeddedComponentManager): View {
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val padding = context.dp(16)
            setPadding(padding, padding, padding, context.dp(24))
        }
        val placeholder = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val debugPanel = BannerDebugPanel(context)
        val placeholderDivider = PlaceholderDivider(context)
        lateinit var banner: View
        banner = embeddedComponentManager.createNotificationBannerView(
            context = context,
            listener = object : NotificationBannerListener {
                override fun onContentHeightChange(height: Float) {
                    debugPanel.bannerHeightDp = height
                    val transition = ChangeBounds().setDuration(BANNER_ANIMATION_MILLIS)
                    TransitionManager.beginDelayedTransition(content, transition)
                    banner.animate().alpha(if (height > 0) 1f else 0f).setDuration(BANNER_ANIMATION_MILLIS)
                    // No gap while the banner has nothing to show
                    debugPanel.view.updateLayoutParams<LinearLayout.LayoutParams> {
                        topMargin = if (height > 0) context.dp(16) else 0
                    }
                }

                override fun onNotificationsChange(total: Int, actionRequired: Int) {
                    debugPanel.setNotifications(total = total, actionRequired = actionRequired)
                }

                override fun onLoadError(error: Throwable) {
                    banner.isVisible = false
                    Toast.makeText(context, R.string.notification_banner_load_error, Toast.LENGTH_LONG).show()
                }
            },
            cacheKey = "NotificationBannerExampleActivity",
        )
        // Fades in as it expands
        banner.alpha = 0f
        content.addView(banner, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.addView(debugPanel.view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.addView(
            placeholderDivider.view,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(16) },
        )
        content.addView(
            placeholder,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(16) },
        )
        val scrollView = ScrollView(context).apply { addView(content, MATCH_PARENT, WRAP_CONTENT) }

        lifecycleScope.launch {
            settingsService.getAppearanceIdFlow().collect { appearanceId ->
                val style = SampleScreenStyle.from(appearanceId ?: AppearanceInfo.AppearanceId.Default, context)
                scrollView.setBackgroundColor(style.background)
                debugPanel.setColors(text = style.text, secondaryText = style.secondaryText)
                placeholderDivider.color = style.secondaryText
                placeholder.removeAllViews()
                PlaceholderContent(context, style).addTo(placeholder)
            }
        }
        lifecycleScope.launch {
            val account = settingsService.getSelectedMerchant() ?: return@launch
            debugPanel.requirements = runCatching { embeddedComponentService.getAccountRequirements(account) }
        }
        return scrollView
    }

    private companion object {
        const val BANNER_ANIMATION_MILLIS = 300L
    }
}

/** Tells testers what the banner should show for the account, and how tall it is. Tap to expand. */
@Suppress("MagicNumber")
private class BannerDebugPanel(private val context: Context) {
    private val title = label("Debug info", bold = true)
    private val summary = label("Loading…").apply {
        gravity = Gravity.END
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val chevron = label("▾")
    private val expectedRow = Row("Expected banner")
    private val requirementsRow = Row("Requirements")
    private val disabledRow = Row("Disabled").apply { view.isVisible = false }
    private val heightRow = Row("Banner height")
    private val notificationsRow = Row("Notifications").apply { value = "Not reported yet" }
    private val details = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isVisible = false
        listOf(expectedRow, requirementsRow, disabledRow, notificationsRow, heightRow).forEach { row ->
            addView(
                row.view,
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(8) },
            )
        }
    }
    private var isExpanded = false

    val view: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val padding = context.dp(12)
        setPadding(padding, padding, padding, padding)
        background = GradientDrawable().apply {
            cornerRadius = context.dp(10).toFloat()
            setColor(0x1FFFCC00)
            setStroke(context.dp(1), 0x73FFCC00)
        }
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label("🐞"))
            addView(title, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(6) })
            addView(summary, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dp(12) })
            addView(
                chevron,
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(6) },
            )
            contentDescription = "Debug info"
            setOnClickListener { toggle() }
        }
        addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(details, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(2) })
    }

    var requirements: Result<AccountRequirementsResponse>? = null
        set(value) {
            field = value
            val requirements = value?.getOrNull()
            val expected = when {
                value == null -> "Loading…"
                requirements == null -> "Unknown"
                else -> requirements.expectedBanner
            }
            summary.text = expected
            expectedRow.value = expected
            requirementsRow.value = when {
                value == null -> "Loading…"
                requirements == null -> "Couldn't load (${value.exceptionOrNull()?.message})"
                else ->
                    "${requirements.currentlyDue.size} due · ${requirements.pastDue.size} past due · " +
                        "${requirements.pendingVerification.size} pending"
            }
            disabledRow.value = requirements?.disabledReason.orEmpty()
            disabledRow.view.isVisible = requirements?.disabledReason != null
        }

    var bannerHeightDp: Float = 0f
        set(value) {
            field = value
            heightRow.value = "${value.roundToInt()} dp"
        }

    init {
        requirements = null
        bannerHeightDp = 0f
    }

    /** The counts the banner reports through its listener. */
    fun setNotifications(total: Int, actionRequired: Int) {
        notificationsRow.value = "$total total · $actionRequired action required"
    }

    fun setColors(text: Int, secondaryText: Int) {
        title.setTextColor(secondaryText)
        summary.setTextColor(secondaryText)
        chevron.setTextColor(secondaryText)
        listOf(expectedRow, requirementsRow, disabledRow, notificationsRow, heightRow).forEach {
            it.setColors(text, secondaryText)
        }
    }

    private fun toggle() {
        isExpanded = !isExpanded
        TransitionManager.beginDelayedTransition(view.parent as? android.view.ViewGroup ?: view)
        details.isVisible = isExpanded
        summary.alpha = if (isExpanded) 0f else 1f
        chevron.rotation = if (isExpanded) 180f else 0f
    }

    private fun label(text: String, bold: Boolean = false): TextView {
        return TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }
    }

    /** A title on the start side and its value on the end side. */
    private inner class Row(titleText: String) {
        private val title = label(titleText)
        private val valueLabel = label("").apply { gravity = Gravity.END }

        val view: LinearLayout = LinearLayout(context).apply {
            addView(title)
            addView(valueLabel, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dp(12) })
        }

        var value: String
            get() = valueLabel.text.toString()
            set(value) {
                valueLabel.text = value
            }

        fun setColors(text: Int, secondaryText: Int) {
            title.setTextColor(secondaryText)
            valueLabel.setTextColor(text)
        }
    }
}

/** A dashed line with a caption, where the placeholder app content starts. */
@Suppress("MagicNumber")
private class PlaceholderDivider(context: Context) {
    private val caption = TextView(context).apply {
        text = "Placeholder app content below"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
    }
    private val leadingLine = DashedLine(context)
    private val trailingLine = DashedLine(context)

    val view: LinearLayout = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(leadingLine, LinearLayout.LayoutParams(0, context.dp(1), 1f))
        addView(
            caption,
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                marginStart = context.dp(8)
                marginEnd = context.dp(8)
            },
        )
        addView(trailingLine, LinearLayout.LayoutParams(0, context.dp(1), 1f))
    }

    var color: Int = 0
        set(value) {
            field = value
            caption.setTextColor(value)
            leadingLine.color = value
            trailingLine.color = value
        }
}

/** A dashed horizontal line. */
@Suppress("MagicNumber")
private class DashedLine(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(1).toFloat()
        pathEffect = DashPathEffect(floatArrayOf(context.dp(4).toFloat(), context.dp(4).toFloat()), 0f)
    }

    var color: Int
        get() = paint.color
        set(value) {
            paint.color = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawLine(0f, height / 2f, width.toFloat(), height / 2f, paint)
    }
}

@Suppress("MagicNumber")
private class PlaceholderContent(private val context: Context, private val style: SampleScreenStyle) {
    private data class Activity(val title: String, val detail: String, val amount: String)

    fun addTo(container: LinearLayout) {
        container.addView(balanceCard(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        container.addView(
            label("Recent activity", TEXT_SIZE_HEADLINE, bold = true),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                topMargin = context.dp(24)
                bottomMargin = context.dp(8)
            },
        )
        container.addView(activityCard(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun balanceCard(): View {
        return card(verticalPadding = 16).apply {
            addView(label("Available balance", TEXT_SIZE_CAPTION, color = style.secondaryText))
            addView(label("$12,480.55", TEXT_SIZE_BALANCE, bold = true))
            addView(label("Next payout of $3,210.00 on Dec 2", TEXT_SIZE_CAPTION, color = style.secondaryText))
        }
    }

    private fun activityCard(): View {
        return card(verticalPadding = 4).apply {
            ACTIVITIES.forEachIndexed { index, activity ->
                if (index > 0) {
                    addView(
                        View(context).apply { setBackgroundColor(style.border) },
                        LinearLayout.LayoutParams(MATCH_PARENT, 1),
                    )
                }
                addView(activityRow(activity))
            }
        }
    }

    private fun activityRow(activity: Activity): View {
        val text = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(activity.title, TEXT_SIZE_BODY))
            addView(label(activity.detail, TEXT_SIZE_CAPTION, color = style.secondaryText))
        }
        return LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, context.dp(12), 0, context.dp(12))
            addView(text, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(label(activity.amount, TEXT_SIZE_BODY, bold = true))
        }
    }

    private fun card(verticalPadding: Int): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(16), context.dp(verticalPadding), context.dp(16), context.dp(verticalPadding))
            background = GradientDrawable().apply {
                cornerRadius = context.dp(style.cornerRadiusDp).toFloat()
                setStroke(context.dp(1), style.border)
            }
        }
    }

    private fun label(text: String, sizeSp: Float, bold: Boolean = false, color: Int = style.text): TextView {
        return TextView(context).apply {
            this.text = text
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }
    }

    private companion object {
        const val TEXT_SIZE_CAPTION = 13f
        const val TEXT_SIZE_BODY = 16f
        const val TEXT_SIZE_HEADLINE = 17f
        const val TEXT_SIZE_BALANCE = 32f

        val ACTIVITIES = listOf(
            Activity("Jordan Lee", "Payment · Today, 9:41 AM", "+$84.00"),
            Activity("Bank account ••6789", "Payout · Yesterday", "−$3,000.00"),
            Activity("Sam Park", "Payment · Yesterday", "+$126.50"),
            Activity("Alex Kim", "Refund · Nov 20", "−$24.50"),
            Activity("Riley Chen", "Payment · Nov 19", "+$310.00"),
        )
    }
}

private fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
