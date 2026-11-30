package com.termux.app.ai

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import com.termux.R
import com.termux.shared.logger.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes the conversation to a file the user chooses.
 *
 * Uses the Storage Access Framework rather than a share sheet, and rather than a fixed directory. The
 * distinction matters: "export" means *keep this*, so the file has to end up somewhere the user picked
 * and can find again. A share sheet asks who to send it to; a hardcoded directory either needs a
 * storage permission or hides the file somewhere only `ls` reveals.
 *
 * SAF also means no permission is required at all — `ACTION_CREATE_DOCUMENT` has existed since API 19
 * and the provider owns the write — which matters on the minSdk 24 / targetSdk 28 range this app
 * supports, where scoped storage rules differ across the range.
 *
 * The launcher is registered once, on construction, and owned by the controller rather than by the
 * Compose tree. `rememberLauncherForActivityResult` would need an `ActivityResultRegistryOwner`, and
 * several panel tests mount the panel into a bare `FrameLayout` that has none — the export feature
 * would then crash unrelated rendering tests.
 */
class ChatExporter(
    private val activity: ComponentActivity,
    private val scope: CoroutineScope,
) {

    companion object {
        private const val LOG_TAG = "ChatExporter"
        private const val MIME_JSON = "application/json"

        /** Identifies this panel's picker in the activity's result registry. */
        private const val REGISTRY_KEY = "termux.assistant.export"
    }

    /** Supplies the document at the moment the picker returns, so the file reflects what was on screen. */
    private var pendingDocument: (() -> String)? = null

    /** Supplies the suggested filename, which the picker shows but the user can override. */
    private var pendingName: String = ""

    /** Cached launcher; see [launcher]. */
    private var createDocumentLauncher: ActivityResultLauncher<String>? = null

    /**
     * The picker launcher, registered against the activity's registry on first use.
     *
     * **Not** `registerForActivityResult`. That overload is lifecycle-bound and throws
     *
     *     LifecycleOwner ... is attempting to register while current state is RESUMED.
     *     LifecycleOwners must call register before they are STARTED.
     *
     * whenever it is called after STARTED. Both places this class could plausibly register — the field
     * initialiser, since the controller is built during `onResume`, and the first export, since the user
     * is looking at a resumed panel — are therefore forbidden. Deferring the call did not fix it; it hit
     * the same wall and reported it as "no app available", which sent the user looking for a file manager
     * they already had.
     *
     * The keyed `register(key, contract, callback)` overload on [ActivityResultRegistry] takes no
     * `LifecycleOwner` and performs no state check, so it works at any point.
     *
     * The key carries a per-instance suffix because `unregister` is internal to androidx.activity and
     * cannot be called from here. A panel that is disposed and recreated would otherwise register over
     * its own entry; a unique key makes the old entry unreachable and harmless instead. The leak is one
     * small registry entry per panel recreation, which is bounded by how often the user opens the
     * assistant.
     */
    private fun launcher(): ActivityResultLauncher<String> {
        createDocumentLauncher?.let { return it }
        val contract = ActivityResultContracts.CreateDocument(MIME_JSON)
        val launcher = activity.activityResultRegistry.register(
            REGISTRY_KEY + instanceSuffix,
            contract,
        ) { uri: android.net.Uri? -> writeTo(uri) }
        createDocumentLauncher = launcher
        return launcher
    }

    /** Distinguishes this exporter's registry entry from any previous one. */
    private val instanceSuffix: String = java.util.UUID.randomUUID().toString().take(8)

    /**
     * Drops this exporter's state.
     *
     * Does not unregister: `ActivityResultRegistry.unregister` is internal to androidx.activity. The
     * per-instance key means a retired entry can never be hit again, so the only cost of leaving it is a
     * small map entry until the activity is destroyed.
     */
    fun dispose() {
        createDocumentLauncher = null
        clearPending()
    }

    /**
     * Opens the system file picker.
     *
     * @param suggestedName the filename to prefill.
     * @param document called once the user has confirmed a destination, to produce the file contents.
     */
    fun launch(suggestedName: String, document: () -> String) {
        pendingName = suggestedName
        pendingDocument = document
        val launcher = runCatching { launcher() }.getOrElse { error ->
            // Registration itself failed. Reported separately from a missing picker: they have different
            // causes and telling the user their phone lacks a file manager when the app is at fault is
            // exactly the mistake this message made before.
            Logger.logError(LOG_TAG, "could not register the document picker: ${error.message}")
            toast(activity.getString(R.string.assistant_export_failed_setup))
            clearPending()
            return
        }
        runCatching { launcher.launch(suggestedName) }
            .onFailure { error ->
                // Now it really is the launch: no DocumentsUI, or the activity went away.
                Logger.logError(LOG_TAG, "could not open the file picker: ${error.message}")
                toast(activity.getString(R.string.assistant_export_failed_no_picker))
                clearPending()
            }
    }

    /**
     * The document name for an export started now.
     *
     * Minute precision, not seconds: two exports within the same minute are the same intention in
     * practice, and the picker appends a suffix rather than overwriting.
     */
    fun suggestedName(nowMs: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(nowMs))
        return "termux-assistant-$stamp.json"
    }

    private fun writeTo(uri: Uri?) {
        val document = pendingDocument
        // Captured before clearing, so the confirmation names the file that was actually written.
        val name = pendingName
        clearPending()

        // A null uri is a cancel. Deliberately silent: cancelling is an explicit act and does not need
        // to be announced back to the user.
        if (uri == null || document == null) return

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val body = document()
                    // A provider that refuses the write returns null here rather than throwing.
                    val stream = activity.contentResolver.openOutputStream(uri)
                        ?: error("the provider refused to open the file for writing")
                    stream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    body.length
                }
            }
            result.fold(
                onSuccess = {
                    Logger.logDebug(LOG_TAG, "exported $it bytes")
                    // The filename, not the full path: the app does not reliably know where a document
                    // provider put it — a cloud provider's local path is meaningless to the user.
                    toast(activity.getString(R.string.assistant_export_saved, name))
                },
                onFailure = {
                    Logger.logError(LOG_TAG, "export failed: ${it.message}")
                    toast(activity.getString(R.string.assistant_export_failed, it.message.orEmpty()))
                },
            )
        }
    }

    private fun clearPending() {
        pendingDocument = null
    }

    private fun toast(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    }
}
