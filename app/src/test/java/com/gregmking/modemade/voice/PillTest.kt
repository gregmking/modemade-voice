package com.gregmking.modemade.voice

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import java.io.File
import java.time.Duration
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers

/** Draws the pill in every state, into build/screens/pill.png, and presses it and its button. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "w390dp-h844dp-420dpi")
class PillTest {
    private val service = Robolectric.buildService(DictationService::class.java).get()
    private var allowed = true
    private val pill = Pill(service) { allowed }
    private val density = service.resources.displayMetrics.density
    private val pressed = ArrayList<String>()
    private fun Int.px() = (this * density).toInt()

    init {
        pill.drawnOnly = 390.px()
        pill.onFinish = { pressed += "finish" }
        pill.onCancel = { pressed += "cancel" }
    }

    private fun note(name: String): () -> Unit = { pressed += name }

    /** All but the one with nothing on the screen. */
    private val states = linkedMapOf<String, Pill.() -> Unit>(
        "starting" to { starting() },
        "listening" to { talk() },
        "exact" to { talk(exact = true) },
        "held" to { talk(held = true) },
        "minute" to { talk(); recordingNotice(R.string.minute_left, false) },
        "working" to { talk(); working(); pass(800) },
        "copy" to { offerCopy(note("copy"), note("dismiss")) },
        "canceled" to { canceled(note("undo"), note("dismiss")) },
        "failed" to { failed(note("retry"), note("dismiss")) },
        "problem" to { problem(R.string.no_microphone, note("dismiss")) },
        "copied" to { copied(note("dismiss")) },
    )
    private val moments = listOf<Pill.() -> Unit>({ idle() }, { listening() }, { working() }) + (states - listOf("listening", "exact", "held", "minute", "working")).values
    private val pixel = skinName == "material"
    /** It says what it does in words, and is in the middle. */
    private val oneUi = skinName == "oneui"
    private val inside = SelectedCapsule.cancelInside
    /** Free above and below it in its window. */
    private val around = if (SelectedCapsule.glow.isEmpty()) Pill.SHADOW else Pill.GLOW
    private val left get() = if (SelectedCapsule.centered) (pill.drawnOnly - pill.whole.width()) / 2 / density else SelectedCapsule.edge.toFloat()
    /** How high it is while it listens. */
    private val talking = SelectedCapsule.talkHeight.toFloat()

    private val scrap = Canvas(Bitmap.createBitmap(400.px(), 140.px(), Bitmap.Config.ARGB_8888))

    private fun layOut() {
        fun exactly(dp: Int) = View.MeasureSpec.makeMeasureSpec(dp.px(), View.MeasureSpec.EXACTLY)
        pill.view.measure(exactly(400), View.MeasureSpec.makeMeasureSpec(ReflectionHelpers.getField<Int>(pill, "room") * 2 + (56 + 2 * around).px(), View.MeasureSpec.EXACTLY))
        pill.view.layout(0, 0, pill.view.measuredWidth, pill.view.measuredHeight)
    }

    private fun pass(milliseconds: Long) = repeat((milliseconds / 20).toInt()) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(20))
        pill.step(20)
        layOut()
        pill.view.draw(scrap)
    }

    private fun move(milliseconds: Int) = repeat(milliseconds / 10) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(10))
        pill.step(10)
    }

    private fun Pill.talk(held: Boolean = false, exact: Boolean = false) {
        starting(held, exact)
        listening(held, exact)
        repeat(40) {
            level(if (it < 3 || it in 22..29) 0.001f else 0.05f + 0.04f * (it % 3))
            pass(100)
        }
    }

    private val children get() = (0 until pill.view.childCount).map(pill.view::getChildAt)
    private val visible get() = children.filter { it.visibility == View.VISIBLE }
    private val plate get() = pill.plate
    private val hit get() = ReflectionHelpers.getField<Rect>(ReflectionHelpers.getField(pill, "window"), "hit")
    private fun button(label: Int) = children.single { it !== plate && it.contentDescription == service.getString(label) }
    private val words get() = visible.filter { it.contentDescription == null }.filterIsInstance<TextView>().map { it.text.toString() }

    @Test fun drawn() {
        val backgrounds = listOf(0xFF121317, 0xFFFFFFFF)
        val (wide, high) = 400 to 104
        val sheet = Bitmap.createBitmap((backgrounds.size * wide).px(), (states.size * high).px(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        states.values.forEachIndexed { row, state ->
            pill.state()
            move(1000)
            layOut()
            backgrounds.forEachIndexed { column, background ->
                canvas.save()
                canvas.translate((column * wide).px().toFloat(), (row * high).px().toFloat())
                canvas.clipRect(0, 0, wide.px(), high.px())
                canvas.drawColor(background.toInt())
                canvas.translate(0f, 52 * density - pill.view.height / 2f)
                pill.view.draw(canvas)
                canvas.restore()
            }
        }
        val night = if (service.resources.configuration.isNightModeActive) "-dark" else ""
        File("build/screens").apply { mkdirs() }.resolve("$skinName-pill$night.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test @Config(qualifiers = "+night") fun `drawn in the dark`() = drawn()

    @Test fun `is as large and where it is in the design`() {
        for ((name, state) in states) {
            pill.state()
            move(1000)
            val area = pill.whole
            assertEquals(name, if (name in listOf("starting", "listening", "exact", "held", "minute")) talking else 56f, area.height() / density, 0.8f)
            assertEquals("$name is in its place", left, area.left / density, 1f)
            val wide = when (name) {
                "starting", "listening" -> if (pixel) 0.7f * 390 else if (oneUi) 0.93f * 390 else 284f
                "working" -> if (oneUi) continue else if (pixel) 176f else 151f
                else -> continue
            }
            assertEquals(name, wide, area.width() / density, 3f)
        }
    }

    @Test fun `on Pixel it is as wide as suits the screen`() {
        if (!pixel) return
        for ((screen, wide) in listOf(360 to 252f, 411 to 287.7f, 448 to 313.6f, 840 to 320f)) {
            pill.drawnOnly = screen.px()
            pill.idle()
            move(1000)
            pill.listening()
            move(1000)
            assertEquals("$screen", wide, pill.whole.width() / density, 1f)
        }
    }

    @Test fun `word for word is as wide from the start to the end`() {
        for (screen in listOf(360, 390, 411)) {
            pill.drawnOnly = screen.px()
            pill.idle()
            move(1000)
            val widths = listOf<Pill.() -> Unit>({ starting(exact = true) }, { listening(exact = true) }, { recordingNotice(R.string.minute_left, false) }).map {
                pill.it()
                move(1000)
                pill.whole.width()
            }
            for (width in widths) assertEquals("$screen: $widths", widths[0], width, 2f)
        }
    }

    @Test fun `the check grows until its whole word fits, or not at all`() {
        val finish = children.filterIsInstance<FinishButton>().single()
        val all = (finish.full - SelectedCapsule.finishWidth.px()).toFloat()
        for (screen in listOf(320, 340, 360, 411)) for (exact in listOf(false, true)) {
            pill.drawnOnly = screen.px()
            pill.talk(exact = exact)
            repeat(60) { pill.level(0.001f); pass(100) }
            assertTrue("$screen, $exact: ${finish.grown} of $all", finish.grown == 0f || abs(finish.grown - all) < 1f)
            if (pixel && !exact && screen >= 360) assertEquals("$screen", all, finish.grown, 1f)
        }
    }

    @Test fun `the meter looks the same however long the phone has been on`() {
        fun drawn(): Bitmap {
            val meter = SelectedCapsule.meter(service)
            meter.color = -1
            meter.layout(0, 0, 160.px(), 56.px())
            meter.listen()
            val image = Bitmap.createBitmap(160.px(), 56.px(), Bitmap.Config.ARGB_8888)
            repeat(60) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(16))
                if (it % 6 == 0) meter.level(0.05f, SystemClock.uptimeMillis())
                image.eraseColor(0)
                meter.draw(Canvas(image))
            }
            return image
        }
        val fresh = drawn()
        ShadowSystemClock.advanceBy(Duration.ofDays(20))
        assertTrue(drawn().sameAs(fresh))
    }

    @Test fun `says what the design says`() {
        for ((name, state) in states) {
            pill.state()
            move(1000)
            assertEquals(name, when (name) {
                "listening" -> if (pixel) emptyList() else if (oneUi) listOf("Listening", "0:04") else listOf("0:04")
                "exact" -> if (oneUi) listOf("Word for word", "0:04") else listOf("Word for word")
                "working" -> if (oneUi) listOf("Finishing") else emptyList()
                "held" -> listOf("Let go to finish")
                "minute" -> listOf("1 minute left")
                "copy" -> if (pixel) emptyList() else listOf("Text is ready")
                "canceled" -> listOf("Canceled")
                "failed" -> listOf("Not sent")
                "problem" -> listOf("No microphone")
                "copied" -> listOf("Copied")
                else -> emptyList()
            }, words)
        }
    }

    private val saying = "um, running like ten minutes late, can you order for me, the mushroom toast and, um, a flat white, and tell them I am on my way"

    private fun Pill.say(words: Int, exact: Boolean = false, held: Boolean = false) {
        roomy = true
        starting(held, exact)
        listening(held, exact)
        repeat(20) { level(0.05f + 0.04f * (it % 3)) }
        words(saying.split(" ").take(words).joinToString(" "))
        move(1000)
    }

    private fun layOutTall() {
        val high = ReflectionHelpers.getField<Int>(pill, "room") * 2 + (56 + 2 * around).px()
        pill.view.measure(View.MeasureSpec.makeMeasureSpec(400.px(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(high, View.MeasureSpec.EXACTLY))
        pill.view.layout(0, 0, pill.view.measuredWidth, pill.view.measuredHeight)
    }

    @Test fun `words that are heard, drawn`() {
        val faces = listOf<Pill.() -> Unit>({ say(3) }, { say(8) }, { say(40) }, { say(12, exact = true) }, { say(12, held = true) }, { say(12); recordingNotice(R.string.minute_left, false); move(1000) })
        val (wide, high) = 400 to 210
        val sheet = Bitmap.createBitmap((2 * wide).px(), (3 * high).px(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        faces.forEachIndexed { i, face ->
            pill.idle()
            move(1000)
            pill.face()
            layOutTall()
            canvas.save()
            canvas.translate((i % 2 * wide).px().toFloat(), (i / 2 * high).px().toFloat())
            canvas.clipRect(0, 0, wide.px(), high.px())
            canvas.drawColor(if (i / 2 % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF121317.toInt())
            canvas.translate(0f, 130 * density - pill.view.height / 2)
            pill.view.draw(canvas)
            canvas.restore()
        }
        val night = if (service.resources.configuration.isNightModeActive) "-dark" else ""
        File("build/screens").apply { mkdirs() }.resolve("$skinName-live$night.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test @Config(qualifiers = "+night") fun `words that are heard, drawn in the dark`() = `words that are heard, drawn`()

    @Test fun `words that are heard grow upwards, at most three lines, and leave the buttons where they are`() {
        pill.roomy = true
        pill.listening()
        move(1000)
        assertEquals(talking, pill.whole.height() / density, 0.8f)
        val heights = listOf(3, 8, 20, 26).map {
            pill.say(it)
            assertEquals("the row stays", 28 + talking / 2, pill.whole.bottom / density, 0.8f)
            assertTrue(pill.whole.width() / density >= 263)
            pill.whole.height() / density
        }
        assertEquals(heights.sorted(), heights)
        assertTrue("$heights", heights.last() < talking + 16 + 3 * 27 + 2)
        assertEquals("no more than three lines", heights[2], heights[3])
        layOutTall()
        pill.step(20)
        val middle = pill.view.height / 2
        assertEquals("all of it takes taps", middle + talking * density / 2 - pill.whole.height(), hit.top.toFloat(), 3f)
        assertEquals(middle + talking * density / 2, hit.bottom.toFloat(), 3f)
        pill.working()
        move(1000)
        assertEquals(56f, pill.whole.height() / density, 0.5f)
        pill.idle()
        move(1000)
        assertEquals("nothing is left of it", "", ReflectionHelpers.getField<LiveText>(pill, "live").text)
    }

    @Test fun `it only glows while the microphone is on`() {
        fun lit() = ReflectionHelpers.getField<Spring>(pill, "shine").value
        for ((name, state) in states) {
            pill.state()
            move(1000)
            assertEquals(name, if (oneUi && name in listOf("listening", "exact", "held", "minute")) 1f else 0f, lit())
        }
    }

    @Test @Config(fontScale = 1.15f) fun `in larger text, word for word is as wide before it listens as after`() {
        pill.drawnOnly = 411.px()
        pill.starting(exact = true)
        move(1000)
        val before = pill.whole.width()
        pill.listening(exact = true)
        move(1000)
        assertEquals(before.toFloat(), pill.whole.width().toFloat(), 2f)
    }

    @Test fun `words that are heard take the place of the one for listening`() {
        pill.roomy = true
        pill.listening()
        pill.words(saying)
        move(1000)
        assertFalse("Listening" in words)
        pill.working()
        move(1000)
        assertEquals(if (oneUi) listOf("Finishing") else emptyList(), words)
    }

    @Test fun `without room for words, there are none`() {
        pill.listening()
        pill.words(saying)
        move(1000)
        assertEquals(talking, pill.whole.height() / density, 0.8f)
    }

    @Test @Config(qualifiers = "w844dp-h390dp-420dpi", fontScale = 2f) fun `on its side with large text it stays on the screen`() {
        pill.say(26)
        assertTrue(pill.whole.height() / density < 390 * SelectedCapsule.down + talking / 2)
    }

    @Test fun `once the voice is gone for a while, the check steps forward, and back when it goes on`() {
        fun finish() = children.filterIsInstance<FinishButton>().single()
        pill.talk()
        assertEquals(0f, finish().grown)
        repeat(40) { pill.level(0.001f); pass(100) }
        assertEquals("a pause isn't the end", 0f, finish().grown)
        repeat(20) { pill.level(0.001f); pass(100) }
        val ahead = (finish().full - SelectedCapsule.finishWidth.px()).toFloat()
        assertEquals("only where the skin says so", if (pixel) ahead else 0f, finish().grown, 1f)
        val wide = pill.whole.width()
        val scene = Bitmap.createBitmap(400.px(), pill.view.height, Bitmap.Config.ARGB_8888)
        pill.view.draw(Canvas(scene).apply { drawColor(-1) })
        File("build/screens").apply { mkdirs() }.resolve("$skinName-pill-quiet.png").outputStream().use { scene.compress(Bitmap.CompressFormat.PNG, 90, it) }
        assertEquals(if (inside) listOf("cancel", "finish") else listOf("finish", "cancel"), tapAll())
        repeat(3) { pill.level(0.08f); pass(200) }
        assertEquals(0f, finish().grown)
        assertEquals("the capsule stays", wide, pill.whole.width(), 0f)
        pill.starting()
        assertEquals(0f, finish().grown)
    }

    private val meter get() = children.filterIsInstance<Meter>().single()
    private val size get() = ReflectionHelpers.getField<Float>(meter, "size")

    /** Tenths of a second that were recorded one after the other, the first of them [from] that time on. */
    private fun hear(from: Long, vararg levels: Float) = levels.forEachIndexed { index, level -> pill.level(level, from + 100L * (index + 1)) }

    @Test fun `the buzz at the start is no voice`() {
        // As after an earlier take.
        pill.talk()
        pill.starting()
        pill.listening()
        val now = SystemClock.uptimeMillis()
        pill.unsettle()
        for (index in 0..3) {
            hear(now - 60 + index * 100, floatArrayOf(0.2f, 0.15f, 0.05f, 0.01f)[index])
            assertEquals("$index", 0f, size)
        }
        hear(now + 340, 0.0005f, 0.0005f, 0.0005f)
        assertEquals("a quiet room", 0f, size)
        assertEquals("nobody has spoken yet, so nothing has stopped", false, meter.quiet)
        hear(now + 640, 0.02f, 0.02f, 0.02f)
        assertTrue("a soft voice isn't compared to the buzz: $size", size > 0.8f)
    }

    @Test fun `the buzz is left out however late its sound is handled`() {
        pill.starting()
        pill.listening()
        val now = SystemClock.uptimeMillis()
        pill.unsettle()
        ShadowSystemClock.advanceBy(Duration.ofMillis(900))
        // What was recorded before the buzz waited as well.
        hear(now - 360, 0.0005f, 0.0005f, 0.0005f, 0.2f, 0.2f, 0.1f, 0.0005f, 0.0005f)
        assertEquals(0f, size)
        assertEquals(false, meter.quiet)
    }

    @Test fun `talking at once is seen before and during the buzz of a held button`() {
        pill.starting(held = true)
        pill.listening(held = true)
        val now = SystemClock.uptimeMillis()
        hear(now, 0.05f, 0.05f)
        assertTrue("$size", size > 0.6f)
        ShadowSystemClock.advanceBy(Duration.ofMillis(250))
        pill.unsettle()
        hear(now + 200, 0.3f, 0.3f, 0.05f, 0.05f)
        assertTrue("$size", size > 0.9f)
    }

    @Test fun `a buzz while talking leaves the meter as it was`() {
        pill.starting()
        pill.listening()
        val now = SystemClock.uptimeMillis()
        hear(now - 1_200, *FloatArray(12) { 0.02f })
        val before = size
        pill.unsettle()
        hear(now - 50, 0.3f, 0.3f, 0.3f, 0.3f)
        assertEquals(before, size, 0.05f)
        hear(now + 350, *FloatArray(8) { 0.0005f })
        assertEquals(0f, size, 0.05f)
    }

    @Test fun `each take has its own time`() {
        if (pixel) return
        pill.talk()
        repeat(570) { pill.level(0.05f) }
        assertEquals("1:01", words.last())
        pill.starting()
        pill.listening()
        assertEquals("0:00", words.last())
    }

    @Test fun `is read out only when the microphone is off`() {
        for ((name, state) in states) {
            pill.state()
            val quiet = name in listOf("starting", "listening", "exact", "held", "minute", "working")
            assertEquals(name, if (quiet) View.ACCESSIBILITY_LIVE_REGION_NONE else View.ACCESSIBILITY_LIVE_REGION_POLITE, plate.accessibilityLiveRegion)
            assertTrue(name, !plate.contentDescription.isNullOrEmpty())
        }
    }

    @Test fun `takes only the taps that are on it`() {
        for ((name, state) in states) {
            pill.state()
            move(1000)
            layOut()
            val more = (pill.whole.height() / 2).toInt() - 28.px()
            val seen = Rect(pill.whole.left.toInt(), plate.top - more, pill.whole.right.toInt(), plate.bottom + more)
            if (!inside && "Cancel" in pill.buttons) seen.right += 66.px()
            assertEquals(name, seen.left, hit.left)
            assertEquals(name, seen.right.toFloat(), hit.right.toFloat(), 2f)
            assertEquals(name, seen.top.toFloat(), hit.top.toFloat(), 2f)
            assertEquals(name, seen.bottom.toFloat(), hit.bottom.toFloat(), 2f)
        }
        pill.idle()
        assertTrue("none once it leaves", hit.isEmpty)
    }

    /** Buttons and words, in the order they are in, none on another. */
    private fun assertInOrder(name: String) {
        // The check keeps room for a word before it.
        fun start(view: View) = view.translationX + if (view is FinishButton) view.width - SelectedCapsule.finishWidth * density else 0f
        val row = visible.filter { it !== plate }.sortedBy(::start)
        for ((one, next) in row.zipWithNext()) assertTrue("$name: $one is on $next", one.translationX + one.width <= start(next) + 1)
        for (view in row) {
            val beside = !inside && view === children.last()
            assertTrue("$name: cut off", beside || view.translationX >= pill.whole.left - 1 && view.translationX + view.width <= pill.whole.right + 1)
        }
    }

    @Test fun `nothing is on top of anything else`() {
        for ((name, state) in states) {
            pill.state()
            move(1000)
            layOut()
            assertInOrder(name)
        }
    }

    @Test @Config(qualifiers = "w320dp-h568dp", fontScale = 2f) fun `fits a small phone with large text`() {
        pill.drawnOnly = 320.px()
        for ((name, state) in states) {
            pill.state()
            move(1000)
            layOut()
            assertTrue("$name: $hit", hit.left >= 0 && hit.right <= 320.px())
            assertInOrder(name)
        }
    }

    @Test @Config(qualifiers = "ar-ldrtl-w390dp-h844dp-420dpi") fun `is in the same place where people read from the right`() {
        pill.starting()
        assertEquals(left, pill.whole.left / density, 1f)
    }

    /** Everything that can be seen: what it is, where, and how clearly. */
    private fun seen() = if (pill.view.alpha == 0f) emptySet() else visible.map {
        val name = if (it is TextView) "message ${it.text}" else it.contentDescription ?: it.javaClass.simpleName
        "$name at ${it.translationX.toInt()}, ${it.layoutParams.width} wide, alpha ${it.alpha}, pressed ${it.isClickable}"
    }.toSet() + "pill ${pill.view.pill}, ${pill.view.color}"

    @Test fun `moves from anything to anything, also when interrupted`() {
        val goals = moments.map { pill.idle(); move(1000); it(pill); move(1000); seen() }
        for (from in moments) for ((to, goal) in moments zip goals) {
            pill.from()
            move(1000)
            val before = RectF(pill.view.pill)
            val alpha = pill.view.alpha
            pill.to()
            if (alpha > 0) assertEquals("The pill jumped", before, pill.view.pill)
            assertEquals(alpha, pill.view.alpha)
            move(1000)
            assertEquals(goal, seen())

            pill.from()
            move(70)
            pill.to()
            move(1000)
            assertEquals(goal, seen())
        }
    }

    @Test fun `never leaves the two ends it moves between, and nothing jumps`() {
        for ((i, from) in moments.withIndex()) for ((j, to) in moments.withIndex()) {
            if (i == 0 || j == 0) continue
            pill.from()
            move(1000)
            val start = pill.view.pill.width()
            var before = visible.associateWith { it.alpha }
            var width = start
            pill.to()
            val end = pill.whole.width()
            val range = minOf(start, end) - 0.5f..maxOf(start, end) + 0.5f
            repeat(125) {
                pill.step(8)
                val where = "From $i to $j, frame $it"
                val now = pill.view.pill.width()
                assertTrue("$where: $now in $range", now in range)
                assertTrue(where, abs(now - width) <= 0.12f * abs(end - start) + 1)
                val alphas = visible.associateWith { view -> view.alpha }
                for ((view, alpha) in alphas) assertTrue(where, abs(alpha - (before[view] ?: 0f)) < 0.15f)
                for ((_, alpha) in before - alphas.keys) assertTrue(where, alpha < 0.15f)
                before = alphas
                width = now
            }
            assertEquals(end, pill.view.pill.width())
        }
    }

    /** The capsule, then its buttons from left to right. */
    private fun tapAll(): List<String> {
        pressed.clear()
        for (view in listOf(plate) + (visible - plate).filter { it.isClickable }.sortedBy { it.translationX + it.width }) if (view.isClickable) view.performClick()
        return pressed.toList()
    }

    @Test fun `each tap does what it says`() {
        for ((name, state) in states) {
            pill.state()
            move(1000)
            val expected = when (name) {
                "starting", "working" -> listOf("cancel")
                "listening", "exact", "minute" -> if (inside) listOf("cancel", "finish") else listOf("finish", "cancel")
                "held" -> listOf("finish")
                "copy" -> if (pixel) listOf("dismiss", "copy") else listOf("copy", "dismiss")
                "canceled" -> listOf("dismiss", "undo")
                "failed" -> if (pixel) listOf("dismiss", "retry") else listOf("dismiss", "retry", "dismiss")
                else -> listOf("dismiss")
            }
            assertEquals(name, expected, tapAll())
        }
    }

    /** Nothing but its own color would mean that its icon is missing. */
    @Test fun `every button shows what it is for`() {
        for ((name, state) in states) {
            pill.state()
            move(1000)
            layOut()
            for (view in visible.filter { it !== plate && it.isClickable }) {
                val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(image))
                val from = if (view is FinishButton) view.width - view.height else 0
                val middle = (from + (view.width - from) / 4 until from + (view.width - from) * 3 / 4).flatMap { x -> (view.height / 4 until view.height * 3 / 4).map { y -> image.getPixel(x, y) } }
                assertTrue("$name: ${view.contentDescription}", middle.toSet().size > 1)
            }
        }
    }

    @Test fun `a button that is held leaves only letting go`() {
        pill.starting(held = true)
        assertEquals(emptyList<String>(), pill.buttons)
        pill.recordingNotice(R.string.minute_left, held = true)
        assertEquals(emptyList<String>(), pill.buttons)
        assertEquals(listOf("finish"), tapAll())
    }

    @Test fun `finishing fades away immediately without an active touch target`() {
        pill.listening()
        move(1000)
        pill.working()
        pill.idle()
        assertTrue(hit.isEmpty)
        assertEquals(emptyList<String>(), tapAll())
        move(70)
        assertEquals(0.5f, pill.view.alpha, 0.01f)
        move(80)
        assertEquals(0f, pill.view.alpha, 0.01f)
        assertTrue(hit.isEmpty)
    }

    @Test fun `what leaves can't be pressed`() {
        pill.canceled(note("undo"), note("dismiss"))
        move(1000)
        val undo = button(R.string.undo)
        undo.isPressed = true
        pill.idle()
        move(30)
        assertTrue(pill.view.alpha > 0)
        assertFalse(undo.isPressed)
        undo.performClick()
        assertEquals(emptyList<String>(), pressed)
    }

    @Test fun `a tap counts for what was there when the finger came down`() {
        pill.listening()
        move(1000)
        layOut()
        val cross = button(R.string.cancel)
        val down = SystemClock.uptimeMillis()
        cross.dispatchTouchEvent(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, 40f, 40f, 0))
        pill.offerCopy(note("copy"), note("dismiss"))
        cross.performClick() // Without a window, the click has to be made by hand.
        assertEquals(emptyList<String>(), pressed)
        cross.performClick()
        assertEquals(listOf("dismiss"), pressed)
    }

    @Test fun `never shows on a locked phone`() {
        pill.offerCopy({}, {})
        move(1000)
        allowed = false
        pill.refresh()
        move(1000)
        assertEquals(0f, pill.view.alpha)
        pill.working()
        move(1000)
        assertEquals(0f, pill.view.alpha)
    }
}
