package com.termux.app.terminal

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.termux.R

/**
 * A shadowless popup list, used for the session panel's "More" actions.
 *
 * The platform `PopupMenu` is a separate window with elevation, and its drop shadow is what reads as
 * broken here: anchored inside a side panel, the shadow falls half on the panel and half on the
 * terminal, so it looks like a smudge across the seam rather than like depth. It cannot be removed
 * reliably through styles either — `popupElevation` is read from different namespaces by the platform
 * and by AppCompat, and neither path is guaranteed on every supported API level.
 *
 * A [PopupWindow] with a flat background and zero elevation is deterministic. Separation comes from a
 * hairline border, which survives being drawn over either surface.
 */
object FlatPopupMenu {

    /** One row of the popup. */
    data class Item(val id: Int, val label: String)

    /**
     * Shows [items] against [anchor], invoking [onSelect] with the chosen row.
     *
     * The popup is flipped above the anchor when there is not room below it, which is the usual case:
     * the action bar it opens from sits at the bottom of the panel.
     */
    fun show(anchor: View, items: List<Item>, onSelect: (Item) -> Unit): PopupWindow {
        val context = anchor.context
        val density = context.resources.displayMetrics.density

        val rows = items.map { item ->
            TextView(context).apply {
                text = item.label
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, ITEM_TEXT_SP)
                setTextColor(ContextCompat.getColor(context, R.color.panel_title))
                setPadding(
                    dp(ITEM_HORIZONTAL_PADDING_DP, density),
                    dp(ITEM_VERTICAL_PADDING_DP, density),
                    dp(ITEM_HORIZONTAL_PADDING_DP, density),
                    dp(ITEM_VERTICAL_PADDING_DP, density),
                )
                isClickable = true
                isFocusable = true
            } to item
        }

        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // A floor on the width: "Search" alone would otherwise produce a popup barely wider than the
            // word, which looks accidental next to the panel's own action bar.
            minimumWidth = dp(MIN_WIDTH_DP, density)
            setPadding(0, dp(VERTICAL_PADDING_DP, density), 0, dp(VERTICAL_PADDING_DP, density))
            setBackgroundResource(R.drawable.popup_surface_flat)
            rows.forEach { (view, _) ->
                addView(
                    view,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }
        }

        val popup = PopupWindow(
            list,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        ).apply {
            // The shadow is a window property, so it has to be zeroed on the window as well as absent
            // from the drawable.
            elevation = 0f
            // A transparent frame stops the window from adding its own default inset background.
            backgroundDrawable = ColorDrawable(Color.TRANSPARENT)
            isOutsideTouchable = true
        }

        // Wired after the window exists, so a row can dismiss it without the listener having to close
        // over a not-yet-built value.
        rows.forEach { (view, item) ->
            view.setOnClickListener {
                // Dismiss first: a handler that opens a dialog must not be left behind a popup that
                // still swallows the next outside tap.
                popup.dismiss()
                onSelect(item)
            }
        }

        val height = list.measureHeight(density)
        val anchorBottom = IntArray(2).also { anchor.getLocationOnScreen(it) }[1] + anchor.height
        val roomBelow = context.resources.displayMetrics.heightPixels - anchorBottom
        val yOffset = if (roomBelow < height + dp(FLIP_MARGIN_DP, density)) {
            -(height + dp(ANCHOR_GAP_DP, density))
        } else {
            dp(ANCHOR_GAP_DP, density)
        }

        popup.showAsDropDown(anchor, 0, yOffset, Gravity.NO_GRAVITY)
        return popup
    }

    /**
     * The stacked height, measured with the same width cap the popup will get.
     *
     * Needed before showing because the flip decision depends on it, and a PopupWindow cannot be
     * repositioned after it is on screen.
     */
    private fun View.measureHeight(density: Float): Int {
        measure(
            View.MeasureSpec.makeMeasureSpec(dp(MAX_WIDTH_DP, density), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        return measuredHeight
    }

    private fun dp(value: Float, density: Float): Int = (value * density).toInt()

    private const val ITEM_TEXT_SP = 14f
    private const val ITEM_HORIZONTAL_PADDING_DP = 18f
    private const val ITEM_VERTICAL_PADDING_DP = 11f
    private const val VERTICAL_PADDING_DP = 6f
    private const val MIN_WIDTH_DP = 200f
    private const val MAX_WIDTH_DP = 300f
    private const val ANCHOR_GAP_DP = 4f
    private const val FLIP_MARGIN_DP = 24f
}
