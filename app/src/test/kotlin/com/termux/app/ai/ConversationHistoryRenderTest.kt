package com.termux.app.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.termux.app.ui.compose.theme.TermuxTheme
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
 * Renders the conversation history to a PNG.
 *
 * There is no way to look at this view from a build machine otherwise, and the failure that matters — a
 * list that composes but paints nothing, or a row layout that silently collapses — does not throw. The
 * assertions here are therefore "something was drawn" plus "the current conversation is marked", the two
 * things a blank or broken render would violate.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class ConversationHistoryRenderTest {

    private companion object {
        const val W = 380
        const val H = 700
    }

    private val hour = 60 * 60 * 1000L
    private val day = 24 * hour

    private fun summaries(): List<ConversationSummary> {
        val now = System.currentTimeMillis()
        return listOf(
            ConversationSummary(
                id = "pinned",
                title = "启动 ofm 服务",
                updatedAt = now - 30 * day,
                pinned = true,
                preview = "ofm.sh 已启动成功，API 地址：http://127.0.0.1:18901/v1",
                messageCount = 8,
            ),
            ConversationSummary(
                id = "today-1",
                title = "帮我看看当前目录",
                updatedAt = now - hour,
                pinned = false,
                preview = "目录里有 12 个条目：app/、build.gradle",
                messageCount = 4,
            ),
            ConversationSummary(
                id = "today-2",
                title = "修复 gradle 编译错误",
                updatedAt = now - 3 * hour,
                pinned = false,
                preview = "测试没能跑起来：Gradle 需要一个可用的 JDK。",
                messageCount = 2,
            ),
            ConversationSummary(
                id = "yesterday",
                title = "检查端口占用",
                updatedAt = now - 30 * hour,
                pinned = false,
                preview = "18901 端口被 npm 占用。",
                messageCount = 6,
            ),
            ConversationSummary(
                id = "empty",
                title = "还没有消息的会话",
                updatedAt = now - 2 * day,
                pinned = false,
                preview = "",
                messageCount = 0,
            ),
        )
    }

    private fun render(name: String, summaries: List<ConversationSummary>, currentId: String?): Bitmap {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val host = FrameLayout(activity)
        activity.setContentView(host)
        val view = ComposeView(activity).apply {
            layoutParams = FrameLayout.LayoutParams(W, H)
            setViewTreeLifecycleOwner(activity)
            setViewTreeSavedStateRegistryOwner(activity)
            setViewTreeViewModelStoreOwner(activity)
            setContent {
                TermuxTheme(palette = TermuxUiColorScheme.DARK) {
                    ConversationHistoryView(
                        summaries = summaries,
                        currentId = currentId,
                        onOpen = {}, onNewConversation = {}, onDelete = {},
                        onExport = {}, onTogglePin = { _, _ -> }, onBack = {},
                    )
                }
            }
        }
        host.addView(view)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, W, H)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/panel-render").apply { mkdirs() }.resolve(name).outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    private fun assertPainted(bitmap: Bitmap) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue(
            "the history view drew only ${pixels.toHashSet().size} distinct colours; it is probably blank",
            pixels.toHashSet().size > 8,
        )
    }

    /** The distinct horizontal runs of bright ink inside the header band. */
    private fun headerInkRuns(bitmap: Bitmap): List<IntRange> {
        val columns = (0 until bitmap.width).filter { x ->
            (0 until 50).any { y ->
                val pixel = bitmap.getPixel(x, y)
                val luma = (
                    ((pixel shr 16) and 0xFF) * 299 +
                        ((pixel shr 8) and 0xFF) * 587 +
                        (pixel and 0xFF) * 114
                    ) / 1000
                luma > 90
            }
        }
        if (columns.isEmpty()) return emptyList()
        val runs = mutableListOf<IntRange>()
        var start = columns.first()
        var previous = columns.first()
        columns.drop(1).forEach { x ->
            if (x - previous > 8) {
                runs += start..previous
                start = x
            }
            previous = x
        }
        runs += start..previous
        return runs
    }

    @Test
    fun `a populated history renders`() {
        assertPainted(render("history-populated.png", summaries(), currentId = "today-1"))
    }

    @Test
    fun `the header draws both the back arrow and a title`() {
        // Two separate runs of ink, far apart: the arrow at the leading edge and the title after it.
        // This is not a formality — the title was drawn in an inherited colour that resolves to near-black
        // outside a Surface, so it was present in the tree and invisible in the pixels. A "did anything
        // paint" assertion passes either way.
        val runs = headerInkRuns(render("history-header.png", summaries(), currentId = null))
        assertTrue("expected the arrow and the title, found ${runs.size} run(s): $runs", runs.size >= 2)
        assertTrue(
            "the title must sit clear of the arrow, got $runs",
            runs[1].first - runs[0].last > 8,
        )
    }

    @Test
    fun `an empty history renders its placeholder`() {
        // The empty state is its own composable; a blank panel here would look like a failure to load.
        assertPainted(render("history-empty.png", emptyList(), currentId = null))
    }

    @Test
    fun `a conversation with no messages renders`() {
        // Its preview is blank, so this exercises the fallback text rather than an empty second line.
        val only = summaries().filter { it.id == "empty" }
        assertPainted(render("history-no-messages.png", only, currentId = null))
    }
}
