package com.termux.app.ai

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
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
    }

    /** Supplies the document at the moment the picker returns, so the file reflects what was on screen. */
    private var pendingDocument: (() -> String)? = null

    /** Supplies the suggested filename, which the picker shows but the user can override. */
    private var pendingName: String = ""

    /**
     * Registered on first use, not on construction.
     *
     * `registerForActivityResult` throws if the owner is already past STARTED, and this class is built
     * from a controller that is itself created during `onResume` — so registering eagerly crashed every
     * caller, including several existing mount tests. Deferring to the first export means registration
     * happens while the activity is idle between events rather than during a lifecycle callback.
     *
     * By-value with a null-initialised backing field: the getter registers once and caches.
     */
    private var createDocumentLauncher: androidx.activity.result.ActivityResultLauncher<String>? = null

    private fun launcher(): androidx.activity.result.ActivityResultLauncher<String> {
        createDocumentLauncher?.let { return it }
        val launcher = activity.registerForActivityResult(
            ActivityResultContracts.CreateDocument(MIME_JSON),
        ) { uri -> writeTo(uri) }
        createDocumentLauncher = launcher
        return launcher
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
        runCatching { launcher().launch(suggestedName) }
            .onFailure {
                // No document provider installed, the activity is gone, or it is in a lifecycle state
                // that forbids registration. Reported rather than swallowed: a button that silently
                // does nothing is indistinguishable from a broken one.
                Logger.logError(LOG_TAG, "could not open the file picker: ${it.message}")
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
