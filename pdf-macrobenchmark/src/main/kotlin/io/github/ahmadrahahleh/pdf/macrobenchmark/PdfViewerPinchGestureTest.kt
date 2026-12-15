package io.github.ahmadrahahleh.pdf.macrobenchmark

import android.graphics.Point
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Test
import org.junit.runner.RunWith

/** Physical-input regression coverage for the viewer's two-finger zoom detector. */
@RunWith(AndroidJUnit4::class)
class PdfViewerPinchGestureTest {
    @Test
    fun pinchOut_updatesViewerZoom() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val fixturePath = InstrumentationRegistry.getArguments()
            .getString("pdfFixturePath")
            ?: DEFAULT_FIXTURE_FILE_PATH

        device.executeShellCommand("am force-stop $TARGET_PACKAGE")
        device.executeShellCommand(
            "am start -W -n $TARGET_ACTIVITY " +
                "--es $EXTRA_PDF_FILE_PATH $fixturePath " +
                "--ez $EXTRA_ENABLE_MACROBENCHMARK_DIAGNOSTICS true",
        )
        check(
            device.wait(
                Until.hasObject(By.descContains("PDF page 1")),
                FIRST_PAGE_TIMEOUT_MILLIS,
            ),
        ) { "Timed out waiting for the first PDF page to render." }

        val pageBounds = checkNotNull(device.findObject(By.descContains("PDF page 1"))).visibleBounds
        val center = Point(
            pageBounds.centerX(),
            pageBounds.bottom - pageBounds.height() / 6,
        )
        injectPinch(
            center = center,
            startDistancePx = pageBounds.width() / 8,
            endDistancePx = pageBounds.width() / 3,
            beforeRelease = {
                check(
                    device.wait(
                        Until.hasObject(By.text("Benchmark zoomed: true")),
                        ACTIVE_GESTURE_TIMEOUT_MILLIS,
                    ),
                ) { "Zoom-in was not visible while both fingers were still pressed." }
                device.executeShellCommand("screencap -p $ACTIVE_SCREENSHOT_PATH")
            },
        )
        SystemClock.sleep(500L)
        device.executeShellCommand("screencap -p $RELEASED_SCREENSHOT_PATH")

        check(
            device.wait(Until.hasObject(By.text("Benchmark zoomed: true")), ZOOM_TIMEOUT_MILLIS),
        ) { "The injected two-finger gesture did not update PdfViewerState.zoom." }

        injectSingleFingerDrag(
            start = Point(pageBounds.centerX(), pageBounds.centerY()),
            end = Point(
                pageBounds.centerX() - pageBounds.width() / 6,
                pageBounds.top + pageBounds.height() / 4,
            ),
        )
        SystemClock.sleep(500L)
        device.executeShellCommand("screencap -p $PANNED_SCREENSHOT_PATH")

        injectPinch(
            center = Point(pageBounds.centerX(), pageBounds.centerY()),
            startDistancePx = pageBounds.width() / 3,
            endDistancePx = pageBounds.width() / 12,
            beforeRelease = {
                check(
                    device.wait(
                        Until.hasObject(By.text("Benchmark zoomed: false")),
                        ACTIVE_GESTURE_TIMEOUT_MILLIS,
                    ),
                ) { "Zoom-out was not visible while both fingers were still pressed." }
                device.executeShellCommand("screencap -p $ZOOM_OUT_ACTIVE_SCREENSHOT_PATH")
            },
        )
        check(
            device.wait(Until.hasObject(By.text("Benchmark zoomed: false")), ZOOM_TIMEOUT_MILLIS),
        ) { "The injected pinch-in gesture did not return PdfViewerState.zoom to its minimum." }
        SystemClock.sleep(500L)
        device.executeShellCommand("screencap -p $ZOOMED_OUT_SCREENSHOT_PATH")

