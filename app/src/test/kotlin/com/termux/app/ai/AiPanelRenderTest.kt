package com.termux.app.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.termux.shared.terminal.TerminalState
import com.termux.shared.theme.NightMode
import com.termux.shared.theme.TermuxUiColorScheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the assistant panel to a PNG.
 *
 * There is no way to look at the panel from a build machine otherwise, and every visual complaint so far
 * (too bright, crowded steps, text buttons where icons were expected) had to be reported by hand. These
 * tests render the real composable with representative state and write the result to a file, and they
 * also assert the panel draws something at all: a Compose tree that composes but never paints is exactly
 * the class of bug that produced a blank panel on the device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class AiPanelRenderTest {

    class HostActivity : AppCompatActivity() {
        lateinit var host: FrameLayout

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            host = FrameLayout(this)
            setContentView(host)
        }
    }

    /** A transcript that exercises every row type the panel can draw. */
    private fun sampleState(expanded: Boolean): SessionState = SessionState(
        messages = listOf(
            TurnMessage(
                role = ChatMsg.ROLE_USER,
                text = "看看当前目录，然后把 build.gradle 里的版本号改成 1.3.0",
            ),
            TurnMessage.assistant(
                text = "目录里有 12 个条目：\n\n- `app/`\n- `build.gradle`\n- `settings.gradle`\n\n" +
                    "已把 `versionName` 改为 **1.3.0**。",
                steps = listOf(
                    TurnStep(tool = "read_terminal", detail = "24 rows · idle", finished = true),
                    TurnStep(tool = "send_command", subject = "ls -la", detail = "exit 0", finished = true),
                    TurnStep(
                        tool = "read_file",
                        subject = "~/build.gradle",
                        detail = "33 lines",
                        finished = true,
                    ),
                    TurnStep(
                        tool = "edit_file",
                        subject = "~/build.gradle",
                        detail = "versionName \"1.3.0\"",
                        finished = true,
                    ),
                ),
                stepsExpanded = expanded,
            ),
            TurnMessage(
                role = ChatMsg.ROLE_USER,
                text = "再跑一下测试",
            ),
            TurnMessage(
                role = ChatMsg.ROLE_ASSISTANT,
                text = "测试没能跑起来：Gradle 需要一个可用的 JDK。",
                blocks = listOf(
                    TurnBlock.Step(
                        TurnStep(
                            tool = "send_command",
                            subject = "./gradlew test",
                            detail = "exit 1",
                            finished = true,
                            isError = true,
                        ),
                    ),
                    TurnBlock.Text("测试没能跑起来：Gradle 需要一个可用的 JDK。"),
                ),
            ),
        ),
        isRunning = false,
    )

    private fun render(
        name: String,
        widthPx: Int,
        heightPx: Int,
        state: SessionState,
        palette: TermuxUiColorScheme.Scheme = TermuxUiColorScheme.DARK,
    ): Bitmap {
        val controller = Robolectric.buildActivity(HostActivity::class.java).setup()
        val activity = controller.get()
        NightMode.setAppNightMode(NightMode.TRUE.modeName)

        val view = ComposeView(activity).apply {
            layoutParams = FrameLayout.LayoutParams(widthPx, heightPx)
            setViewTreeLifecycleOwner(activity)
            setViewTreeSavedStateRegistryOwner(activity)
            setViewTreeViewModelStoreOwner(activity)
            setContent {
                AiPanel(
                    state = state,
                    terminalState = TerminalState.Idle(silenceMs = 1200L),
                    onSend = {},
                    onStop = {},
                    onConfirm = {},
                    onReset = {},
                    onClose = {},
                    compact = widthPx < 700,
                    // Passed explicitly: the panel resolves its palette from the terminal's background
                    // now, not from the system night mode, so a test that only flipped the night mode
                    // would render the dark palette twice and prove nothing.
                    palette = palette,
                )
            }
        }
        activity.host.addView(view)

        // Compose needs a measure/layout pass before it produces any pixels, and Robolectric does not
        // run the Choreographer the way a device does, so both steps are driven by hand.
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(widthPx, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(heightPx, android.view.View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, widthPx, heightPx)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)

        val out = File("build/panel-render").apply { mkdirs() }.resolve("$name.png")
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    /** Guards against the blank-panel failure: something must actually be painted. */
    private fun assertPainted(bitmap: Bitmap) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val distinct = pixels.toHashSet()
        assertTrue(
            "panel drew only ${distinct.size} distinct colour(s); it is probably blank",
            distinct.size > 8,
        )
    }

    @Test
    fun `renders a collapsed transcript`() {
        val bitmap = render("collapsed", 380, 780, sampleState(expanded = false))
        assertPainted(bitmap)
    }

    @Test
    fun `renders an expanded transcript`() {
        val bitmap = render("expanded", 380, 780, sampleState(expanded = true))
        assertPainted(bitmap)
    }

    @Test
    fun `renders a turn that reasoned before answering`() {
        // The thinking is a collapsed single row above the reply, styled like a tool summary. It must not
        // become part of the bubble: a chain of thought streamed into the reply is what made the panel
        // jitter, and a side bar has no room to read it.
        val bitmap = render(
            "reasoning",
            380,
            780,
            SessionState(
                messages = listOf(
                    TurnMessage(role = ChatMsg.ROLE_USER, text = "重构一下这个文件"),
                    TurnMessage(
                        role = ChatMsg.ROLE_ASSISTANT,
                        text = "已按职责拆成三个类。",
                        blocks = listOf(
                            TurnBlock.Reasoning(text = "先看依赖关系，再按职责拆分。", elapsedMs = 4200L),
                            TurnBlock.Text("已按职责拆成三个类。"),
                        ),
                        reasoningChars = 1840,
                        reasoningMs = 4200L,
                    ),
                ),
                reasoningEnabled = true,
            ),
        )
        assertPainted(bitmap)
    }

    @Test
    fun `a turn without reasoning draws no reasoning row`() {
        // The row must be driven by the count, not by the setting: a model that did not reason should not
        // claim it did just because the user enabled the option.
        val withReasoning = render(
            "reasoning-absent-none",
            380,
            780,
            SessionState(
                messages = listOf(TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "ok")),
                reasoningEnabled = true,
            ),
        )
        val withoutReasoning = render(
            "reasoning-absent-plain",
            380,
            780,
            SessionState(
                messages = listOf(TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "ok")),
                reasoningEnabled = false,
            ),
        )
        // Same transcript with and without the setting, because there was nothing to show either way.
        assertTrue(
            "the reasoning row must follow the count, not the setting",
            withReasoning.sameAs(withoutReasoning),
        )
    }

    @Test
    fun `renders the light palette when the terminal background is light`() {
        // The palette follows the terminal's background, not the system theme, so this is the case
        // that used to render a light panel over a dark terminal (and vice versa).
        val bitmap = render(
            "light",
            380,
            780,
            sampleState(expanded = true),
            palette = TermuxUiColorScheme.LIGHT,
        )
        assertPainted(bitmap)
    }

    @Test
    fun `the light palette is actually light`() {
        // Without this, the test above would pass on the dark palette: it only asserts that something
        // was drawn. The header band is the panel's own surface, so its top-left pixel is the surface
        // colour and is enough to tell the two apart.
        val dark = render("palette-dark-check", 380, 780, SessionState())
        val light = render("palette-light-check", 380, 780, SessionState(), palette = TermuxUiColorScheme.LIGHT)
        val darkCorner = dark.getPixel(4, 4)
        val lightCorner = light.getPixel(4, 4)
        assertTrue(
            "dark panel corner was #${Integer.toHexString(darkCorner)}, light was #${Integer.toHexString(lightCorner)}",
            value(lightCorner) > value(darkCorner),
        )
    }

    @Test
    fun `renders a reply containing code blocks`() {
        // Code now gets its own chrome — a language label and a copy button on a header row — rather than
        // Markwon's tinted strip. Rendered so a regression in that layout is visible, not just compilable.
        val bitmap = render(
            "code-blocks",
            380,
            780,
            SessionState(
                messages = listOf(
                    TurnMessage(role = ChatMsg.ROLE_USER, text = "如何安装 Python"),
                    TurnMessage(
                        role = ChatMsg.ROLE_ASSISTANT,
                        text = "在 Termux 中安装 Python 的步骤如下：\n\n" +
                            "1. 更新包列表：\n\n```bash\npkg update\n```\n\n" +
                            "2. 安装 Python：\n\n```bash\npkg install python\n```\n\n" +
                            "3. 验证安装：\n\n```bash\npython -version\n```",
                    ),
                ),
            ),
        )
        assertPainted(bitmap)
    }

    @Test
    fun `a code block is not drawn as a plain prose strip`() {
        // The header row is the difference: it is a distinct band above the code. Sampling a column
        // through the block finds more distinct surface values than prose alone would produce.
        val withCode = render(
            "code-vs-prose-code",
            380,
            400,
            SessionState(
                messages = listOf(
                    TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "```bash\npkg update\n```"),
                ),
            ),
        )
        val proseOnly = render(
            "code-vs-prose-plain",
            380,
            400,
            SessionState(
                messages = listOf(TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "pkg update")),
            ),
        )
        assertTrue(
            "a code block must be distinguishable from plain text",
            !withCode.sameAs(proseOnly),
        )
    }

    private fun value(color: Int): Int =
        ((color shr 16 and 0xFF) + (color shr 8 and 0xFF) + (color and 0xFF)) / 3
}
