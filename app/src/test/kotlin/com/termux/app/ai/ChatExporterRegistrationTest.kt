package com.termux.app.ai

import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for the picker's registration.
 *
 * The bug these exist for: export showed **"No app available to choose a file location"** on a device
 * that has a perfectly good file manager. The message was a lie — the launch never happened, because
 * registering the launcher had thrown first:
 *
 *     LifecycleOwner ... is attempting to register while current state is RESUMED.
 *     LifecycleOwners must call register before they are STARTED.
 *
 * `registerForActivityResult` is lifecycle-bound, and both points where this code could register are
 * after STARTED: the controller is built during `onResume`, and the user taps export on a resumed panel.
 * Deferring registration to the tap did not help, because a tap happens while resumed too.
 *
 * The fix registers against `ActivityResultRegistry` with an explicit key, which has no lifecycle
 * requirement. These tests pin that, and pin that the failure is not reported as a missing app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ChatExporterRegistrationTest {

    private fun resumedActivity(): ComponentActivity {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        // The whole point: registration has to work in exactly this state.
        assertEquals(Lifecycle.State.RESUMED, activity.lifecycle.currentState)
        return activity
    }

    @Test
    fun `registering the picker on a resumed activity does not throw`() {
        // This is the crash that produced the misleading message. It must not throw.
        val activity = resumedActivity()
        val registry: ActivityResultRegistry = activity.activityResultRegistry

        val launcher = registry.register(
            "test.picker",
            ActivityResultContracts.CreateDocument("application/json"),
        ) { _ -> }

        assertNotNull("the launcher must be usable", launcher)
    }

    @Test
    fun `the lifecycle-bound overload is what fails, which is why it is not used`() {
        // Documents the constraint rather than the fix: if androidx ever relaxes this, the chosen
        // approach is still valid, but this test would need revisiting rather than silently passing.
        val activity = resumedActivity()
        val threw = runCatching {
            activity.registerForActivityResult(
                ActivityResultContracts.CreateDocument("application/json"),
            ) { _ -> }
        }.isFailure

        assertTrue(
            "registerForActivityResult is expected to refuse a RESUMED owner; if this now succeeds, " +
                "the reason for using ActivityResultRegistry directly has gone away",
            threw,
        )
    }

    @Test
    fun `two engines can register under different keys without colliding`() {
        // The panel can be disposed and recreated. `unregister` is internal to androidx.activity, so the
        // key carries a per-instance suffix instead; this is what makes that safe.
        val activity = resumedActivity()
        val registry = activity.activityResultRegistry

        val first = registry.register("export.a", ActivityResultContracts.CreateDocument("application/json")) { }
        val second = registry.register("export.b", ActivityResultContracts.CreateDocument("application/json")) { }

        assertNotNull(first)
        assertNotNull(second)
    }

    @Test
    fun `the export failure messages distinguish setup from a missing app`() {
        // "No app available to choose a file location" on a phone that has DocumentsUI is worse than a
        // vague error: it sends the user looking for something they already installed. The two causes
        // now have separate strings.
        val activity = resumedActivity()
        val noPicker = activity.getString(com.termux.R.string.assistant_export_failed_no_picker)
        val setup = activity.getString(com.termux.R.string.assistant_export_failed_setup)

        assertTrue("the setup failure must say so: $setup", setup.isNotBlank())
        assertTrue(
            "the two failures must be distinguishable: '$setup' vs '$noPicker'",
            setup != noPicker,
        )
    }
}
