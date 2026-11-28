package app.lattice.benchmark

import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import androidx.benchmark.macro.*
import androidx.benchmark.macro.junit4.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import org.junit.*
import org.junit.runner.RunWith

private const val TARGET = "app.lattice.benchmarktarget"

/** Use physical gestures; do not retain recycled LazyColumn accessibility nodes. */
private fun scrollHistory(device: UiDevice,bounds: Rect,down: Boolean) {
    val top = bounds.top + bounds.height() / 10
    val bottom = bounds.bottom - bounds.height() / 10
    check(device.swipe(bounds.centerX(),if(down) bottom else top,
        bounds.centerX(),if(down) top else bottom,30)) { "History gesture injection failed" }
    device.waitForIdle()
}

/** Provision outside measured sections. The helper exists only in the benchmark APK. */
private fun prepareFixture() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val device = UiDevice.getInstance(instrumentation)
    instrumentation.context.startActivity(Intent().setComponent(ComponentName(TARGET,"app.lattice.BenchmarkSetupActivity"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    check(device.wait(Until.hasObject(By.desc("Open history")),20_000)) { "Benchmark setup did not launch Lattice" }
    device.findObject(By.desc("Open history")).click()
    check(device.wait(Until.hasObject(By.text("Designing a calmer workspace")),20_000)) { "External fixture not connected; refusing a no-op benchmark" }
    device.findObject(By.desc("Close history")).click()
    device.waitForIdle()
}

@RunWith(AndroidJUnit4::class)
class LatticeBenchmark {
    @get:Rule val benchmark = MacrobenchmarkRule()
    @Before fun setup() = prepareFixture()
    @Test fun coldStartup() = benchmark.measureRepeated(
        packageName = TARGET,metrics = listOf(StartupTimingMetric(),FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.UseIfAvailable),
        iterations = 5,startupMode = StartupMode.COLD,
        setupBlock = { pressHome() },measureBlock = { startActivityAndWait() })
    @Test fun historyScroll() = benchmark.measureRepeated(
        packageName = TARGET,metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.UseIfAvailable),iterations = 3,
        setupBlock = {
            startActivityAndWait()
            // A warm iteration may resume the drawer left open by the prior one.
            device.findObject(By.desc("Close history"))?.click()
            check(device.wait(Until.hasObject(By.desc("Open history")),10_000))
            device.findObject(By.desc("Open history")).click()
            check(device.wait(Until.hasObject(By.desc("Conversation history")),5_000))
            // The redesigned drawer initially shows five recent rows, which fit
            // without scrolling. Expand the real inventory before measuring.
            device.findObject(By.text("See all…"))?.click()
            check(device.wait(Until.hasObject(By.desc("Conversation history").scrollable(true)),5_000)) {
                "Expanded history did not become scrollable"
            }
            device.waitForIdle()
            val bounds = checkNotNull(device.findObject(By.desc("Conversation history"))).visibleBounds
            repeat(4) {
                if(!device.hasObject(By.text("Designing a calmer workspace"))) scrollHistory(device,bounds,false)
            }
            check(device.hasObject(By.text("Designing a calmer workspace"))) { "History did not return to its first row" }
            scrollHistory(device,bounds,true)
            check(device.wait(Until.gone(By.text("Designing a calmer workspace")),5_000)) {
                "History gesture did not move the first row offscreen"
            }
            scrollHistory(device,bounds,false)
            check(device.wait(Until.hasObject(By.text("Designing a calmer workspace")),5_000)) {
                "History reverse gesture did not restore the first row"
            }
        },measureBlock = {
            val bounds = checkNotNull(device.findObject(By.desc("Conversation history"))).visibleBounds
            repeat(4) {
                scrollHistory(device,bounds,true)
                scrollHistory(device,bounds,false)
            }
        })
}

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()
    @Before fun setup() = prepareFixture()
    @Test fun generate() = rule.collect(packageName = TARGET,includeInStartupProfile = false) {
        pressHome(); startActivityAndWait()
        check(device.wait(Until.hasObject(By.desc("Open history")),10_000))
        device.findObject(By.desc("Open history")).click()
        check(device.wait(Until.hasObject(By.text("Code, tables & streaming")),10_000))
        device.findObject(By.text("Code, tables & streaming")).click()
        check(device.wait(Until.hasObject(By.desc("Conversation messages")),10_000))
        device.waitForIdle()
        device.findObject(By.desc("Message input")).click()
        device.pressBack(); device.waitForIdle()
    }
}
