package com.hxh.besafe.ui.common

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.hxh.besafe.R
import com.hxh.besafe.data.model.IncidentLevel

/**
 * M3 Filled Card representing one of the 3 tiered alert buttons with a 1.5 s hold progress ring.
 * Includes a TalkBack accessibility custom action (opens confirm dialog).
 */
class LevelActionButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : MaterialCardView(context, attrs, defStyleAttr) {

    private var level: IncidentLevel = IncidentLevel.WARNING
    private var holdAnimator: ValueAnimator? = null
    private var completed = false
    private val holdDurationMs = 1_500L

    var onTriggered: ((IncidentLevel) -> Unit)? = null
    var onHoldCanceled: (() -> Unit)? = null

    private val iconCircle: FrameLayout
    private val iconView: ImageView
    private val ring: CircularProgressIndicator
    private val titleText: TextView
    private val subText: TextView
    private val chevronView: ImageView

    init {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        iconCircle = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        }
        val bgCircle = View(context).apply {
            layoutParams = FrameLayout.LayoutParams(dp(40), dp(40), android.view.Gravity.CENTER)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(ContextCompat.getColor(context, R.color.level_warning_container))
            }
        }
        iconCircle.addView(bgCircle)

        ring = CircularProgressIndicator(context).apply {
            layoutParams = FrameLayout.LayoutParams(dp(44), dp(44), android.view.Gravity.CENTER)
            isIndeterminate = false
            max = 100
            progress = 0
            trackThickness = dp(3)
            indicatorSize = dp(44)
            trackColor = android.graphics.Color.TRANSPARENT
            visibility = View.INVISIBLE
        }
        iconCircle.addView(ring)

        iconView = ImageView(context).apply {
            layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), android.view.Gravity.CENTER)
        }
        iconCircle.addView(iconView)

        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(14)
                marginEnd = dp(8)
            }
        }
        titleText = TextView(context).apply {
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium)
        }
        subText = TextView(context).apply {
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            alpha = 0.90f
        }
        textCol.addView(titleText)
        textCol.addView(subText)

        chevronView = ImageView(context).apply {
            setImageResource(R.drawable.ic_chevron_right)
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
            alpha = 0.85f
        }

        row.addView(iconCircle)
        row.addView(textCol)
        row.addView(chevronView)
        addView(row)

        radius = dp(16).toFloat()
        cardElevation = dp(1).toFloat()
        strokeWidth = 0
        isClickable = true
        isFocusable = true
        minimumHeight = dp(74)
    }

    fun bind(level: IncidentLevel, title: String, subtitle: String, iconRes: Int) {
        this.level = level
        val (bgColor, fgColor, circleBg, circleFg) = when (level) {
            IncidentLevel.WARNING -> arrayOf(
                ContextCompat.getColor(context, R.color.level_warning),
                ContextCompat.getColor(context, R.color.level_on_warning),
                ContextCompat.getColor(context, R.color.level_warning_container),
                ContextCompat.getColor(context, R.color.level_on_warning),
            )
            IncidentLevel.DANGER -> arrayOf(
                ContextCompat.getColor(context, R.color.level_danger),
                ContextCompat.getColor(context, R.color.level_on_danger),
                ContextCompat.getColor(context, R.color.level_danger_container),
                ContextCompat.getColor(context, R.color.level_on_warning),
            )
            IncidentLevel.CATASTROPHE -> arrayOf(
                ContextCompat.getColor(context, R.color.level_catastrophe),
                ContextCompat.getColor(context, R.color.level_on_catastrophe),
                ContextCompat.getColor(context, R.color.level_catastrophe_container),
                ContextCompat.getColor(context, R.color.level_on_warning),
            )
        }
        setCardBackgroundColor(bgColor)
        rippleColor = ColorStateList.valueOf((fgColor and 0x00FFFFFF) or 0x26000000)
        (iconCircle.getChildAt(0).background as? android.graphics.drawable.GradientDrawable)?.setColor(circleBg)
        iconView.setImageResource(iconRes)
        iconView.imageTintList = ColorStateList.valueOf(circleFg)
        ring.setIndicatorColor(fgColor)
        titleText.text = title
        titleText.setTextColor(fgColor)
        subText.text = subtitle
        subText.setTextColor(fgColor)
        chevronView.imageTintList = ColorStateList.valueOf(fgColor)

        contentDescription = "$title. $subtitle"
        ViewCompat.addAccessibilityAction(this, "Send ${level.shortLabel} alert") { _, _ ->
            MaterialAlertDialogBuilder(context)
                .setTitle("Send ${level.shortLabel} alert?")
                .setMessage(level.actionSummary)
                .setPositiveButton("Send alert") { _, _ -> onTriggered?.invoke(level) }
                .setNegativeButton("Cancel", null)
                .show()
            true
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                completed = false
                parent?.requestDisallowInterceptTouchEvent(true)
                animate().scaleX(0.985f).scaleY(0.985f).setDuration(90).start()
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                startHold()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                if (!completed) {
                    cancelHold()
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        onHoldCanceled?.invoke()
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun startHold() {
        holdAnimator?.cancel()
        ring.visibility = View.VISIBLE
        ring.progress = 0
        holdAnimator = ValueAnimator.ofInt(0, 100).apply {
            duration = holdDurationMs
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                ring.progress = anim.animatedValue as Int
                if (anim.animatedFraction >= 1f && !completed) {
                    completed = true
                    ring.visibility = View.INVISIBLE
                    performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    onTriggered?.invoke(level)
                }
            }
            start()
        }
    }

    private fun cancelHold() {
        holdAnimator?.cancel()
        holdAnimator = null
        ring.progress = 0
        ring.visibility = View.INVISIBLE
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}

/**
 * Full-width or compact Material 3 Hold-to-Confirm button (default 3 s for "I am safe").
 */
class HoldToConfirmButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    var holdDurationMs: Long = 3_000L
    var onConfirmed: (() -> Unit)? = null
    var onCanceled: (() -> Unit)? = null

    private val button: MaterialButton
    private val progress: LinearProgressIndicator
    private var animator: ValueAnimator? = null
    private var completed = false

    init {
        button = MaterialButton(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            cornerRadius = (12 * resources.displayMetrics.density).toInt()
            text = context.getString(R.string.btn_hold_safe)
            isAllCaps = false
        }
        progress = LinearProgressIndicator(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, (4 * resources.displayMetrics.density).toInt()).apply {
                gravity = android.view.Gravity.BOTTOM
                marginStart = (8 * resources.displayMetrics.density).toInt()
                marginEnd = (8 * resources.displayMetrics.density).toInt()
                bottomMargin = (4 * resources.displayMetrics.density).toInt()
            }
            isIndeterminate = false
            max = 100
            progress = 0
            setIndicatorColor(ContextCompat.getColor(context, R.color.plum_secondary_container))
            trackColor = android.graphics.Color.TRANSPARENT
            visibility = View.INVISIBLE
        }
        addView(button)
        addView(progress)
        setupTouch()

        ViewCompat.addAccessibilityAction(this, "Confirm I am safe") { _, _ ->
            MaterialAlertDialogBuilder(context)
                .setTitle("End active alert?")
                .setMessage("Recording, calls, and live location sharing will stop.")
                .setPositiveButton("I am safe") { _, _ -> onConfirmed?.invoke() }
                .setNegativeButton("Cancel", null)
                .show()
            true
        }
    }

    fun setLabel(text: String) {
        button.text = text
        contentDescription = "$text. Press and hold for ${holdDurationMs / 1000} seconds."
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouch() {
        button.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    completed = false
                    parent?.requestDisallowInterceptTouchEvent(true)
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    progress.visibility = View.VISIBLE
                    progress.progress = 0
                    animator?.cancel()
                    animator = ValueAnimator.ofInt(0, 100).apply {
                        duration = holdDurationMs
                        interpolator = LinearInterpolator()
                        addUpdateListener { anim ->
                            progress.progress = anim.animatedValue as Int
                            if (anim.animatedFraction >= 1f && !completed) {
                                completed = true
                                progress.visibility = View.INVISIBLE
                                performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                onConfirmed?.invoke()
                            }
                        }
                        start()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    if (!completed) {
                        animator?.cancel()
                        progress.progress = 0
                        progress.visibility = View.INVISIBLE
                        if (event.actionMasked == MotionEvent.ACTION_UP) onCanceled?.invoke()
                    }
                    true
                }
                else -> false
            }
        }
    }
}