        checkNotNull(device.findObject(By.desc("Next page"))).click()
        check(
            device.wait(Until.hasObject(By.desc("Page 2 / 4")), ZOOM_TIMEOUT_MILLIS),
        ) { "Could not navigate to page two before checking the page separator." }
        injectSingleFingerDrag(
            start = Point(pageBounds.centerX(), pageBounds.centerY()),
            end = Point(pageBounds.centerX(), pageBounds.centerY() + PAGE_GAP_REVEAL_DRAG_PX),
            beforeRelease = {
                device.executeShellCommand("screencap -p $PAGE_SEPARATOR_SCREENSHOT_PATH")
            },
        )
    }

    private fun injectPinch(
        center: Point,
        startDistancePx: Int,
        endDistancePx: Int,
        beforeRelease: () -> Unit,
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val downTime = SystemClock.uptimeMillis()
        val properties = arrayOf(pointerProperties(0), pointerProperties(1))

        fun inject(
            action: Int,
            eventTime: Long,
            firstX: Float,
            secondX: Float,
            pointerCount: Int = 2,
        ) {
            val coordinates = arrayOf(
                pointerCoordinates(firstX, center.y.toFloat()),
                pointerCoordinates(secondX, center.y.toFloat()),
            )
            val event = MotionEvent.obtain(
                downTime,
                eventTime,
                action,
                pointerCount,
                properties,
                coordinates,
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_TOUCHSCREEN,
                0,
            )
            check(instrumentation.uiAutomation.injectInputEvent(event, true)) {
                "Failed to inject multi-touch event action=$action"
            }
            event.recycle()
        }

        var eventTime = downTime
        inject(
            action = MotionEvent.ACTION_DOWN,
            eventTime = eventTime,
            firstX = (center.x - startDistancePx).toFloat(),
            secondX = center.x.toFloat(),
            pointerCount = 1,
        )
        SystemClock.sleep(150L)
        eventTime = SystemClock.uptimeMillis()
        inject(
            action = MotionEvent.ACTION_POINTER_DOWN or
                (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            eventTime = eventTime,
            firstX = (center.x - startDistancePx).toFloat(),
            secondX = (center.x + startDistancePx).toFloat(),
        )
        for (step in 1..MOVE_STEPS) {
            eventTime += EVENT_STEP_MILLIS
            val distance = startDistancePx +
                (endDistancePx - startDistancePx) * step / MOVE_STEPS
            inject(
                action = MotionEvent.ACTION_MOVE,
                eventTime = eventTime,
                firstX = (center.x - distance).toFloat(),
                secondX = (center.x + distance).toFloat(),
            )
            SystemClock.sleep(EVENT_STEP_MILLIS)
        }
        SystemClock.sleep(PINCH_HOLD_MILLIS)
        beforeRelease()
        eventTime += EVENT_STEP_MILLIS
        inject(
            action = MotionEvent.ACTION_POINTER_UP or
                (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            eventTime = eventTime,
            firstX = (center.x - endDistancePx).toFloat(),
            secondX = (center.x + endDistancePx).toFloat(),
        )
        eventTime += EVENT_STEP_MILLIS
        inject(
            action = MotionEvent.ACTION_UP,
            eventTime = eventTime,
            firstX = (center.x - endDistancePx).toFloat(),
            secondX = center.x.toFloat(),
            pointerCount = 1,
        )
    }

    private fun pointerProperties(id: Int): MotionEvent.PointerProperties =
        MotionEvent.PointerProperties().apply {
            this.id = id
            toolType = MotionEvent.TOOL_TYPE_FINGER
        }

    private fun pointerCoordinates(x: Float, y: Float): MotionEvent.PointerCoords =
        MotionEvent.PointerCoords().apply {
            this.x = x
            this.y = y
            pressure = 1f
            size = 1f
        }

    private fun injectSingleFingerDrag(
        start: Point,
        end: Point,
        beforeRelease: () -> Unit = {},
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val downTime = SystemClock.uptimeMillis()
        val properties = arrayOf(pointerProperties(0))

        fun inject(action: Int, x: Float, y: Float) {
            val event = MotionEvent.obtain(
                downTime,
                SystemClock.uptimeMillis(),
                action,
                1,
                properties,
                arrayOf(pointerCoordinates(x, y)),
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_TOUCHSCREEN,
                0,
            )
            check(instrumentation.uiAutomation.injectInputEvent(event, true)) {
                "Failed to inject drag event action=$action"
            }
            event.recycle()
        }

        inject(MotionEvent.ACTION_DOWN, start.x.toFloat(), start.y.toFloat())
        for (step in 1..MOVE_STEPS) {
            val progress = step.toFloat() / MOVE_STEPS
            inject(
                action = MotionEvent.ACTION_MOVE,
                x = start.x + (end.x - start.x) * progress,
                y = start.y + (end.y - start.y) * progress,
            )
            SystemClock.sleep(EVENT_STEP_MILLIS)
        }
        beforeRelease()
        inject(MotionEvent.ACTION_UP, end.x.toFloat(), end.y.toFloat())
    }

    private companion object {
        const val TARGET_PACKAGE = "io.github.ahmadrahahleh.pdf.sample"
        const val TARGET_ACTIVITY = "$TARGET_PACKAGE/.MainActivity"
        const val EXTRA_PDF_FILE_PATH = "$TARGET_PACKAGE.extra.PDF_FILE_PATH"
        const val EXTRA_ENABLE_MACROBENCHMARK_DIAGNOSTICS =
            "$TARGET_PACKAGE.extra.ENABLE_MACROBENCHMARK_DIAGNOSTICS"
        const val DEFAULT_FIXTURE_FILE_PATH = "/sdcard/Download/file-sample_150kB.pdf"
        const val FIRST_PAGE_TIMEOUT_MILLIS = 45_000L
        const val ZOOM_TIMEOUT_MILLIS = 3_000L
        const val ACTIVE_GESTURE_TIMEOUT_MILLIS = 2_000L
        const val ACTIVE_SCREENSHOT_PATH = "/sdcard/pdf-pinch-active.png"
        const val RELEASED_SCREENSHOT_PATH = "/sdcard/pdf-pinch-released.png"
        const val PANNED_SCREENSHOT_PATH = "/sdcard/pdf-pinch-panned.png"
        const val ZOOM_OUT_ACTIVE_SCREENSHOT_PATH = "/sdcard/pdf-pinch-out-active.png"
        const val ZOOMED_OUT_SCREENSHOT_PATH = "/sdcard/pdf-pinch-zoomed-out.png"
        const val PAGE_SEPARATOR_SCREENSHOT_PATH = "/sdcard/pdf-page-separator.png"
        const val EVENT_STEP_MILLIS = 16L
        const val MOVE_STEPS = 20
        const val PINCH_HOLD_MILLIS = 250L
        const val PAGE_GAP_REVEAL_DRAG_PX = 180
    }
}
