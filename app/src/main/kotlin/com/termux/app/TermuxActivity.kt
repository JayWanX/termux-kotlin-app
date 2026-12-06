package com.termux.app

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.view.ContextMenu
import android.view.ContextMenu.ContextMenuInfo
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.RelativeLayout
import android.widget.Toast
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.viewpager.widget.ViewPager
import com.termux.R
import com.termux.app.api.file.FileReceiverActivity
import com.termux.app.locale.AppLocaleManager
import com.termux.app.terminal.TermuxActivityRootView
import com.termux.app.terminal.TermuxTerminalSessionActivityClient
import com.termux.app.terminal.TermuxTerminalViewClient
import com.termux.app.terminal.io.TerminalToolbarViewPager
import com.termux.app.terminal.io.TermuxTerminalExtraKeys
import com.termux.shared.activities.ReportActivity
import com.termux.shared.activity.ActivityUtils
import com.termux.shared.android.PermissionUtils
import com.termux.shared.data.IntentUtils
import com.termux.shared.logger.Logger
import com.termux.shared.termux.TermuxConstants
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY
import com.termux.shared.termux.TermuxUtils
import com.termux.shared.termux.crash.TermuxCrashUtils
import com.termux.shared.termux.extrakeys.ExtraKeysView
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties
import com.termux.shared.view.ViewUtils
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.launch
import com.termux.app.terminal.PanelSide
import com.termux.app.terminal.SideEdgeGesture
import com.termux.app.terminal.SessionListPanelController
import com.termux.app.terminal.SessionPanelMetrics
import com.termux.app.terminal.TerminalControlImpl
import com.termux.app.terminal.CommandCompletionNotifier
import com.termux.app.ai.AiPanelController
import com.termux.shared.terminal.TerminalControl
import com.termux.shared.termux.shell.TermuxShellManager

/**
 * A terminal emulator activity.
 */
class TermuxActivity : AppCompatActivity(), ServiceConnection {

    /**
     * The font catalogue, for the two clients that repaint the terminal.
     *
     * Built here rather than injected. It carried `@Inject` and `lateinit` for a round, which read as
     * dependency injection and was not: this class is not a Hilt entry point, so nothing ever populated the
     * field and it stayed null. The only use site sat inside a `catch (Exception)`, so the resulting NPE was
     * swallowed and the symptom was "the font never changes" rather than a crash — a silent failure that
     * also made the catch look like it was working.
     *
     * `by lazy` because [TermuxTerminalSessionActivityClient.checkForFontAndColors] runs during `onCreate`,
     * before the fields below it would have been assigned in source order.
     */
    val terminalFonts: com.termux.app.styling.TerminalFonts by lazy {
        com.termux.app.styling.TerminalFonts(applicationContext)
    }

