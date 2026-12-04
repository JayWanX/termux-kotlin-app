package com.termux.app.terminal

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.termux.R
import com.termux.shared.theme.TermuxUiColorScheme
import kotlin.math.abs

/**
 * The session list as a side panel.
 *
 * Built in code, like the rest of the terminal chrome, so there is no layout file to keep in step with
 * the row structure.
 *
 * Child order is part of the contract the tests read: header, scroll view, footer. It is fixed by the
 * constructor and asserted positionally rather than by id, because the order *is* the layout.
 *
 * Rows live in a [ScrollView] rather than a [android.widget.ListView]. The list is capped at eight
 * sessions, so recycling buys nothing.
 *
 * Every colour comes from [TerminalPalette], i.e. from the colours the terminal is actually rendering
 * with. Nothing here reads a colour resource: those are a fixed light palette, and a panel painted from
 * them is light over a dark terminal whenever the system is not in dark mode.
 */
class SessionListPanelView(
    context: Context,
    /** Which edge the sheet is anchored to, and which way a dismiss drag goes. */
    val side: PanelSide,
    /** The palette, resolved by the controller from the live terminal. */
    palette: TermuxUiColorScheme.Scheme = TerminalPalette.fallback,
) : LinearLayout(context) {

    companion object {
        /** Travel that counts as a deliberate dismiss. Matches the assistant's, so both sheets feel alike. */
        const val DISMISS_THRESHOLD_DP = 32f

        /** How much the vertical may contribute to a dismiss drag before it reads as a scroll. */
        const val DISMISS_MAX_VERTICAL_RATIO = 0.67f

        /** Movement past which a touch is a drag rather than a tap on a row. */
        const val TOUCH_SLOP_DP = 8f

        /** Radius of the corners facing the terminal. */
        const val CORNER_RADIUS_DP = 14f
    }

    /** Asked whether a dismiss may be honoured; the controller says no while the opening gesture ends. */
    var canDismiss: () -> Boolean = { true }

    /** Invoked when the user pushes the sheet back out towards its edge, or taps the collapse arrow. */
    var onDismissRequest: (() -> Unit)? = null

    /**
     * The header's settings control.
     *
     * Deferred, like [onDismissRequest], because the header is built in the constructor — a value read
     * directly there would always be the default. Visibility follows whether a target exists, so an
     * unwired panel shows no button rather than an inert one.
     */
    var onOpenSettings: (() -> Unit)? = null
        set(value) {
            field = value
            settingsButton?.visibility = if (value == null) View.GONE else View.VISIBLE
        }

    /** Set in [header]; kept so [onOpenSettings] can reveal or hide it. */
    private var settingsButton: ImageButton? = null

    /** The row at [index] (zero-based) was tapped. */
    var onSessionClick: ((index: Int) -> Unit)? = null

    /** A row action was pressed, with the session it belongs to. */
    var onRowAction: ((sessionId: String, action: SessionRowAction) -> Unit)? = null

    /** The footer's primary button. */
    var onNewSession: (() -> Unit)? = null

    /**
     * Whether a new session may be created right now.
     *
     * Set to false when the configured session limit is reached. The button stays in place and keeps its
     * label — hiding it would make the panel look like it had lost a feature — but it stops responding
     * and dims, so the reason is visible before the tap rather than as an alert afterwards.
     */
    var canCreateSession: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            applyNewSessionEnabled()
        }

    /** The rows currently bound, in display order. */
    var rows: List<SessionRow> = emptyList()
        private set

    /** The id of the row whose actions are showing, or null when all are collapsed. */
    var expandedRowId: String? = null
        private set

    private var palette: TermuxUiColorScheme.Scheme = palette

    /** The footer button's icon and label, kept so the disabled state can dim both. */
    private var newSessionIcon: ImageView? = null
    private var newSessionLabel: TextView? = null

    private val titleView: TextView
    private val emptyView: TextView
    private val rowsStack: LinearLayout
    private val dividerView: View
    private var newSessionButton: LinearLayout? = null

    private var dragX = 0f
    private var dragY = 0f
    private var startX = 0f
    private var startY = 0f
    private val slopPx = TOUCH_SLOP_DP * resources.displayMetrics.density

    init {
        orientation = VERTICAL
        // The panel draws its own surface; the container it sits in is the scrim, and a sheet that did not
        // paint a background would be unreadable over the terminal.
        setBackgroundColor(palette.surface)
        applyRoundedCorners()

        titleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, PanelChrome.TITLE_SIZE_SP)
            setTextColor(palette.onSurface)
            isAllCaps = false
            // The same 15sp bold as the assistant's title. Both headers are the top edge of two sheets
            // that can be on screen together, so a different size or weight on one of them made the
            // pair look mis-aligned even when their baselines matched.
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        emptyView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(palette.onSurfaceMuted)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            text = context.getString(R.string.session_list_empty)
            gravity = Gravity.CENTER
            visibility = if (rows.isEmpty()) VISIBLE else GONE
        }

        rowsStack = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(
                emptyView,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
            )
        }

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            // The rows start a little below the header rule rather than flush against it. The
            // assistant's transcript opens with the same gap, so the two panels' bodies begin at the
            // same distance from their titles instead of one looking cramped against the other.
            setPadding(0, dp(PanelChrome.BODY_PADDING_DP.toInt()), 0, 0)
            clipToPadding = false
            addView(rowsStack, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        dividerView = divider()
        addView(header(), LayoutParams(LayoutParams.MATCH_PARENT, dp(PanelChrome.HEADER_HEIGHT_DP.toInt())))
        addView(dividerView, LayoutParams(LayoutParams.MATCH_PARENT, dp(PanelChrome.DIVIDER_HEIGHT_DP.toInt())))
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(footer(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            val inset = dp(PanelChrome.FOOTER_PADDING_DP.toInt())
            setMargins(inset, inset, inset, inset)
        })
    }

    /**
     * The title and the panel's close button.
     *
     * Fixed height, and the same height as the assistant's header. Both sheets are visible at once
     * when both are open, so two different header bands put their titles on two different baselines
     * and the pair read as two unrelated pieces of UI.
     */
    private fun header(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(
            dp(PanelChrome.HEADER_START_PADDING_DP.toInt()),
            0,
            dp(PanelChrome.HEADER_END_PADDING_DP.toInt()),
            0,
        )
        addView(titleView, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        // Settings, reachable without the terminal toolbar.
        //
        // The toolbar's MORE key was the only touch route into settings, and the toolbar can be switched
        // off — which left a phone with no way in at all. This panel is opened by a left-edge swipe that
        // has nothing to do with the toolbar, so hanging the entry here makes it independent of that
        // switch. It also sits where a user already expects chrome controls, next to the collapse arrow.
        //
        // Added unconditionally and hidden when there is no target: the header is built in the constructor,
        // before the activity has had a chance to wire anything, so a button that only exists when the
        // target is already set could never exist.
        settingsButton = headerButton(
            iconRes = R.drawable.ic_settings,
            description = context.getString(R.string.action_open_settings),
            onClick = { onOpenSettings?.invoke() },
        ).also {
            it.visibility = if (onOpenSettings == null) View.GONE else View.VISIBLE
            addView(it)
        }

        addView(
            headerButton(
                iconRes = R.drawable.ic_collapse_panel,
                description = context.getString(R.string.action_collapse_panel),
                onClick = { onDismissRequest?.invoke() },
            ),
        )
    }

    /**
     * One header control.
     *
     * Shared rather than written twice so the two glyphs cannot drift in size, tint or touch target —
     * which is exactly what happened between this panel's close button and the assistant's.
     */
    private fun headerButton(
        iconRes: Int,
        description: String,
        onClick: () -> Unit,
    ): ImageButton = ImageButton(context).apply {
        setImageResource(iconRes)
        contentDescription = description
        isClickable = true
        isFocusable = true
        background = null
        scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
        imageTintList = android.content.res.ColorStateList.valueOf(palette.onSurfaceMuted)
        // The padding is the difference between the touch target and the glyph, so the button is
        // comfortably tappable while the glyph keeps its drawn size.
        val pad = dp(((PanelChrome.CLOSE_BUTTON_DP - PanelChrome.CLOSE_GLYPH_DP) / 2f).toInt())
        setPadding(pad, pad, pad, pad)
        setOnClickListener { onClick() }
    }.also {
        it.layoutParams = LayoutParams(
            dp(PanelChrome.CLOSE_BUTTON_DP.toInt()),
            dp(PanelChrome.CLOSE_BUTTON_DP.toInt()),
        )
    }

    /**
     * The hairline under the header.
     *
     * The assistant has always had one and the session list did not, which is most of why the two
     * panels looked like different generations of the same idea. Drawn as a plain view rather than as
     * a bottom border on the header so it can carry the palette's divider colour without a patch
     * drawable.
     */
    private fun divider(): View = View(context).apply {
        setBackgroundColor(palette.outline)
    }

    /**
     * The panel's primary action: creates a session.
     *
     * An outline rather than a saturated fill. A full-width bar of accent colour was the loudest thing
     * on the screen, and it is a utility — one action among several the panel offers — not the thing
     * the user came for. The 1px accent border and accent label carry the same emphasis at a fraction
     * of the visual weight.
     */
    private fun footer(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        newSessionButton = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            contentDescription = context.getString(R.string.action_new_session)
            minimumHeight = dp(PanelChrome.FOOTER_CONTROL_HEIGHT_DP.toInt())
            setPadding(dp(12), dp(0), dp(12), dp(0))
            background = GradientDrawable().apply {
                cornerRadius = dp(9).toFloat()
                setColor(palette.surfaceVariant)
                // Same accent strength as the composers' focused border, via the same function: this
                // outline was the reference those borders were asked to match, so it has to come from
                // one place or the two drift the moment either is retuned.
                setStroke(dp(1), ComposerTint.focusStroke(palette))
            }
            // Guarded inside the listener as well as by isEnabled: `View.performClick()` does not consult
            // the enabled flag, and an accessibility service or a test can reach a disabled button that
            // way. The flag alone would let an over-limit session through.
            setOnClickListener { if (canCreateSession) onNewSession?.invoke() }
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.ic_add)
                    imageTintList = android.content.res.ColorStateList.valueOf(palette.primary)
                    contentDescription = null
                },
                LayoutParams(dp(16), dp(16)).apply { rightMargin = dp(7) },
            )
            addView(
                TextView(context).apply {
                    text = context.getString(R.string.action_new_session)
                    isAllCaps = false
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    setTextColor(palette.primary)
                },
            )
            // Captured after the children exist, so the disabled state can dim them.
            newSessionIcon = getChildAt(0) as? ImageView
            newSessionLabel = getChildAt(1) as? TextView
        }
        addView(
            newSessionButton,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
        )
        applyNewSessionEnabled()
    }

    /**
     * Paints the footer button for its current enabled state.
     *
     * Called from the setter, from construction, and from [setPalette] — a palette change has to
     * reproduce the disabled look rather than resetting the button to full strength.
     */
    private fun applyNewSessionEnabled() {
        val button = newSessionButton ?: return
        val enabled = canCreateSession
        button.isEnabled = enabled
        button.isClickable = enabled
        button.alpha = if (enabled) 1f else ComposerSpec.DISABLED_ALPHA

        // The stroke and the label both carry the accent, so both have to be muted together; dimming only
        // the alpha of the whole view would also wash out the surface behind it.
        (button.background as? GradientDrawable)?.apply {
            if (enabled) {
                setColor(palette.surfaceVariant)
                setStroke(dp(1), ComposerTint.focusStroke(palette))
            } else {
                // A neutral outline in the disabled state: the accent border is the affordance, and
                // leaving it lit would say the button is still available.
                setColor(palette.surfaceVariant)
                setStroke(dp(1), ComposerTint.stroke(palette))
            }
        }
        val tint = if (enabled) palette.primary else palette.onSurfaceMuted
        newSessionIcon?.imageTintList = android.content.res.ColorStateList.valueOf(tint)
        newSessionLabel?.setTextColor(tint)
        button.contentDescription = if (enabled) {
            context.getString(R.string.action_new_session)
        } else {
            context.getString(R.string.action_new_session_limited)
        }
    }

    /**
     * Replaces the rows.
     *
     * @param keepExpandedFor when the row that was expanded has been replaced by a new session — a
     *   restart — the caller passes the old id here and the expansion is moved to the row now occupying
     *   that position. Without it the row silently collapsed on every restart, because the replacement
     *   has a new handle and the stored id no longer matched anything.
     */
    fun submit(newRows: List<SessionRow>, keepExpandedFor: String? = null) {
        // Resolved against the rows currently bound, before they are replaced: the restarted session no
        // longer exists under its old id, so its position can only be read from the list being replaced.
        val expandedIndex = if (
            keepExpandedFor != null && keepExpandedFor == expandedRowId
        ) {
            rows.indexOfFirst { it.id == keepExpandedFor }
        } else {
            -1
        }

        rows = newRows
        emptyView.visibility = if (newRows.isEmpty()) VISIBLE else GONE

        if (expandedIndex in newRows.indices) {
            // The expanded session was restarted: its replacement sits at the same index, so follow it
            // there rather than dropping the expansion the user was using.
            expandedRowId = newRows[expandedIndex].id
        }
        // A row that disappeared cannot stay expanded, and keeping the id would expand a different
        // session the next time a row happened to be created with it.
        if (expandedRowId != null && newRows.none { it.id == expandedRowId }) {
            expandedRowId = null
        }
        rebuildRows()
    }

    fun setTitle(title: String) {
        titleView.text = title
    }

    /** Repaints the chrome when the terminal's background flipped between light and dark. */
    fun setPalette(newPalette: TermuxUiColorScheme.Scheme) {
        palette = newPalette
        setBackgroundColor(palette.surface)
        titleView.setTextColor(palette.onSurface)
        emptyView.setTextColor(palette.onSurfaceMuted)
        dividerView.setBackgroundColor(palette.outline)
        // Re-applied rather than repainted inline: the button has two states now, and a palette change
        // must reproduce the disabled one instead of lighting the accent back up.
        applyNewSessionEnabled()
        rebuildRows()
    }

    /** Expands the actions for [sessionId], or collapses them when it is already the expanded one. */
    fun toggleExpanded(sessionId: String) {
        expandedRowId = if (expandedRowId == sessionId) null else sessionId
        rebuildRows()
    }

    private fun rebuildRows() {
        while (rowsStack.childCount > 1) rowsStack.removeViewAt(rowsStack.childCount - 1)
        rows.forEach { row -> rowsStack.addView(rowView(row)) }
    }

    private fun rowView(row: SessionRow): SessionRowView = SessionRowView(
        context = context,
        row = row,
        palette = palette,
        isOnlySession = rows.size == 1,
    ).apply {
        onRowClick = { onSessionClick?.invoke(row.index - 1) }
        onToggle = { toggleExpanded(row.id) }
        onAction = { action -> onRowAction?.invoke(row.id, action) }
        setExpanded(row.id == expandedRowId)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /**
     * Rounds the two corners that face into the screen.
     *
     * The same cue the assistant's sheet uses to read as something sliding over the terminal rather than a
     * second window: a square-edged panel looks like part of the terminal behind it. Clipping through the
     * outline rather than a drawable keeps the row backgrounds inside the shape.
     */
    private fun applyRoundedCorners() {
        val radius = CORNER_RADIUS_DP * resources.displayMetrics.density
        clipToOutline = true
        outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                val left = if (side == PanelSide.LEFT) -radius else 0f
                val right = if (side == PanelSide.LEFT) view.width.toFloat() else view.width.toFloat() + radius
                outline.setRoundRect(left.toInt(), 0, right.toInt(), view.height, radius)
            }
        }
    }

    /**
     * Watches for a push back towards the edge.
     *
     * Done in [dispatchTouchEvent] rather than [onInterceptTouchEvent] or a touch listener. A ViewGroup only
     * calls `onInterceptTouchEvent` for events after the DOWN when a child claimed that DOWN, so an
     * intercept-based watcher is blind to a drag over anything that does not consume touches, and a listener
     * on this ViewGroup is never consulted while a child handles the event. `dispatchTouchEvent` is called
     * for every event, and passing it straight to `super` keeps the panel a pure observer: taps, row
     * selection and scrolling behave exactly as before, and the sheet closes on the release.
     */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        trackDismiss(ev)
        return super.dispatchTouchEvent(ev)
    }

    private fun trackDismiss(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragX = 0f
                dragY = 0f
                startX = ev.x
                startY = ev.y
            }

            MotionEvent.ACTION_MOVE -> {
                dragX = ev.x - startX
                dragY = ev.y - startY
            }

            MotionEvent.ACTION_UP -> {
                val travelled = abs(dragX) > slopPx || abs(dragY) > slopPx
                val dx = dragX
                val dy = dragY
                dragX = 0f
                dragY = 0f
                if (travelled && canDismiss() && PanelGesture.shouldClose(
                        accumulatedDx = dx,
                        side = side,
                        thresholdPx = DISMISS_THRESHOLD_DP * resources.displayMetrics.density,
                        accumulatedDy = dy,
                        maxVerticalRatio = DISMISS_MAX_VERTICAL_RATIO,
                    )
                ) {
                    onDismissRequest?.invoke()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                dragX = 0f
                dragY = 0f
            }
        }
    }
}