    /**
     * Applies the language chosen inside the app before anything is inflated.
     *
     * The terminal screen owns most of the app's visible text (menus, dialogs, toasts), so resolving
     * the locale here is what makes the setting actually noticeable after the user picks it.
     */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleManager.wrap(newBase))
    }

    /** The connection to the [TermuxService]. */
    var mTermuxService: TermuxService? = null

    /** The [TerminalView] shown in [TermuxActivity] that displays the terminal. */
    lateinit var mTerminalView: TerminalView

    /**
     * The shared entry point for observing and driving the terminal.
     *
     * Optional features (notifications, the assistant panel, accessibility helpers) must go through
     * this instead of touching [TerminalSession] directly.
     *
     * This is a read-only accessor over a private backing field so other classes can check
     * [hasTerminalControl] without reaching into `lateinit` state and risking an exception.
     */
    val terminalControl: TerminalControl
        get() = terminalControlBacking
            ?: error("terminalControl accessed before it was created")

    private var terminalControlBacking: TerminalControl? = null

    /** True once [terminalControl] is safe to read. */
    val hasTerminalControl: Boolean
        get() = terminalControlBacking != null

    private var terminalControlImpl: TerminalControlImpl? = null

    /** Raises a notification when a long-running command finishes while the app is in the background. */
    private var commandCompletionNotifier: CommandCompletionNotifier? = null

    /**
     * The optional assistant panel.
     *
     * Null until the user first opens it, and only created when the assistant is enabled, so that a
     * user who never turns the feature on pays nothing for it.
     */
    private var aiPanelController: AiPanelController? = null

    /** Container the assistant panel is mounted into, created lazily. */
    private var aiPanelContainer: FrameLayout? = null

    /** Container the session list panel slides in, created lazily. */
    private var sessionPanelContainer: FrameLayout? = null

    /**
     * Width of the session sheet in px, resolved once when the container is built.
     *
     * The controller slides the sheet by this rather than by the container's width: the container is the
     * full-width scrim now, so translating by it would move the sheet several screens off.
     */
    private var sessionPanelWidthPx = 0

    /** True when the side panel is narrow enough that labels should be abbreviated. */
    private var aiPanelIsCompact: Boolean = false

    /**
     * The session list panel.
     *
     * Created on first use like the assistant's. Unlike the assistant it is not optional: it *is* the
     * session list, which used to be a dialog.
     */
    private var sessionListPanelController: SessionListPanelController? = null

    /**
     * Which edge the drag currently being tracked began on, or null when nothing is being tracked.
     *
     * One slot, not two: a finger starts on one edge, and the two panels are opened by the same shape of
     * gesture from opposite sides. Keeping the side in a field rather than in two booleans is what stops
     * a left-edge drag from ever being scored against the assistant's thresholds.
     */
    private var edgeGestureSide: PanelSide? = null

    /** Where the current edge swipe began, and whether one is in progress. */
    private var assistantGestureStartX: Float = 0f
    private var assistantGestureStartY: Float = 0f

    /** The overflow card's overlay while it is showing; null when it is closed. */
    private var terminalMoreMenu: FrameLayout? = null

    /** True once the current edge gesture has moved enough to be a drag rather than a tap. */
    private var assistantGestureMoved: Boolean = false

    /** The last tap seen on the edge strip, kept so the next one can complete a double tap. */
    private var assistantEdgeTap: com.termux.app.ai.EdgeSwipe.Tap? = null

    /** The [com.termux.view.TerminalViewClient] interface implementation. */
    var mTermuxTerminalViewClient: TermuxTerminalViewClient? = null

    /** The [com.termux.terminal.TerminalSessionClient] interface implementation. */
    var mTermuxTerminalSessionActivityClient: TermuxTerminalSessionActivityClient? = null

    /** Termux app shared preferences manager. */
    private var mPreferences: TermuxAppSharedPreferences? = null

    /** Termux app SharedProperties loaded from termux.properties */
    private var mProperties: TermuxAppSharedProperties? = null

    /** The root view of the [TermuxActivity]. */
    var mTermuxActivityRootView: TermuxActivityRootView? = null

    /** The space at the bottom of mTermuxActivityRootView of the [TermuxActivity]. */
    var mTermuxActivityBottomSpaceView: View? = null

    /** The terminal extra keys view. */
    var mExtraKeysView: ExtraKeysView? = null

    /** The client for the [mExtraKeysView]. */
    var mTermuxTerminalExtraKeys: TermuxTerminalExtraKeys? = null

    /** The [TermuxActivity] broadcast receiver for various things like terminal style configuration changes. */
    private val mTermuxActivityBroadcastReceiver: BroadcastReceiver = TermuxActivityBroadcastReceiver()

    /** The last toast shown, used cancel current toast before showing new in [showToast]. */
    var mLastToast: Toast? = null

    /** If between onResume() and onStop(). */
    private var mIsVisible = false

    /** If onResume() was called after onCreate(). */
    private var mIsOnResumeAfterOnCreate = false

    /** If activity was restarted like due to call to [recreate] after receiving [TERMUX_ACTIVITY.ACTION_RELOAD_STYLE]. */
    private var mIsActivityRecreated = false

    /**
     * Whether the dark palette was in force when this instance picked its theme.
     *
     * [onStart] compares against it to decide whether a palette change needs the window rebuilt rather than
     * merely reloaded. See [recreateIfPaletteFamilyChanged].
     */
    private var mPaletteIsDarkAtCreate = true

    /** The [TermuxActivity] is in an invalid state and must not be run. */
    private var mIsInvalidState = false

    private var mNavBarHeight = 0

    private var mTerminalToolbarDefaultHeight = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        Logger.logDebug(LOG_TAG, "onCreate")
        mIsOnResumeAfterOnCreate = true

        if (savedInstanceState != null) {
            mIsActivityRecreated = savedInstanceState.getBoolean(ARG_ACTIVITY_RECREATED, false)
        }

        // Delete ReportInfo serialized object files from cache older than 14 days
        ReportActivity.deleteReportInfoFilesOlderThanXDays(this, 14, false)

        // Load Termux app SharedProperties from disk
        mProperties = TermuxAppSharedProperties.getProperties()
        reloadProperties()

        setActivityTheme()

        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_termux)

        // Paint the band behind the translucent status bar with the terminal's own background.
        //
        // Every activity here declares `windowTranslucentStatus`, under which the framework ignores
        // `window.statusBarColor` and shows whatever is painted behind the bar. `Theme.TermuxActivity`
        // sets that to `@android:color/transparent`, so the strip fell back to the framework's default,
        // which is black — the dark bar over a light terminal reported as "the light theme's status bar
        // is still too dark". Setting the window background to the palette's background is what makes
        // the strip follow the terminal instead of the theme's fallback.
        syncStatusBarWithTerminalBackground()

        // Load termux shared preferences
        mPreferences = TermuxAppSharedPreferences.build(this, true)
        if (mPreferences == null) {
            mIsInvalidState = true
            return
        }

        setMargins()

        mTermuxActivityRootView = findViewById(R.id.activity_termux_root_view)
        mTermuxActivityRootView?.setActivity(this)
        mTermuxActivityBottomSpaceView = findViewById(R.id.activity_termux_bottom_space_view)
        mTermuxActivityRootView?.setOnApplyWindowInsetsListener(TermuxActivityRootView.WindowInsetsListener())

        val content = findViewById<View>(android.R.id.content)
        content.setOnApplyWindowInsetsListener { _, insets ->
            mNavBarHeight = insets.systemWindowInsetBottom
            insets
        }

        if (mProperties?.isUsingFullScreen() == true) {
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        }

        setTermuxTerminalViewAndClients()
        setTerminalToolbarView(savedInstanceState)

        registerForContextMenu(mTerminalView)

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this)

        try {
            // Start the TermuxService and make it run regardless of who is bound to it
            val serviceIntent = Intent(this, TermuxService::class.java)
            startService(serviceIntent)

            // Attempt to bind to the service
            if (!bindService(serviceIntent, this, 0)) {
                throw RuntimeException("bindService() failed")
            }
        } catch (e: Exception) {
            Logger.logStackTraceWithMessage(LOG_TAG, "TermuxActivity failed to start TermuxService", e)
            Logger.showToast(
                this,
                getString(
                    if (e.message != null && e.message!!.contains("app is in background"))
                        R.string.error_termux_service_start_failed_bg
                    else
                        R.string.error_termux_service_start_failed_general
                ),
                true
            )
            mIsInvalidState = true
            return
        }

        // Send the BROADCAST_TERMUX_OPENED broadcast to notify apps that Termux app has been opened.
        TermuxUtils.sendTermuxOpenedBroadcast(this)
    }

    override fun onStart() {
        super.onStart()
        Logger.logDebug(LOG_TAG, "onStart")

        if (mIsInvalidState) return

        mIsVisible = true

        mTermuxTerminalSessionActivityClient?.onStart()
        mTermuxTerminalViewClient?.onStart()

        if (mPreferences?.isTerminalMarginAdjustmentEnabled() == true) {
            addTermuxActivityRootViewGlobalLayoutListener()
        }

        registerTermuxActivityBroadcastReceiver()

        // Styles may have been changed while another activity (the settings screen) was in front, in which
        // case the broadcast we send was lost because this activity had stopped. Re-apply *all* of it on
        // return.
        //
        // One call, not the pieces. `reloadProperties()` plus the two clients' reload hooks covered only
        // part of it: the toolbar's visibility, the margins, the toolbar height and the extra-keys caps are
        // applied by `reloadActivityStyling` and nowhere else, so a switch for any of them appeared to do
        // nothing until the app restarted. `reloadActivityStyling(false)` runs every one of those and the
        // two hooks as well — there is no reason for the return path to know a subset.
        reloadActivityStyling(recreateActivity = false)

        // A palette that flipped between dark and light needs the window rebuilt: the activity theme, the
        // extra-keys bar, the composer and the popup menus are all inflated from XML attributes resolved
        // once in `onCreate`. Reloading properties cannot repaint any of them, which is why the quick-input
        // row and the overflow menu kept the old palette until the app itself was restarted.
        recreateIfPaletteFamilyChanged()
    }

    override fun onResume() {
        super.onResume()
        Logger.logVerbose(LOG_TAG, "onResume")

        if (mIsInvalidState) return

        mTermuxTerminalSessionActivityClient?.onResume()
        mTermuxTerminalViewClient?.onResume()

        startTerminalControl()

        // Check if a crash happened on last run
        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(this, LOG_TAG)

        mIsOnResumeAfterOnCreate = false
    }

    override fun onStop() {
        super.onStop()
        Logger.logDebug(LOG_TAG, "onStop")

        if (mIsInvalidState) return

        mIsVisible = false

        stopTerminalControl()

        mTermuxTerminalSessionActivityClient?.onStop()
        mTermuxTerminalViewClient?.onStop()

        removeTermuxActivityRootViewGlobalLayoutListener()
        unregisterTermuxActivityBroadcastReceiver()
    }

    override fun onDestroy() {
        super.onDestroy()
        Logger.logDebug(LOG_TAG, "onDestroy")

        if (mIsInvalidState) return

        mTermuxService?.let {
            it.unsetTermuxTerminalSessionClient()
            mTermuxService = null
        }

        try {
            unbindService(this)
        } catch (e: Exception) {
            // ignore
        }
    }

    override fun onSaveInstanceState(savedInstanceState: Bundle) {
        Logger.logVerbose(LOG_TAG, "onSaveInstanceState")

        super.onSaveInstanceState(savedInstanceState)
        saveTerminalToolbarTextInput(savedInstanceState)
        savedInstanceState.putBoolean(ARG_ACTIVITY_RECREATED, true)
    }

    /**
     * Part of the [ServiceConnection] interface. The service is bound with
     * [bindService] in [onCreate] which will cause a call to this callback method.
     */
    override fun onServiceConnected(componentName: ComponentName, service: IBinder) {
        Logger.logDebug(LOG_TAG, "onServiceConnected")

        mTermuxService = (service as TermuxService.LocalBinder).service
        
        val termuxService = mTermuxService
        if (termuxService == null) {
            Logger.logError(LOG_TAG, "onServiceConnected: mTermuxService is null after assignment")
            return
        }

        val intent = intent
        setIntent(null)

        if (termuxService.isTermuxSessionsEmpty) {
            if (mIsVisible) {
                TermuxInstaller.setupBootstrapIfNeeded(this@TermuxActivity) {
                    if (mTermuxService == null) return@setupBootstrapIfNeeded
                    try {
                        var launchFailsafe = false
                        if (intent?.extras != null) {
                            launchFailsafe = intent.extras?.getBoolean(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false) ?: false
                        }
                        mTermuxTerminalSessionActivityClient?.addNewSession(launchFailsafe, null)
                    } catch (e: WindowManager.BadTokenException) {
                        // Activity finished - ignore.
                    }
                }
            } else {
                finishActivityIfNotFinishing()
            }
        } else {
            if (!mIsActivityRecreated && intent != null && Intent.ACTION_RUN == intent.action) {
                val isFailSafe = intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false)
                mTermuxTerminalSessionActivityClient?.addNewSession(isFailSafe, null)
            } else {
                mTermuxTerminalSessionActivityClient?.setCurrentSession(
                    mTermuxTerminalSessionActivityClient?.currentStoredSessionOrLast
                )
            }
        }

        // Update the TerminalSession and TerminalEmulator clients
        mTermuxService?.setTermuxTerminalSessionClient(mTermuxTerminalSessionActivityClient)
    }

    override fun onServiceDisconnected(name: ComponentName) {
        Logger.logDebug(LOG_TAG, "onServiceDisconnected")
        finishActivityIfNotFinishing()
    }

    /**
     * Paints the window background with the terminal's own background colour.
     *
     * The status bar in this app is translucent, so the strip behind the clock shows the *window*
     * background. `Theme.TermuxActivity` declares that as transparent, which leaves the framework's
     * default showing through — black — so a light terminal still had a dark bar above it. This sets
     * the window background to the colour the terminal actually paints, resolved from the same
     * `colors.properties` that [TermuxTerminalSessionActivityClient.checkForFontAndColors] later loads
     * into the emulator, and falling back to the built-in scheme.
     *
     * [TermuxTerminalSessionActivityClient.updateBackgroundColor] does the same thing for the decor
     * view, but only once a session exists and the activity is visible, which is too late for the first
     * frame. This runs before the terminal exists, so the bar is right from the start.
     */
    private fun syncStatusBarWithTerminalBackground() {
        val background = TermuxTerminalSessionActivityClient.preferredTerminalBackgroundColor(this)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(background))
    }

    private fun reloadProperties() {
        mProperties?.loadTermuxPropertiesFromDisk()
        mTermuxTerminalViewClient?.onReloadProperties()
    }

    private fun setActivityTheme() {
        // Pick the palette from what the terminal behind the UI looks like, not from the system's
        // light/dark toggle. currentSession does not exist yet this early, so the colours are resolved
        // from the same source checkForFontAndColors() later loads into the emulator.
        val dark = TermuxTerminalSessionActivityClient.preferredPaletteIsDark(this)
        mPaletteIsDarkAtCreate = dark
        setTheme(if (dark) R.style.Theme_TermuxActivity else R.style.Theme_TermuxActivity_Light)
    }

    /**
     * Rebuilds the activity when the palette has flipped between dark and light.
     *
     * `reloadActivityStyling` cannot do this. The extra-keys row resolves its four colours from theme
     * attributes in its `init`, the composer resolves its colours from `?attr/toolbarInputXxx`, and the
     * overflow menu takes its style from `actionBarPopupTheme` — all of them XML attributes, all resolved
     * against the activity theme chosen in [onCreate]. A colour scheme change from the styling screen runs
     * none of that again, so a switch from a dark palette to a light one left a light terminal under a dark
     * quick-input row and dark menus until the whole app was restarted.
     *
     * Only a *family* flip triggers this, not every palette change. The UI has two palettes and the terminal
     * has dozens; two dark schemes produce identical chrome, so recreating for them would flash the screen
     * for no visible difference.
     */
    private fun recreateIfPaletteFamilyChanged() {
        if (isFinishing || isDestroyed) return
        val current = TermuxTerminalSessionActivityClient.preferredPaletteIsDark(this)
        if (current == mPaletteIsDarkAtCreate) return

        Logger.logInfo(LOG_TAG, "palette family changed, recreating the activity")
        // Recorded before recreating so the new instance's onCreate sees the new value and does not loop.
        mPaletteIsDarkAtCreate = current
        recreate()
    }

    private fun setMargins() {
        val relativeLayout = findViewById<RelativeLayout>(R.id.activity_termux_root_relative_layout)
        val marginHorizontal = mProperties?.getTerminalMarginHorizontal() ?: 0
        val marginVertical = mProperties?.getTerminalMarginVertical() ?: 0
        ViewUtils.setLayoutMarginsInDp(relativeLayout, marginHorizontal, marginVertical, marginHorizontal, marginVertical)
    }

    fun addTermuxActivityRootViewGlobalLayoutListener() {
        mTermuxActivityRootView?.viewTreeObserver?.addOnGlobalLayoutListener(mTermuxActivityRootView)
    }

    fun removeTermuxActivityRootViewGlobalLayoutListener() {
        mTermuxActivityRootView?.viewTreeObserver?.removeOnGlobalLayoutListener(mTermuxActivityRootView)
    }

    private fun setTermuxTerminalViewAndClients() {
        val termuxTerminalSessionActivityClient = TermuxTerminalSessionActivityClient(this)
        mTermuxTerminalSessionActivityClient = termuxTerminalSessionActivityClient
        val termuxTerminalViewClient = TermuxTerminalViewClient(this, termuxTerminalSessionActivityClient)
        mTermuxTerminalViewClient = termuxTerminalViewClient

        mTerminalView = findViewById(R.id.terminal_view)
        mTerminalView.setTerminalViewClient(termuxTerminalViewClient)

        termuxTerminalViewClient.onCreate()
        termuxTerminalSessionActivityClient.onCreate()
    }

    private fun setTerminalToolbarView(savedInstanceState: Bundle?) {
        mTermuxTerminalExtraKeys = TermuxTerminalExtraKeys(
            this, mTerminalView,
            mTermuxTerminalViewClient, mTermuxTerminalSessionActivityClient
        )

        val terminalToolbarViewPager = terminalToolbarViewPager
        if (mPreferences?.shouldShowTerminalToolbar() == true) {
            terminalToolbarViewPager?.visibility = View.VISIBLE
        }

        val layoutParams = terminalToolbarViewPager?.layoutParams
        mTerminalToolbarDefaultHeight = layoutParams?.height?.toFloat() ?: 0f

        setTerminalToolbarHeight()

        var savedTextInput: String? = null
        if (savedInstanceState != null) {
            savedTextInput = savedInstanceState.getString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT)
        }

        terminalToolbarViewPager?.adapter = TerminalToolbarViewPager.PageAdapter(this, savedTextInput)
        terminalToolbarViewPager?.addOnPageChangeListener(
            TerminalToolbarViewPager.OnPageChangeListener(this, terminalToolbarViewPager)
        )
    }

    private fun setTerminalToolbarHeight() {
        val terminalToolbarViewPager = terminalToolbarViewPager ?: return

        val layoutParams = terminalToolbarViewPager.layoutParams
        val scaleFactor = mProperties?.getTerminalToolbarHeightScaleFactor() ?: 1f
        layoutParams.height = extraKeysHeightPx(scaleFactor)
        terminalToolbarViewPager.layoutParams = layoutParams
    }

    /**
     * The height of one extra-keys page, which is also the floor for the text-input page.
     *
     * One function rather than two copies of the arithmetic. The two pages share a pager, and the assistant
     * panel is anchored above that pager, so a difference of even a few pixels between the two makes the
     * panel jump every time the user swipes between them. Deriving both from this single expression means
     * they cannot drift — including when the user changes the toolbar scale factor or edits `extra-keys` to
     * a different number of rows.
     */
    private fun extraKeysHeightPx(scaleFactor: Float): Int {
        val rows = mTermuxTerminalExtraKeys?.getExtraKeysInfo()?.getMatrix()?.size ?: 0
        if (rows <= 0 || mTerminalToolbarDefaultHeight <= 0f) return 0
        return Math.round(mTerminalToolbarDefaultHeight * scaleFactor * rows).toInt()
    }

    /**
     * The text input page grows with its content between a minimum and a
     * maximum height, so a single line takes little space while several lines
     * stay fully visible.
     *
     * Heights are expressed in dp rather than toolbar row multiples because the
     * text input page must be tall enough to contain the send button plus the
     * container padding even for a single line of text.
     *
     * @param textInputHeightPx the measured content height, or 0 to use the
     *        page's minimum height.
     */
    fun updateTerminalToolbarHeightForPage(page: Int, textInputHeightPx: Int = 0) {
        val terminalToolbarViewPager = terminalToolbarViewPager ?: return

        val layoutParams = terminalToolbarViewPager.layoutParams
        val scaleFactor = mProperties?.getTerminalToolbarHeightScaleFactor() ?: 1f
        val density = resources.displayMetrics.density

        val newHeight = if (page == 1) {
            // The text input page has a hard floor: the send button plus the
            // container padding must always fit, regardless of the user's
            // toolbar height scale factor.
            //
            // It also has to match the extra-keys page exactly. The two pages share one pager, and the
            // assistant panel is anchored above that pager, so any difference in their heights makes the
            // panel jump when the user swipes between them. Both now come from [extraKeysHeightPx].
            val hardMinPx = (TEXT_INPUT_HARD_MIN_HEIGHT_DP * density).toInt()
            val minHeight = maxOf(hardMinPx, extraKeysHeightPx(scaleFactor))
            val maxHeight = maxOf(
                minHeight,
                (TEXT_INPUT_MAX_HEIGHT_DP * density * scaleFactor).toInt(),
            )

            // Clamp the measured content height. When the content exceeds the
            // maximum the EditText scrolls internally, so the page must stay at
            // exactly the maximum to avoid extra bottom padding.
            when {
                textInputHeightPx <= 0 -> minHeight
                textInputHeightPx < minHeight -> minHeight
                textInputHeightPx > maxHeight -> maxHeight
                else -> textInputHeightPx
            }
        } else {
            // Bail out until the default row height has been measured.
            if (mTerminalToolbarDefaultHeight <= 0f) return
            extraKeysHeightPx(scaleFactor)
        }

        // Avoid redundant layout passes when the height does not change.
        if (layoutParams.height == newHeight) return

        layoutParams.height = newHeight
        terminalToolbarViewPager.layoutParams = layoutParams
    }

    fun toggleTerminalToolbar() {
        val terminalToolbarViewPager = terminalToolbarViewPager ?: return

        val showNow = mPreferences?.toogleShowTerminalToolbar() ?: false
        Logger.showToast(
            this,
            if (showNow) getString(R.string.msg_enabling_terminal_toolbar)
            else getString(R.string.msg_disabling_terminal_toolbar),
            true
        )
        terminalToolbarViewPager.visibility = if (showNow) View.VISIBLE else View.GONE
        if (showNow && isTerminalToolbarTextInputViewSelected) {
            findViewById<View>(R.id.terminal_toolbar_text_input).requestFocus()
        }
    }

    private fun saveTerminalToolbarTextInput(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) return

        val textInputView = findViewById<EditText>(R.id.terminal_toolbar_text_input)
        if (textInputView != null) {
            val textInput = textInputView.text.toString()
            if (textInput.isNotEmpty()) {
                savedInstanceState.putString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT, textInput)
            }
        }
    }

    @Suppress("MissingSuperCall")
    @SuppressLint("RtlHardcoded")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Back closes the assistant panel first, so reaching for the panel does not trap the user in
        // it (or exit the app by muscle memory). This is also the primary way to put the panel away
        // since the header's close button was removed — back is the affordance every Android user
        // already reaches for, and the swipe is still there for anyone who learned it. The controller
        // decides the order inside the panel: history first, then the panel itself.
        aiPanelController?.let { if (it.handleBack()) return }
        // Back closes the session panel next, so neither panel can trap the user or exit the app by
        // muscle memory.
        if (sessionListPanelController?.isVisible() == true) {
            sessionListPanelController?.hide()
            return
        }
        finishActivityIfNotFinishing()
    }

    fun finishActivityIfNotFinishing() {
        if (!this@TermuxActivity.isFinishing) {
            finish()
        }
    }

    /** Show a toast and dismiss the last one if still visible. */
    fun showToast(text: String?, longDuration: Boolean) {
        if (text.isNullOrEmpty()) return
        mLastToast?.cancel()
        mLastToast = Toast.makeText(
            this@TermuxActivity, text,
            if (longDuration) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
        )
        mLastToast?.setGravity(Gravity.TOP, 0, 0)
        mLastToast?.show()
    }

    /**
     * Long-press and the mouse's secondary button reach the overflow card, not a framework menu.
     *
     * These routes arrive through `ContextMenu` because that is what `TerminalView.showContextMenu()`
     * raises. Building rows into it would put the old framework menu back on screen next to the card,
     * so the callback refuses to populate anything and opens the card instead. `onContextItemSelected`
     * keeps only the two autofill entries, which nothing else offers.
     */
    override fun onCreateContextMenu(menu: ContextMenu, v: View, menuInfo: ContextMenuInfo?) {
        showTerminalMoreMenu()
    }

    override fun onContextItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            CONTEXT_MENU_AUTOFILL_USERNAME -> {
                mTerminalView.requestAutoFillUsername()
                true
            }
            CONTEXT_MENU_AUTOFILL_PASSWORD -> {
                mTerminalView.requestAutoFillPassword()
                true
            }
            else -> super.onContextItemSelected(item)
        }
    }

    /**
     * Shows the terminal's overflow card.
     *
     * Every route into the old context menu now comes here: the extra-keys MORE key, Ctrl+Alt+M, the
     * mouse's secondary button and `onCreateOptionsMenu`. The platform menu could not carry icons or a
     * card shape (see [com.termux.app.terminal.TerminalMoreMenu]), so the menu is one `PopupWindow`
     * hosting a Compose view instead, anchored to the bottom-end of the root.
     *
     * The popup is attached to the root relative layout rather than to the window, so it is positioned
     * relative to the terminal and disappears with the activity.
     */
    /**
     * Shows the terminal's overflow card.
     *
     * Every route into the old context menu comes here: the extra-keys MORE key, Ctrl+Alt+M, the
     * mouse's secondary button and `onCreateOptionsMenu`. The platform menu could not carry icons or a
     * card shape (see [com.termux.app.terminal.TerminalMoreMenu]).
     *
     * **The card is an overlay in the activity's own view tree, not a second window.** A `PopupWindow`
     * hosting a `ComposeView` was the first attempt and it crashed on the tap: the popup creates its own
     * window, the Compose view inside it has to resolve a lifecycle owner and a window context it does
     * not inherit the way an attached child does, and `WindowCompat` calls made by the theme then
     * address the wrong window. The two side panels solved the same problem already — they are
     * `FrameLayout` overlays added to `activity_termux_root_relative_layout` — so the menu follows them
     * instead of inventing a third approach.
     */
    fun showTerminalMoreMenu() {
        val session = currentSession ?: return
        hideTerminalMoreMenu()

        val parent = findViewById<android.view.ViewGroup>(R.id.activity_termux_root_relative_layout)
            ?: return

        val palette = currentPalette()
        val keepScreenOn = mTerminalView.keepScreenOn

        // Half a side panel wide, so the card reads as a menu beside the terminal rather than as a sheet
        // over it. Derived from the same rule the panels use rather than a dp constant, so it tracks
        // screen size and density the way they do — with a floor, because half a panel on a phone is
        // narrow enough to wrap a label to one character per line.
        val metrics = resources.displayMetrics
        val menuWidth = androidx.compose.ui.unit.Dp(
            com.termux.app.terminal.TerminalMoreMenuMetrics.widthDp(metrics.widthPixels, metrics.density),
        )

        // The host is a full-size transparent frame: it positions the card and acts as the dim layer.
        // It sits ABOVE the quick-input toolbar, so the card is never drawn over the keys — the one bar
        // that has to stay reachable while the menu is open. When the toolbar is hidden that rule simply
        // does not apply and the card drops to the bottom of the screen, which is the wanted behaviour.
        val toolbar = findViewById<android.view.View>(R.id.terminal_toolbar_view_pager)
        val overlay = FrameLayout(this).apply {
            layoutParams = android.widget.RelativeLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            ).apply {
                if (toolbar != null) {
                    addRule(android.widget.RelativeLayout.ABOVE, R.id.terminal_toolbar_view_pager)
                }
            }
            isClickable = true
            setOnClickListener { hideTerminalMoreMenu() }
        }

        val composeView = androidx.compose.ui.platform.ComposeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                // Bottom-end corner.
                Gravity.BOTTOM or Gravity.END,
            ).apply {
                // The gap to the screen edge lives here rather than inside the card: padding inside the
                // card's own modifier would sit outside its shape, making the visible surface narrower
                // than the width it was given.
                val inset = dp(12)
                setMargins(inset, inset, inset, inset)
            }
            setViewTreeLifecycleOwner(this@TermuxActivity)
            setViewTreeSavedStateRegistryOwner(this@TermuxActivity)
            setViewTreeViewModelStoreOwner(this@TermuxActivity)
            setContent {
                com.termux.app.terminal.TerminalMoreMenu(
                    items = com.termux.app.terminal.terminalMenuItems(
                        assistantAvailable = assistantUsableCache,
                        canKill = session.isRunning,
                        keepScreenOn = keepScreenOn,
                        onReset = {
                            hideTerminalMoreMenu()
                            onResetTerminalSession(session)
                        },
                        onKill = {
                            hideTerminalMoreMenu()
                            showKillSessionDialog(session)
                        },
                        onWakeLock = {
                            hideTerminalMoreMenu()
                            toggleKeepScreenOn()
                            // The menu is gone by the time the state changes, so the feedback cannot
                            // live in the row; a toast is the only place the user will see it.
                            showToast(
                                getString(
                                    if (mTerminalView.keepScreenOn) {
                                        R.string.terminal_menu_wake_lock_on
                                    } else {
                                        R.string.terminal_menu_wake_lock_off
                                    },
                                ),
                                false,
                            )
                        },
                        onSessions = {
                            hideTerminalMoreMenu()
                            toggleSessionListPanel()
                        },
                        onAssistant = {
                            hideTerminalMoreMenu()
                            toggleAssistantPanel()
                        },
                        onSettings = {
                            hideTerminalMoreMenu()
                            ActivityUtils.startActivity(
                                this@TermuxActivity,
                                Intent(
                                    this@TermuxActivity,
                                    com.termux.app.ui.settings.ComposeSettingsActivity::class.java,
                                ),
                            )
                        },
                    ),
                    palette = palette,
                    width = menuWidth,
                )
            }
        }

        overlay.addView(composeView)
        parent.addView(overlay)
        // Above the terminal and above both side panels, so it is never opened underneath one.
        overlay.bringToFront()
        terminalMoreMenu = overlay
    }

    /** Dismisses the overflow card if it is showing. */
    fun hideTerminalMoreMenu() {
        terminalMoreMenu?.let { overlay ->
            (overlay.parent as? android.view.ViewGroup)?.removeView(overlay)
        }
        terminalMoreMenu = null
    }

    /** Hook system menu to show the overflow card instead. */
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        showTerminalMoreMenu()
        return false
    }

    override fun onContextMenuClosed(menu: Menu) {
        super.onContextMenuClosed(menu)
        mTerminalView.onContextMenuClosed(menu)
    }

    private fun showKillSessionDialog(session: TerminalSession?) {
        if (session == null) return

        val b = AlertDialog.Builder(this)
        b.setIcon(android.R.drawable.ic_dialog_alert)
        b.setMessage(R.string.title_confirm_kill_process)
        b.setPositiveButton(android.R.string.yes) { dialog, _ ->
            dialog.dismiss()
            session.finishIfRunning()
        }
        b.setNegativeButton(android.R.string.no, null)
        b.show()
    }

    private fun onResetTerminalSession(session: TerminalSession?) {
        if (session == null) return

        val b = AlertDialog.Builder(this)
        b.setIcon(android.R.drawable.ic_dialog_alert)
        b.setMessage(R.string.title_confirm_reset_terminal)
        b.setPositiveButton(android.R.string.yes) { dialog, _ ->
            dialog.dismiss()
            session.reset()
            showToast(resources.getString(R.string.msg_terminal_reset), true)
            mTermuxTerminalSessionActivityClient?.onResetTerminalSession()
        }
        b.setNegativeButton(android.R.string.no, null)
        b.show()
    }

    private fun toggleKeepScreenOn() {
        if (mTerminalView.keepScreenOn) {
            mTerminalView.keepScreenOn = false
            mPreferences?.setKeepScreenOn(false)
        } else {
            mTerminalView.keepScreenOn = true
            mPreferences?.setKeepScreenOn(true)
        }
    }

    /**
     * For processes to access primary external storage, termux needs to be granted permissions
     * if targeting targetSdkVersion 30 (android 11) and running on sdk 30 (android 11) and higher.
     */
    fun requestStoragePermission(isPermissionCallback: Boolean) {
        Thread {
            val requestCode = if (isPermissionCallback) -1 else PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION

            if (PermissionUtils.checkAndRequestLegacyOrManageExternalStoragePermission(
                    this@TermuxActivity, requestCode, !isPermissionCallback
                )
            ) {
                if (isPermissionCallback) {
                    Logger.logInfoAndShowToast(
                        this@TermuxActivity, LOG_TAG,
                        getString(com.termux.shared.R.string.msg_storage_permission_granted_on_request)
                    )
                }
                TermuxInstaller.setupStorageSymlinks(this@TermuxActivity)
            } else {
                if (isPermissionCallback) {
                    Logger.logInfoAndShowToast(
                        this@TermuxActivity, LOG_TAG,
                        getString(com.termux.shared.R.string.msg_storage_permission_not_granted_on_request)
                    )
                }
            }
        }.start()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        Logger.logVerbose(
            LOG_TAG, "onActivityResult: requestCode: $requestCode, resultCode: $resultCode, " +
                "data: ${IntentUtils.getIntentString(data)}"
        )
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Logger.logVerbose(
            LOG_TAG, "onRequestPermissionsResult: requestCode: $requestCode, permissions: ${permissions.contentToString()}, " +
                "grantResults: ${grantResults.contentToString()}"
        )
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true)
        }
    }

    val navBarHeight: Int
        get() = mNavBarHeight

    val termuxActivityRootView: TermuxActivityRootView?
        get() = mTermuxActivityRootView

    val termuxActivityBottomSpaceView: View?
        get() = mTermuxActivityBottomSpaceView

    val extraKeysView: ExtraKeysView?
        get() = mExtraKeysView

    val termuxTerminalExtraKeys: TermuxTerminalExtraKeys?
        get() = mTermuxTerminalExtraKeys

    fun setExtraKeysView(extraKeysView: ExtraKeysView?) {
        mExtraKeysView = extraKeysView
    }

    val terminalToolbarViewPager: ViewPager?
        get() = findViewById(R.id.terminal_toolbar_view_pager)

    val terminalToolbarDefaultHeight: Float
        get() = mTerminalToolbarDefaultHeight

    val isTerminalViewSelected: Boolean
        get() = terminalToolbarViewPager?.currentItem == 0

    val isTerminalToolbarTextInputViewSelected: Boolean
        get() = terminalToolbarViewPager?.currentItem == 1

    fun termuxSessionListNotifyUpdated() {
        // The left session drawer is gone, and the panel that replaced it rebuilds its rows on every
        // show and on every session change, so there is nothing to push from here.
    }

    val isVisible: Boolean
        get() = mIsVisible

    val isOnResumeAfterOnCreate: Boolean
        get() = mIsOnResumeAfterOnCreate

    val isActivityRecreated: Boolean
        get() = mIsActivityRecreated

    val termuxService: TermuxService?
        get() = mTermuxService

    val terminalView: TerminalView
        get() = mTerminalView

    val termuxTerminalViewClient: TermuxTerminalViewClient?
        get() = mTermuxTerminalViewClient

    val termuxTerminalSessionClient: TermuxTerminalSessionActivityClient?
        get() = mTermuxTerminalSessionActivityClient

    val currentSession: TerminalSession?
        get() = mTerminalView.currentSession

    /**
     * Creates the [TerminalControl] instance bound to this activity's lifetime.
     *
     * The provider lambdas keep this class from holding an activity reference, so the control object
     * cannot outlive the activity and leak it.
     */
    private fun createTerminalControl() {
        terminalControlImpl = TerminalControlImpl(
            scope = lifecycleScope,
            sessionProvider = { mTerminalView.currentSession },
            sessionsProvider = {
                runCatching {
                    TermuxShellManager.getShellManager()
                        ?.mTermuxSessions
                        ?.map { it.terminalSession }
                        ?: emptyList()
                }.getOrDefault(emptyList())
            },
            selectSessionAction = { session ->
                mTermuxTerminalSessionActivityClient?.setCurrentSession(session)
            },
            // The cache directory is writable by the shell without a storage permission, which is what
            // makes the status-file sentinel reliable on a device that has granted nothing.
            sentinelDirProvider = { cacheDir },
        )
        terminalControlBacking = terminalControlImpl

        val notifier = commandCompletionNotifier ?: CommandCompletionNotifier(this).also {
            commandCompletionNotifier = it
        }
        terminalControlImpl?.stateListener = { sessionId, state, snapshot ->
            notifier.onStateChanged(
                sessionId = sessionId,
                sessionTitle = snapshot?.title.orEmpty(),
                state = state,
                snapshot = snapshot,
                nowMs = android.os.SystemClock.elapsedRealtime(),
                appVisible = mIsVisible,
            )
        }
        // A session that is not the current one changed what it is doing. The "session list updated"
        // callback only fires when sessions are created or removed, so without this a row for a session
        // running a build in the background kept whatever state it had when the panel was opened —
        // which is the mismatch between the row and the real state.
        terminalControlImpl?.sessionsChangedListener = {
            mTermuxTerminalSessionActivityClient?.onSessionStatesChanged()
        }
    }

    /** Thin strip above the terminal showing busy/exited state; hidden while idle. */
    private var terminalStatusView: com.termux.app.terminal.TerminalStatusView? = null



    private var statusJob: kotlinx.coroutines.Job? = null

    private fun startTerminalControl() {
        if (terminalControlImpl == null) createTerminalControl()
        terminalControlImpl?.start()
        startStatusStrip()
        installEdgeGestures()

        // Bind the optional assistant to the same terminal. This is the only coupling between the
        // terminal and the assistant; deleting the ai package turns it into a no-op.
        //
        // Bind whenever the assistant is enabled, not only when it is already fully configured, so
        // that turning it on in Settings while the activity is alive takes effect on the next resume.
        // Attachment is cheap and [AiAssistant.isAvailable] still gates whether it can be used.
        val aiConfig = com.termux.app.ai.AiConfig.get(this)
        if (aiConfig.enabled) {
            com.termux.app.ai.AiAssistant.attach(terminalControl, aiConfig, this)
        } else {
            com.termux.app.ai.AiAssistant.detach()
        }

        // The assistant may have been enabled or disabled while this activity was stopped, so the edge
        // exclusion is re-evaluated on every resume rather than once in onCreate.
        syncGestureExclusion()
    }

    private fun stopTerminalControl() {
        statusJob?.cancel()
        statusJob = null
        terminalStatusView?.hideStrip()
        terminalControlImpl?.stop()
    }

    /**
     * Keeps the status strip in sync with the live session state.
     *
     * Collected on the lifecycle scope so the subscription dies with the activity; without that, a
     * rotating device would leave several collectors writing to a stale view.
     */
    private fun startStatusStrip() {
        val view = findViewById<com.termux.app.terminal.TerminalStatusView>(
            R.id.terminal_status_view,
        ) ?: return
        terminalStatusView = view

        statusJob?.cancel()
        statusJob = lifecycleScope.launch {
            terminalControl.state.collect { state ->
                val title = currentSession?.let { it.mSessionName ?: it.title }
                val busyFor = (state as? com.termux.shared.terminal.TerminalState.Busy)?.let {
                    android.os.SystemClock.elapsedRealtime() - it.sinceMs
                }
                view.render(state, title, busyFor)
            }
        }
    }

    /**
     * Shows or hides the assistant panel.
     *
     * The panel is mounted as an overlay on top of the terminal rather than being part of the terminal
     * layout, so that enabling or deleting the assistant never affects terminal behaviour.
     */
    private fun toggleAssistantPanel(dragProgressPx: Float = 0f) {
        try {
            openAssistantPanel(dragProgressPx)
        } catch (e: Throwable) {
            // An optional feature must never take the terminal down with it. The failure is reported on
            // screen as well as to logcat, because diagnosing it otherwise requires adb access.
            Logger.logError(LOG_TAG, "Failed to open assistant panel: ${e.message}")
            Logger.logStackTraceWithMessage(LOG_TAG, "assistant panel failure", e)

            val detail = buildString {
                append(e::class.java.simpleName)
                e.message?.take(160)?.let { append(": ").append(it) }
            }
            Toast.makeText(this, detail, Toast.LENGTH_LONG).show()

            // Also keep a copy on disk so the full stack survives even if logcat is unavailable.
            runCatching {
                val report = java.io.File(filesDir, "assistant-panel-error.txt")
                report.writeText(
                    buildString {
                        appendLine("time: ${java.util.Date()}")
                        appendLine(e.toString())
                        e.stackTrace.forEach { appendLine("  at $it") }
                        var cause = e.cause
                        while (cause != null) {
                            appendLine("caused by: $cause")
                            cause.stackTrace.take(20).forEach { appendLine("  at $it") }
                            cause = cause.cause
                        }
                    },
                )
            }
        }
    }

    private fun openAssistantPanel(dragProgressPx: Float = 0f) {
        val config = com.termux.app.ai.AiConfig.get(this)
        if (!config.isUsable()) {
            Toast.makeText(this, R.string.assistant_not_configured, Toast.LENGTH_LONG).show()
            return
        }

        // The panel can only open when the assistant is bound to a live TerminalControl. Re-attach
        // here so that enabling the assistant from Settings while this activity is kept alive works
        // without requiring a restart.
        com.termux.app.ai.AiAssistant.attach(terminalControl, config, this)
        if (!com.termux.app.ai.AiAssistant.isAvailable()) {
            Toast.makeText(this, R.string.assistant_not_configured, Toast.LENGTH_LONG).show()
            return
        }

        val controller = aiPanelController ?: run {
            val container = ensureAiPanelContainer()
            val created = AiPanelController(
                lifecycleOwner = this,
                container = container,
                terminal = terminalControl,
                compact = aiPanelIsCompact,
                // Same source as the session panel: the assistant must not be a differently-coloured
                // window floating over the terminal it is talking about.
                paletteProvider = { currentPalette() },
            )
            aiPanelController = created
            created
        }

        if (controller.session() == null) {
            Toast.makeText(this, R.string.assistant_not_configured, Toast.LENGTH_LONG).show()
            return
        }
        // Re-apply the toolbar anchor: it may have been toggled since the container was created.
        alignAiPanelToToolbar()
        if (controller.isVisible()) controller.hide() else controller.show(dragProgressPx)
    }

    /** Creates the overlay container on first use. */
    private fun ensureAiPanelContainer(): FrameLayout {
        aiPanelContainer?.let { return it }

        // The panel is a side sheet, not a full-screen replacement: the assistant's purpose is to act on
        // the terminal, so the terminal must stay visible while reading replies. A full-width overlay
        // would force the user to close the panel to see what it did.
        val parent = findViewById<ViewGroup>(R.id.activity_termux_root_relative_layout)
            ?: findViewById<ViewGroup>(android.R.id.content)
            ?: error("no view group to host the assistant panel")

        val width = assistantPanelWidth()
        val container = FrameLayout(this)

        // The panel stops above the quick-input toolbar rather than covering it. That bar is how the user
        // types into the terminal at all, so a panel that hid it would force closing the assistant to
        // run the command it just proposed — the opposite of what the panel is for. Anchoring to the
        // toolbar's top edge keeps both live at once; when the toolbar is hidden the panel simply
        // extends to the bottom.
        val toolbar = findViewById<View>(R.id.terminal_toolbar_view_pager)
        val hasToolbar = toolbar != null && toolbar.visibility == View.VISIBLE

        val params: ViewGroup.LayoutParams = when (parent) {
            is android.widget.RelativeLayout ->
                android.widget.RelativeLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT)
                    .apply {
                        addRule(android.widget.RelativeLayout.ALIGN_PARENT_RIGHT)
                        when (com.termux.app.ai.PanelAnchor.bottom(hasToolbar)) {
                            com.termux.app.ai.PanelAnchor.Bottom.ABOVE_TOOLBAR ->
                                addRule(android.widget.RelativeLayout.ABOVE, R.id.terminal_toolbar_view_pager)
                            com.termux.app.ai.PanelAnchor.Bottom.SCREEN_BOTTOM ->
                                addRule(android.widget.RelativeLayout.ALIGN_PARENT_BOTTOM)
                        }
                    }
            is android.widget.LinearLayout ->
                android.widget.LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT)
            is FrameLayout ->
                FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT)
                    .apply { gravity = android.view.Gravity.END }
            else -> ViewGroup.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        container.layoutParams = params
        container.visibility = View.GONE
        // Transparent, not a coloured scrim: the panel draws its own rounded surface, and a filled
        // container would square off the corners behind it.
        container.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        container.isClickable = true
        container.isFocusable = true

        parent.addView(container)
        aiPanelContainer = container
        aiPanelIsCompact = width < dp(320)
        return container
    }

    /**
     * Re-anchors the panel above the quick-input toolbar.
     *
     * The toolbar can be shown or hidden while the panel is already mounted (the settings toggle and the
     * on-page switch both do it), so the rule has to be re-applied rather than decided once when the
     * container is created.
     */
    private fun alignAiPanelToToolbar() {
        val container = aiPanelContainer ?: return
        val parent = container.parent as? android.widget.RelativeLayout ?: return
        val params = container.layoutParams as? android.widget.RelativeLayout.LayoutParams ?: return

        val toolbar = findViewById<View>(R.id.terminal_toolbar_view_pager)
        val hasToolbar = toolbar != null && toolbar.visibility == View.VISIBLE

        params.removeRule(android.widget.RelativeLayout.ABOVE)
        params.removeRule(android.widget.RelativeLayout.ALIGN_PARENT_BOTTOM)
        when (com.termux.app.ai.PanelAnchor.bottom(hasToolbar)) {
            com.termux.app.ai.PanelAnchor.Bottom.ABOVE_TOOLBAR ->
                params.addRule(android.widget.RelativeLayout.ABOVE, R.id.terminal_toolbar_view_pager)
            com.termux.app.ai.PanelAnchor.Bottom.SCREEN_BOTTOM ->
                params.addRule(android.widget.RelativeLayout.ALIGN_PARENT_BOTTOM)
        }
        container.layoutParams = params
        parent.requestLayout()
    }

    /**
     * Width of the side panel.
     *
     * The panel sits beside the terminal rather than over it; see [com.termux.app.ai.PanelMetrics] for
     * the rule and the reasons behind its bounds.
     */
    private fun assistantPanelWidth(): Int = com.termux.app.ai.PanelMetrics.widthPx(
        screenWidthPx = resources.displayMetrics.widthPixels,
        density = resources.displayMetrics.density,
    )

    /**
     * Whether the assistant is configured well enough to open, cached.
     *
     * [com.termux.app.ai.AiConfig] reads through `EncryptedSharedPreferences`, which decrypts on each
     * field access. Asking it from `beginEdgeGesture` meant a synchronous decrypt — on the main thread,
     * inside `dispatchTouchEvent`, once per finger-down. That is the reason the right edge felt slower
     * to respond than the left: both edges use the same thresholds, but only one of them paid this cost
     * before the drag had even been scored.
     *
     * Refreshed when the activity resumes and whenever the assistant's settings may have changed, which
     * covers every way the answer can move while this activity exists.
     */
    @Volatile
    private var assistantUsableCache: Boolean = false

    private fun refreshAssistantUsableCache() {
        assistantUsableCache = runCatching {
            com.termux.app.ai.AiConfig.get(this).isUsable()
        }.getOrDefault(false)
    }

    /**
     * Offers both screen edges to their panels: left to the session list, right to the assistant.
     *
     * The observer is installed on the root view rather than the relative layout. A touch listener on a
     * parent is only consulted when no child consumes the event, and the terminal consumes every touch,
     * so the earlier listener never ran at all. [TermuxActivityRootView.dispatchTouchEvent] sees the
     * event first regardless of who ends up handling it.
     *
     * The observer never consumes anything: it watches the drag and opens the panel when it recognises
     * the gesture. Swallowing events would have to start at ACTION_DOWN, before the direction is known,
     * and would take the edge strip away from the terminal for scrolling and text selection.
     *
     * One observer serves both edges, because there is one event stream and two panels. Which edge a drag
     * belongs to is decided at ACTION_DOWN and remembered for the rest of the gesture, so a left-edge
     * drag is never scored against the assistant's thresholds or vice versa.
     *
     * The decision is made per event rather than once at startup, so enabling or disabling either panel
     * in Settings takes effect on the next swipe; while a panel is unavailable its edge is inspected and
     * ignored.
     */
    private fun installEdgeGestures() {
        val root = mTermuxActivityRootView ?: return

        val tapSlop = dp(ASSISTANT_EDGE_DOUBLE_TAP_SLOP_DP).toFloat()

        root.touchObserver = object : TermuxActivityRootView.TouchObserver {
            override fun onTouch(event: MotionEvent, rootWidth: Int) {
                if (rootWidth <= 0) return

                // This runs for every touch event in the app, including every MOVE of every scroll, so
                // the expensive questions ("is the assistant configured?", "is the service up?") are
                // asked once at the start of a gesture rather than on each event.
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    beginEdgeGesture(event.x, event.y, rootWidth)
                    return
                }

                val side = edgeGestureSide
                if (side == null) return

                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> handleEdgeDrag(side, event.x, event.y, tapSlop)

                    MotionEvent.ACTION_UP -> {
                        handleEdgeRelease(event, root, rootWidth, side, tapSlop)
                        edgeGestureSide = null
                    }

                    MotionEvent.ACTION_CANCEL -> {
                        assistantGestureMoved = false
                        edgeGestureSide = null
                    }
                }
            }
        }

        syncGestureExclusion()
    }

    /**
     * Scores a tracked drag against the panel that owns the edge it started on.
     *
     * Split out of the observer because the two panels measure the same shape of movement with their own
     * thresholds, and the nesting otherwise runs deeper than a reviewer can hold.
     */
    private fun handleEdgeDrag(side: PanelSide, x: Float, y: Float, tapSlop: Float) {
        val dx = x - assistantGestureStartX
        val dy = y - assistantGestureStartY
        // Any real movement disqualifies this gesture from being a tap, so a swipe that ends inside the
        // strip cannot also register as a double tap.
        if (kotlin.math.abs(dx) > tapSlop || kotlin.math.abs(dy) > tapSlop) {
            assistantGestureMoved = true
        }

        val open = if (side == PanelSide.LEFT) {
            sessionListPanel()?.shouldOpen(dx, dy) == true
        } else {
            com.termux.app.ai.EdgeSwipe.shouldOpen(
                dx,
                dp(ASSISTANT_EDGE_GESTURE_THRESHOLD_DP).toFloat(),
                dy,
                dp(ASSISTANT_EDGE_GESTURE_MAX_DRIFT_DP).toFloat(),
                ASSISTANT_EDGE_GESTURE_MIN_HORIZONTAL_RATIO,
            )
        }

        if (!open) return
        // Opening on the crossing rather than on release makes the panel appear while the finger is
        // still moving, which is what makes it feel deliberate. The distance already travelled is handed
        // to the controller so the slide resumes from where the finger is instead of from the edge.
        edgeGestureSide = null
        assistantEdgeTap = null
        if (side == PanelSide.LEFT) {
            toggleSessionListPanel(dragProgressPx = dx)
        } else {
            toggleAssistantPanel(dragProgressPx = dx)
        }
    }

    /**
     * Handles the end of a tracked edge drag.
     *
     * A tap that never moved may be the second half of a double tap. The shortcut stays the assistant's
     * only: a double tap on the left edge is the terminal's word-selection gesture, and the user needs it
     * there exactly as much as anywhere else in the body.
     */
    private fun handleEdgeRelease(
        event: MotionEvent,
        root: TermuxActivityRootView,
        rootWidth: Int,
        side: PanelSide,
        tapSlop: Float,
    ) {
        if (assistantGestureMoved || side != PanelSide.RIGHT) return

        val now = android.os.SystemClock.elapsedRealtime()
        val tap = com.termux.app.ai.EdgeSwipe.Tap(event.x, event.y, now)
        if (com.termux.app.ai.EdgeSwipe.isEdgeDoubleTap(
                assistantEdgeTap,
                tap,
                // The double tap stays confined to the narrow edge strip. A double tap is already a
                // terminal gesture (word selection), so widening its zone would make ordinary text
                // selection open the panel — the swipe zone is wide precisely because it has no such
                // conflict.
                edgeLeftX = (rootWidth - dp(ASSISTANT_EDGE_DOUBLE_TAP_WIDTH_DP)).toFloat(),
                slopPx = tapSlop,
                timeoutMs = ASSISTANT_EDGE_DOUBLE_TAP_TIMEOUT_MS,
            )
        ) {
            assistantEdgeTap = null
            toggleAssistantPanel()
        } else {
            assistantEdgeTap = tap
            // Expire the pending tap so a later unrelated tap is not paired with it.
            root.postDelayed({ assistantEdgeTap = null }, ASSISTANT_EDGE_DOUBLE_TAP_TIMEOUT_MS)
        }
    }

    /**
     * Decides which edge, if any, a new drag belongs to.
     *
     * The two zones can overlap on a narrow window, so the nearer edge wins rather than the first one
     * checked: a drag that starts 10dp from the left opens the session list even on a screen where the
     * assistant's 56dp zone also reaches that far.
     *
     * Both panels are measured against their own thresholds, so a drag is only ever scored against the
     * edge it started on.
     */
    private fun beginEdgeGesture(
        startX: Float,
        startY: Float,
        rootWidth: Int,
    ) {
        assistantGestureStartX = startX
        assistantGestureStartY = startY
        assistantGestureMoved = false
        edgeGestureSide = null

        val assistantWanted = com.termux.app.ai.EdgeSwipe.startsInEdgeZone(
            startX = startX,
            rootWidthPx = rootWidth,
            innerWidthPx = dp(ASSISTANT_EDGE_GESTURE_INNER_DP).toFloat(),
        ) && aiPanelController?.isVisible() != true && assistantUsableCache

        val sessionPanel = sessionListPanel()
        val sessionWanted = sessionPanel != null &&
            sessionPanel.wantsEdgeGesture(startX, rootWidth) &&
            !sessionPanel.isVisible() &&
            termuxService != null

        val side = when {
            assistantWanted && sessionWanted ->
                if (startX <= rootWidth - startX) {
                    PanelSide.LEFT
                } else {
                    PanelSide.RIGHT
                }
            assistantWanted -> PanelSide.RIGHT
            sessionWanted -> PanelSide.LEFT
            else -> null
        } ?: return

        edgeGestureSide = side
    }

    /**
     * Claims or releases both screen edges, depending on which panels are in use.
     *
     * The exclusion is what lets a swipe be seen at all under gesture navigation, but claiming an edge
     * means the system Back gesture no longer starts there. The left edge is always claimed for the
     * session panel; the right only once the assistant is configured, since an assistant the user never
     * enabled should not quietly make Back unreliable.
     *
     * Called on every resume as well, so enabling the assistant in Settings takes effect without a
     * restart.
     */
    private fun syncGestureExclusion() {
        val root = mTermuxActivityRootView ?: return
        refreshAssistantUsableCache()
        // Claimed whenever the assistant entry is switched on, even before it is fully configured.
        //
        // The exclusion used to be released entirely while the assistant was unusable, which handed the
        // whole right edge back to the system Back gesture. The left edge has no such condition —
        // `termuxService != null` is effectively permanent — so the two edges behaved differently for a
        // user who had turned the assistant on and not yet filled in the form, which is precisely when
        // they are most likely to be opening settings.
        val enabled = runCatching {
            com.termux.app.ai.AiConfig.get(this).enabled
        }.getOrDefault(false)
        root.gestureExclusionWidth = if (enabled) dp(SideEdgeGesture.EXCLUSION_WIDTH_DP) else 0
        root.gestureExclusionWidthLeft = dp(SideEdgeGesture.EXCLUSION_WIDTH_DP)
    }

    /**
     * Shows or hides the session list panel.
     *
     * Replaces the session list dialog. The panel is an overlay beside the terminal rather than a window
     * over it, so the list survives the session switch it causes — which is the point of opening it.
     */
    fun toggleSessionListPanel(dragProgressPx: Float = 0f) {
        val controller = sessionListPanel() ?: return
        // Re-apply the toolbar anchor: the toolbar can be toggled from settings while the panel is
        // mounted, and a panel over it would hide the only way to type into the terminal.
        alignSessionPanelToToolbar()
        if (controller.isVisible()) controller.hide() else controller.show(dragProgressPx)
    }

    /**
     * Sizes the session overlay so it stops above the quick-input toolbar.
     *
     * Evaluated per show rather than once at creation, because the toolbar can be hidden or shown in
     * Settings while the panel is mounted, and a scrim over it would hide the only way to type.
     *
     * The height is set explicitly instead of relying on an ABOVE rule. The overlay is the scrim as well as
     * the sheet's host, so it spans the full width, and a full-width child is exactly the case where
     * MATCH_PARENT height plus a rule is least predictable — it can be measured against the parent and end
     * up drawn over its anchor. Asking for a pixel count removes the question, and guarantees the dim never
     * falls on the toolbar, which is the part that actually matters.
     */
    private fun alignSessionPanelToToolbar() {
        val container = sessionPanelContainer ?: return
        val params = container.layoutParams as? android.widget.RelativeLayout.LayoutParams ?: return
        val toolbar = findViewById<View>(R.id.terminal_toolbar_view_pager)
        val root = findViewById<View>(R.id.activity_termux_root_relative_layout)

        val bottom = if (toolbar != null && toolbar.visibility == View.VISIBLE && toolbar.top > 0) {
            toolbar.top
        } else {
            root?.height?.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        }

        // Pinned to the top rather than the bottom: `bottom` is measured as an offset from the root's top
        // edge (a child's View.top is parent-relative), and a bottom-aligned view of that height would land
        // at the wrong end of the band whenever the root is not exactly as tall as the offset.
        params.removeRule(android.widget.RelativeLayout.ABOVE)
        params.removeRule(android.widget.RelativeLayout.ALIGN_PARENT_BOTTOM)
        params.addRule(android.widget.RelativeLayout.ALIGN_PARENT_TOP)
        params.height = bottom
        container.layoutParams = params
    }

    /**
     * The panel controller, created on first use so a user who never opens it pays nothing.
     *
     * The listener is re-attached on every call: the client is created in [onCreate] but the panel can be
     * built before the service binds, and a panel left without a listener shows an empty list forever
     * rather than failing loudly.
     */
    private fun sessionListPanel(): SessionListPanelController? {
        sessionListPanelController?.let {
            mTermuxTerminalSessionActivityClient?.attachSessionListPanel(it)
            return it
        }
        val container = ensureSessionPanelContainer() ?: return null
        val created = SessionListPanelController(
            context = this,
            container = container,
            side = PanelSide.LEFT,
            panelWidthPx = sessionPanelWidthPx,
            // Resolved lazily on every refresh: the terminal can be recoloured while the panel is
            // mounted, by a theme change or by a program issuing OSC 4/10/11.
            paletteProvider = { currentPalette() },
        )
        // The client owns the rows and the actions, so it is the listener; handing it the controller back
        // lets a session change refresh the panel without the activity in the loop.
        mTermuxTerminalSessionActivityClient?.attachSessionListPanel(created)
        sessionListPanelController = created
        return created
    }

    /**
     * Creates the container the session panel slides in.
     *
     * A full-size transparent frame holding an edge-anchored sheet, added to the root relative layout so
     * it can be aligned above the quick-input toolbar the way the assistant is. That bar is the only way
     * to type into the terminal, and a panel over it would force a dismissal before the user could act on
     * what the list just showed.
     *
     * The container rather than the panel is what gets the relative rules, because a RelativeLayout
     * ignores rules on a grandchild: the sheet inside the frame is sized by the frame.
     */
    private fun ensureSessionPanelContainer(): FrameLayout? {
        sessionPanelContainer?.let { return it }
        val parent = findViewById<android.view.ViewGroup>(R.id.activity_termux_root_relative_layout)
            ?: findViewById<android.view.ViewGroup>(android.R.id.content)
            ?: return null

        val width = SessionPanelMetrics.widthPx(
            resources.displayMetrics.widthPixels,
            resources.displayMetrics.density,
        )

        // Full width, not the sheet's width: the container is also the scrim. A tap beside the panel means
        // "get out of the way", and a container that stopped at the panel's edge could not see it. The
        // sheet is mounted inside at its own measured width.
        val container = FrameLayout(this).apply {
            visibility = View.GONE
            isClickable = true
            isFocusable = true
        }

        sessionPanelWidthPx = width

        val params = android.widget.RelativeLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
        ).apply {
            // START, not LEFT: the panel belongs on the leading edge, which is the right one in an RTL
            // locale, and it keeps the build lint-clean without a suppression.
            addRule(android.widget.RelativeLayout.ALIGN_PARENT_START)
            addRule(android.widget.RelativeLayout.ALIGN_PARENT_BOTTOM)
        }
        container.layoutParams = params
        parent.addView(container)
        sessionPanelContainer = container
        // Adding a view puts it on top, and this one spans the screen: left above the assistant's container
        // it would swallow every tap meant for the assistant panel and close the session panel instead. The
        // assistant's own container is only as wide as its sheet, so raising it costs nothing.
        aiPanelContainer?.bringToFront()
        return container
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    /**
     * The palette every piece of chrome should paint itself with.
     *
     * Only the terminal's background is read: it decides between the two fixed palettes. Derived from
     * the live emulator rather than the selected theme so an OSC 11 background change is picked up.
     * Falls back to the dark palette while there is no session, which is the colour of a terminal
     * that has not started yet.
     */
    fun currentPalette(): com.termux.shared.theme.TermuxUiColorScheme.Scheme =
        com.termux.app.terminal.TerminalPalette.fromEmulatorColors(
            currentSession?.emulator?.mColors?.mCurrentColors
        ) ?: com.termux.app.terminal.TerminalPalette.fallback

    val preferences: TermuxAppSharedPreferences?
        get() = mPreferences

    val properties: TermuxAppSharedProperties?
        get() = mProperties

    private fun registerTermuxActivityBroadcastReceiver() {
        val intentFilter = IntentFilter()
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH)
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE)
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS)

        // Android 14+ (API 34+) requires specifying RECEIVER_NOT_EXPORTED for internal receivers
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mTermuxActivityBroadcastReceiver, intentFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(mTermuxActivityBroadcastReceiver, intentFilter)
        }
    }

    private fun unregisterTermuxActivityBroadcastReceiver() {
        unregisterReceiver(mTermuxActivityBroadcastReceiver)
    }

    private fun fixTermuxActivityBroadcastReceiverIntent(intent: Intent?) {
        if (intent == null) return

        val extraReloadStyle = intent.getStringExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE)
        if ("storage" == extraReloadStyle) {
            intent.removeExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE)
            intent.action = TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS
        }
    }

    inner class TermuxActivityBroadcastReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent == null) return

            if (mIsVisible) {
                fixTermuxActivityBroadcastReceiverIntent(intent)

                when (intent.action) {
                    TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH -> {
                        Logger.logDebug(LOG_TAG, "Received intent to notify app crash")
                        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(context, LOG_TAG)
                    }
                    TERMUX_ACTIVITY.ACTION_RELOAD_STYLE -> {
                        Logger.logDebug(LOG_TAG, "Received intent to reload styling")
                        reloadActivityStyling(intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, true))
                    }
                    TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS -> {
                        Logger.logDebug(LOG_TAG, "Received intent to request storage permissions")
                        requestStoragePermission(false)
                    }
                }
            }
        }
    }

    private fun reloadActivityStyling(recreateActivity: Boolean) {
        if (mProperties != null) {
            reloadProperties()

            mExtraKeysView?.let { view ->
                view.setButtonTextAllCaps(mProperties?.shouldExtraKeysTextBeAllCaps() == true)
                view.reload(mTermuxTerminalExtraKeys?.getExtraKeysInfo(), mTerminalToolbarDefaultHeight)
            }

            // The UI no longer follows the system light/dark toggle.
        }

        // "Show toolbar" is a switch on the settings screen, and settings cannot reach this view any other
        // way: it was set once in `onCreate` from the stored value and never re-read, so flipping it did
        // nothing until the app restarted. Worse, the restart was the only way to get the menu back — the
        // toolbar's MORE key was the only touch route into settings — so the switch could strand a user.
        // It is re-applied here, on the same reload every other setting goes through.
        applyTerminalToolbarVisibility()

        setMargins()
        setTerminalToolbarHeight()

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this)

        mTermuxTerminalSessionActivityClient?.onReloadActivityStyling()
        mTermuxTerminalViewClient?.onReloadActivityStyling()

        if (recreateActivity) {
            Logger.logDebug(LOG_TAG, "Recreating activity")
            this@TermuxActivity.recreate()
        }
    }

    /**
     * Shows or hides the toolbar pager from the stored preference.
     *
     * Separate from [toggleTerminalToolbar] because that one *flips* the value; this one applies whatever
     * is currently stored, which is what a reload needs.
     */
    private fun applyTerminalToolbarVisibility() {
        val pager = terminalToolbarViewPager ?: return
        val visible = mPreferences?.shouldShowTerminalToolbar() == true
        val newVisibility = if (visible) View.VISIBLE else View.GONE
        if (pager.visibility == newVisibility) return

        pager.visibility = newVisibility
        // The terminal view is laid out above the pager, so its height has to follow the change: without
        // this the terminal keeps the space the toolbar no longer occupies and scrolls under it.
        if (visible) {
            setTerminalToolbarHeight()
        }
    }


    companion object {
        private const val CONTEXT_MENU_AUTOFILL_USERNAME = 11
        private const val CONTEXT_MENU_AUTOFILL_PASSWORD = 2

        /**
         * The gesture tuning, shared with the session list panel.
         *
         * These used to be four constants here and four independent copies in
         * `SessionListPanelController`, with nothing tying the pairs together. They matched by luck, not
         * by construction; a change to one side left the other behind, which is what "the right edge is
         * harder to trigger than the left" was. Both now read [com.termux.app.terminal.SideEdgeGesture],
         * so there is only one set of numbers to change and no second copy to forget.
         */
        private val ASSISTANT_EDGE_GESTURE_WIDTH_DP = SideEdgeGesture.EXCLUSION_WIDTH_DP
        private val ASSISTANT_EDGE_GESTURE_INNER_DP = SideEdgeGesture.EDGE_ZONE_DP.toInt()
        private val ASSISTANT_EDGE_GESTURE_MIN_HORIZONTAL_RATIO =
            SideEdgeGesture.MAX_VERTICAL_TO_HORIZONTAL
        private val ASSISTANT_EDGE_GESTURE_THRESHOLD_DP = SideEdgeGesture.OPEN_THRESHOLD_DP.toInt()
        private val ASSISTANT_EDGE_GESTURE_MAX_DRIFT_DP = SideEdgeGesture.MAX_DRIFT_DP.toInt()

        private val SESSION_LIST_EDGE_GESTURE_WIDTH_DP = SideEdgeGesture.EXCLUSION_WIDTH_DP

        /**
         * Width of the strip that accepts the double-tap shortcut, in dp.
         *
         * Kept narrow while the swipe zone grew. A double tap is already the terminal's word-selection
         * gesture, so widening this one to match the swipe zone would make selecting a word near the
         * right edge open the panel instead. The swipe has no such conflict, which is why only it is
         * wide.
         */
        private const val ASSISTANT_EDGE_DOUBLE_TAP_WIDTH_DP = 20

        /** Maximum distance between the two taps of an edge double tap. */
        private const val ASSISTANT_EDGE_DOUBLE_TAP_SLOP_DP = 48

        /**
         * Maximum gap between the two taps of an edge double tap.
         *
         * Longer than the platform's 300ms double-tap window: this gesture has to be discoverable and is
         * not competing with a text-selection double tap inside the terminal body.
         */
        private const val ASSISTANT_EDGE_DOUBLE_TAP_TIMEOUT_MS = 400L

        private const val ARG_TERMINAL_TOOLBAR_TEXT_INPUT = "terminal_toolbar_text_input"
        private const val ARG_ACTIVITY_RECREATED = "activity_recreated"

        /**
         * Height bounds for the text input page, in dp.
         *
         * The hard minimum can never be undercut: it must fit the 40dp send
         * button plus the container's vertical padding (6dp top + 6dp bottom).
         *
         * The maximum is a safety net only. The real height comes from measuring
         * the visible lines, which is capped at the EditText's own maxLines, so
         * reaching this value never leaves dead space below the input.
         */
        private const val TEXT_INPUT_HARD_MIN_HEIGHT_DP = 52f
        private const val TEXT_INPUT_MAX_HEIGHT_DP = 140f

        private const val LOG_TAG = "TermuxActivity"

        @JvmStatic
        fun updateTermuxActivityStyling(context: Context, recreateActivity: Boolean) {
            val stylingIntent = Intent(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE)
            stylingIntent.putExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, recreateActivity)
            context.sendBroadcast(stylingIntent)
        }

        @JvmStatic
        fun startTermuxActivity(context: Context) {
            ActivityUtils.startActivity(context, newInstance(context))
        }

        @JvmStatic
        fun newInstance(context: Context): Intent {
            val intent = Intent(context, TermuxActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            return intent
        }
    }
}
