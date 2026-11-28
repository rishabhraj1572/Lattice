package app.lattice.benchmark

import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs
import java.util.concurrent.TimeoutException

/** External, isolated, single-send interaction recording; no provisioning or audio input.
 * Selection actions use native accessibility, edits use key events and drags use touch events.
 * Screenshots/polls are observations, not physical presentation or a latency benchmark.
 */
@RunWith(AndroidJUnit4::class)
class Phase3IntegratedInteractionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val target = "app.lattice.benchmarktarget"
    private val stages = JSONArray()
    private lateinit var output: File
    private fun clearCache() { if(Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache() }
    private fun await(label: String,timeout: Long = 15_000,condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeout
        while(SystemClock.elapsedRealtime() < end) {
            clearCache()
            if(condition()) return
            SystemClock.sleep(16)
        }
        error("Timed out observing $label; do not replay uncertain sends")
    }
    private fun metrics(): JSONObject {
        val connection = URL("http://10.0.2.2:4103/test/metrics").openConnection() as HttpURLConnection
        connection.connectTimeout = 3000; connection.readTimeout = 3000
        return try { JSONObject(connection.inputStream.bufferedReader().use { it.readText() }) }
        finally { connection.disconnect() }
    }
    private fun field() = device.findObject(By.clazz("android.widget.EditText").pkg(target))
        ?: error("Isolated message field is not visible")
    private fun nativeNode(predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        clearCache()
        fun find(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if(node == null) return null
            if(node.packageName?.toString() == target && predicate(node)) return node
            for(i in 0 until node.childCount) find(node.getChild(i))?.let { return it }
            return null
        }
        return find(instrumentation.uiAutomation.rootInActiveWindow)
    }
    private fun editor() = nativeNode { it.className?.toString() == "android.widget.EditText" }
        ?: error("Native isolated editor missing")
    private fun editorTreeSnapshot(root: AccessibilityNodeInfo): JSONArray {
        val rows = JSONArray()
        fun visit(node: AccessibilityNodeInfo,path: String,depth: Int) {
            check(depth <= 8 && rows.length() < 64) { "Unexpected editor subtree; do not broaden the read" }
            rows.put(JSONObject().put("path",path).put("className",node.className?.toString())
                .put("text",node.text?.toString()).put("contentDescription",node.contentDescription?.toString())
                .put("focused",node.isFocused).put("editable",node.isEditable).put("enabled",node.isEnabled)
                .put("selectionStart",node.textSelectionStart).put("selectionEnd",node.textSelectionEnd)
                .put("actions",JSONArray(node.actionList.map { it.id })))
            for(i in 0 until node.childCount) node.getChild(i)?.let { visit(it,"$path/$i",depth+1) }
        }
        visit(root,"editor",0)
        return rows
    }
    private fun editorSnapshot(): JSONObject {
        val node = editor()
        return JSONObject().put("text",node.text?.toString()).put("focused",node.isFocused)
            .put("contentDescription",node.contentDescription?.toString())
            .put("editable",node.isEditable).put("enabled",node.isEnabled)
            .put("selectionStart",node.textSelectionStart).put("selectionEnd",node.textSelectionEnd)
            .put("nativeSubtree",editorTreeSnapshot(node))
            .put("actions",JSONArray(node.actionList.map { JSONObject().put("id",it.id).put("label",it.label?.toString()) }))
    }
    private fun selection(start: Int,end: Int) {
        val node = editor()
        check(node.isFocused && node.textSelectionStart == start && node.textSelectionEnd == end) {
            "Editor lost focus/selection: ${node.isFocused} ${node.textSelectionStart}:${node.textSelectionEnd}, wanted $start:$end"
        }
    }
    private fun imeBounds(): Rect? = instrumentation.uiAutomation.windows
        .filter { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        .map { Rect().also(it::getBoundsInScreen) }
        .filter { it.width() >= device.displayWidth / 2 && it.bottom <= device.displayHeight + 1 }
        .maxByOrNull { it.height() }
    private fun fullIme(): Boolean {
        val bounds = imeBounds() ?: return false
        val density = instrumentation.context.resources.displayMetrics.density
        return bounds.height() >= 180 * density && bounds.height() >= device.displayHeight * .20f
    }
    private fun requireImeAndControls() {
        check(fullIme()) { "A toolbar does not satisfy the >=180dp and >=20% full-IME contract" }
        val top = imeBounds()!!.top
        check(field().visibleBounds.bottom <= top)
        listOf("Add attachments or choose model","Send message","Close reasoning selector").forEach { description ->
            device.findObject(By.desc(description))?.let { check(it.visibleBounds.bottom <= top) { "$description overlaps IME" } }
        }
    }
    private fun showFullIme() {
        field().click()
        SystemClock.sleep(300)
        if(!fullIme()) device.findObject(By.desc("Open more keyboard options"))?.let { options ->
            options.click()
            await("observed Show on-screen keyboard action") { device.hasObject(By.text("Show on-screen keyboard")) }
            device.findObject(By.text("Show on-screen keyboard")).click()
        }
        await("strict full software keyboard") { fullIme() }
        requireImeAndControls()
    }
    private fun capture(name: String,extra: JSONObject = JSONObject()) {
        clearCache()
        val stamp = SystemClock.elapsedRealtimeNanos()
        val row = JSONObject().put("name",name).put("observedAtElapsedNs",stamp).put("details",extra)
        fieldOrNull()?.let { row.put("editorBounds",it.visibleBounds.toShortString()) }
        imeBounds()?.let { row.put("imeBounds",it.toShortString()).put("fullIme",fullIme()) }
        row.put("screenshotElapsedNs",SystemClock.elapsedRealtimeNanos())
        check(device.takeScreenshot(File(output,"$name.png")))
        device.dumpWindowHierarchy(File(output,"$name.xml"))
        row.put("captureFinishedElapsedNs",SystemClock.elapsedRealtimeNanos())
        stages.put(row)
        File(output,"stages.json").writeText(stages.toString(2))
        instrumentation.sendStatus(2,Bundle().apply { putString("phase3_integrated_stage",row.toString()) })
    }
    private fun fieldOrNull() = device.findObject(By.clazz("android.widget.EditText").pkg(target))
    private fun overlayLeft() = device.findObject(By.desc("Close history"))?.visibleBounds?.left ?: 0
    private fun settledHistory(open: Boolean) {
        var previous = -1
        var since = SystemClock.elapsedRealtime()
        await("settled history open=$open") {
            val left = overlayLeft()
            val ready = if(open) abs(left - (device.displayWidth * .78f).toInt()) <= 2 &&
                device.findObject(By.desc("Settings"))?.visibleBounds?.right?.let { it < left } == true
            else !device.hasObject(By.desc("Close history"))
            if(!ready || left != previous) { previous = left; since = SystemClock.elapsedRealtime(); false }
            else SystemClock.elapsedRealtime() - since >= 250
        }
    }
    private fun verifyProfile() {
        Configurator.getInstance().waitForIdleTimeout = 0
        Configurator.getInstance().waitForSelectorTimeout = 0
        instrumentation.context.startActivity(Intent().setComponent(ComponentName(target,"app.lattice.MainActivity"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        await("isolated conversation or history") { device.hasObject(By.desc("Open history")) || device.hasObject(By.desc("Close history")) }
        // A retained failure may leave the IME over the sidebar's bottom Settings
        // control. Dismiss it for navigation, never tap through it into Gboard.
        if(fullIme()) { device.pressBack(); await("IME hidden before profile navigation") { !fullIme() } }
        if(!device.hasObject(By.desc("Close history"))) device.findObject(By.desc("Open history")).click()
        settledHistory(true)
        val settings = device.findObject(By.desc("Settings")) ?: error("App Settings control absent")
        check(imeBounds()?.top?.let { settings.visibleBounds.bottom <= it } != false) { "App Settings obscured by IME" }
        settings.click()
        await("selected synthetic profile") { device.hasObject(By.text("Benchmark · synthetic fixture")) }
        device.findObject(By.text("Manage")).click()
        await("selected synthetic endpoint") { device.hasObject(By.text("http://10.0.2.2:4103")) }
        check(device.findObjects(By.text("http://10.0.2.2:4103")).size == 1)
        capture("01-profile-readback")
        device.findObject(By.text("Done")).click()
        await("closed connections") { !device.hasObject(By.text("http://10.0.2.2:4103")) }
        device.findObject(By.desc("Close settings")).click()
        await("closed settings") { !device.hasObject(By.desc("Close settings")) }
        if(device.hasObject(By.desc("Close history"))) device.pressBack()
        settledHistory(false)
        await("retained idle composer") { fieldOrNull() != null }
        check(!device.hasObject(By.desc("New conversation"))) { "Existing conversation requires a separate recovery plan; do not clear it" }
    }
    private fun openModelSheet(expectedModel: String? = null): String {
        device.findObject(By.desc("Add attachments or choose model")).click()
        await("current model menu") { device.hasObject(By.text("Attach files")) }
        val currentModel = listOf("Server default","Fixture model").filter { device.findObjects(By.text(it)).size == 1 }.single()
        check(expectedModel == null || currentModel == expectedModel) { "Actual model differs from expected restoration model" }
        check(device.hasObject(By.text("Reasoning / model variant")) == (currentModel == "Fixture model")) {
            "Current model and actual variant availability disagree"
        }
        device.findObject(By.text(currentModel)).click()
        await("actual fixture model picker") {
            device.hasObject(By.text("Make it your own")) && device.hasObject(By.text("Fixture model")) &&
                 device.hasObject(By.text("fixture · 128k context")) && device.hasObject(By.text("Server default"))
        }
        return currentModel
    }
    private fun chooseModel(name: String,captureReadback: Boolean = false) {
        check(name in listOf("Server default","Fixture model"))
        device.findObject(By.text(name)).click()
        await("closed model picker after selecting $name") {
            !device.hasObject(By.text("Make it your own")) && fieldOrNull() != null
        }
        device.findObject(By.desc("Add attachments or choose model")).click()
        await("selected model menu read-back $name") {
            device.hasObject(By.text("Attach files")) && device.findObjects(By.text(name)).size == 1
        }
        check(device.hasObject(By.text("Reasoning / model variant")) == (name == "Fixture model"))
        if(captureReadback) capture("02b-model-readback",JSONObject().put("selectedModel",name).put("provider","fixture"))
        device.pressBack()
        await("closed selected-model menu") { !device.hasObject(By.text("Attach files")) }
    }
    private fun variantButton() = device.findObject(By.descStartsWith("Reasoning variant:")) ?: error("Actual variant control absent")
    private fun chooseVariant(value: String) {
        variantButton().click()
        await("actual supported variant choices") {
            listOf("Default","thoughtful","fast").all { device.hasObject(By.text(it)) } && device.hasObject(By.desc("Model variant"))
        }
        device.findObjects(By.text(value.ifBlank { "Default" })).first { it.isClickable }.click()
        await("rendered selected variant $value") {
            val slider = nativeNode { it.contentDescription?.toString() == "Model variant" }
            Build.VERSION.SDK_INT >= 30 && slider?.stateDescription?.toString() == value.ifBlank { "Server default" }
        }
    }
    private fun sidebarGestures() {
        val width = device.displayWidth.toFloat(); val y = device.displayHeight * .42f
        var downTime = 0L; var down = false; var x = width * .025f
        fun touch(action: Int,nextX: Float) {
            x = nextX
            if(action == MotionEvent.ACTION_DOWN) { downTime = SystemClock.uptimeMillis(); down = true }
            val event = MotionEvent.obtain(downTime,SystemClock.uptimeMillis(),action,x,y,0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { check(instrumentation.uiAutomation.injectInputEvent(event,true)) }
            finally { event.recycle(); if(action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) down = false }
        }
        fun move(to: Float) {
            val from = x
            repeat(12) { step -> touch(MotionEvent.ACTION_MOVE,from + (to-from)*(step+1)/12); SystemClock.sleep(16) }
        }
        try {
            touch(MotionEvent.ACTION_DOWN,x); move(width * .47f); SystemClock.sleep(100)
            val outward = overlayLeft(); check(outward > width * .25f && outward < width * .70f)
            capture("12-sidebar-held-outward",JSONObject().put("overlayLeft",outward).put("pointerDown",true))
            move(width * .23f); SystemClock.sleep(100)
            val reversed = overlayLeft(); check(reversed > 0 && reversed < outward - width * .10f)
            capture("13-sidebar-held-reversed",JSONObject().put("overlayLeft",reversed).put("pointerDown",true))
            move(width * .76f); SystemClock.sleep(100); touch(MotionEvent.ACTION_UP,x)
            settledHistory(true); capture("14-sidebar-open",JSONObject().put("overlayLeft",overlayLeft()))
            touch(MotionEvent.ACTION_DOWN,width * .90f); move(width * .32f)
            touch(MotionEvent.ACTION_UP,x)
            // Catch the just-started settling animation without a screenshot/poll delaying DOWN.
            SystemClock.sleep(16); touch(MotionEvent.ACTION_DOWN,width * .75f)
            move(width * .91f); SystemClock.sleep(100)
            val caught = overlayLeft(); check(caught > 0 && caught < width * .78f)
            capture("15-sidebar-caught-settle",JSONObject().put("overlayLeft",caught).put("pointerDown",true)
                .put("catchDelayRequestedMs",16).put("note","Touch sequence requests a catch; screenshot does not prove dispatch timing"))
            move(width * .24f); SystemClock.sleep(100); touch(MotionEvent.ACTION_UP,x)
            settledHistory(false); capture("16-sidebar-closed")
        } finally { if(down) touch(MotionEvent.ACTION_CANCEL,x) }
    }
    @Test fun inspectRetainedEditor() {
        val args = InstrumentationRegistry.getArguments()
        val name = args.getString("evidenceName") ?: error("Fresh evidenceName required")
        val expected = args.getString("expectedDraft") ?: error("Exact expected retained draft required")
        check(name.matches(Regex("[a-z0-9][a-z0-9-]{0,63}")))
        output = File(instrumentation.context.getExternalFilesDir(null),"phase3-integrated-$name")
        check(!output.exists() && output.mkdirs()) { "Fresh device evidence directory required" }
        val before = metrics()
        check(listOf("active","pendingAcks","pendingSnapshots").all { before.optInt(it) == 0 })
        Configurator.getInstance().waitForIdleTimeout = 0
        Configurator.getInstance().waitForSelectorTimeout = 0
        // Read-only by default. A separately named explicit diagnosis may perform
        // exactly one advertised selection action; no retry, text mutation or send.
        check(editor().text?.toString() == expected) { "Retained draft differs; leave it untouched" }
        val exerciseSelection = args.getString("exerciseSelection") == "true"
        capture("01-native-editor-readback",editorSnapshot().put("readOnly",!exerciseSelection))
        if(exerciseSelection) {
            val word = args.getString("selectionWord") ?: "alpha"
            check(word in listOf("alpha","beta"))
            val start = expected.indexOf(word); val end = start + word.length
            check(start >= 0 && editor().isFocused && editor().isEditable)
            check(editor().actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_SELECTION })
            var returned = false
            var eventFailure: String? = null
            val event = try {
                instrumentation.uiAutomation.executeAndWaitForEvent({
                    returned = editor().performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION,Bundle().apply {
                        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT,start)
                        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT,end)
                    })
                },{ it.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED && it.packageName?.toString() == target },3000)
            } catch(failure: TimeoutException) { eventFailure = failure.toString(); null }
            SystemClock.sleep(300)
            check(editor().text?.toString() == expected) { "Selection action changed draft text" }
            capture("02-selection-action-result",editorSnapshot().put("actionReturned",returned)
                .put("requestedStart",start).put("requestedEnd",end).put("selectionActionCount",1)
                .put("eventFailure",eventFailure).put("selectionEvent",event?.let {
                    JSONObject().put("fromIndex",it.fromIndex).put("toIndex",it.toIndex).put("itemCount",it.itemCount)
                        .put("text",JSONArray(it.text.map { text -> text.toString() })).put("className",it.className?.toString())
                }))
            event?.recycle()
        }
        check(metrics().toString() == before.toString()) { "Fixture changed during read-only diagnosis" }
    }
    @Test fun integratedSequence() {
        val args = InstrumentationRegistry.getArguments()
        val name = args.getString("evidenceName") ?: error("Fresh evidenceName required")
        val expectedRetainedDraft = args.getString("expectedRetainedDraft") ?: error("Exact expectedRetainedDraft required")
        check(expectedRetainedDraft.isEmpty() || expectedRetainedDraft.startsWith("Synthetic integrated "))
        check(name.matches(Regex("[a-z0-9][a-z0-9-]{0,63}")))
        output = File(instrumentation.context.getExternalFilesDir(null),"phase3-integrated-$name")
        check(!output.exists() && output.mkdirs()) { "Fresh device evidence directory required" }
        val before = metrics()
        check(listOf("active","pendingAcks","pendingSnapshots").all { before.optInt(it) == 0 })
        try {
            // Archive known retained state before navigation or replacement. A true
            // action return, visible highlight, IME dump or wait cannot replace native offsets.
            check(editor().text?.toString() == expectedRetainedDraft) { "Retained draft differs; leave it untouched" }
            capture("00-retained-editor-preflight",editorSnapshot().put("expectedDraft",expectedRetainedDraft).put("readOnly",true))
            val retained = editor()
            check(retained.textSelectionStart >= 0 && retained.textSelectionEnd >= 0) {
                "Native selection read-back unavailable; preserve retained draft and do not navigate, replace or send"
            }
            verifyProfile()
            check(editor().text?.toString() == expectedRetainedDraft) { "Draft changed during navigation; do not replace it" }
            capture("02-idle-composer-retained-draft",editorSnapshot())
            // A server-default selection has no invented model variants. Select a real
            // discovered fixture model through the UI before expecting its variant control.
            val originalModel = openModelSheet()
            capture("02a-model-picker",JSONObject().put("originalModel",originalModel))
            chooseModel("Fixture model",captureReadback = true)
            showFullIme()
            val originalVariant = variantButton().contentDescription.removePrefix("Reasoning variant: ").let { if(it == "Server default") "" else it }
            val draft = "Synthetic integrated $name alpha beta"
            field().text = draft
            await("exact draft focused editable and selection action advertised") {
                val node = editor()
                node.text?.toString() == draft && node.isFocused && node.isEditable && node.isEnabled &&
                    node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_SELECTION }
            }
            val start = draft.indexOf("alpha"); val end = start + 5
            check(editor().performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION,Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT,start)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT,end)
            }))
            selection(start,end); requireImeAndControls(); capture("03-full-ime-selection")
            device.findObject(By.desc("Add attachments or choose model")).click()
            await("attachment menu") { device.hasObject(By.text("Attach files")) }
            selection(start,end); requireImeAndControls()
            check(device.findObject(By.text("Attach files")).visibleBounds.bottom <= imeBounds()!!.top)
            capture("04-attachment-menu")
            device.pressBack(); await("menu dismissed") { !device.hasObject(By.text("Attach files")) }
            selection(start,end); requireImeAndControls(); capture("05-menu-dismissed")
            chooseVariant("thoughtful"); selection(start,end); requireImeAndControls()
            capture("06-thoughtful-selected",JSONObject().put("supportedVariants",JSONArray(listOf("thoughtful","fast"))))
            device.findObject(By.desc("Close reasoning selector")).click()
            await("closed selector") { !device.hasObject(By.desc("Close reasoning selector")) }
            selection(start,end); requireImeAndControls()
            "ALPHA".forEach { check(device.pressKeyCode(KeyEvent.KEYCODE_A + (it - 'A'),KeyEvent.META_SHIFT_ON)) }
            val edited = draft.replaceRange(start,end,"ALPHA")
            await("selected-range replacement via key events") { field().text == edited }
            selection(end,end); capture("07-selection-edited")
            check(metrics().optInt("promptRequests") == before.optInt("promptRequests")) { "Pre-send interaction submitted unexpectedly" }
            val clickNs = SystemClock.elapsedRealtimeNanos()
            device.findObject(By.desc("Send message")).click()
            await("one visible integrated user bubble") { device.findObjects(By.text(edited).clazz("android.widget.TextView")).size == 1 }
            capture("08-user-observed",JSONObject().put("clickDispatchElapsedNs",clickNs))
            await("assistant text") { device.hasObject(By.textStartsWith("This").clazz("android.widget.TextView")) }
            capture("09-response-observed")
            await("fixture inactive and terminal controls") { metrics().optInt("active") == 0 && !device.hasObject(By.desc("Stop generating")) }
            SystemClock.sleep(600)
            check(device.findObjects(By.text(edited).clazz("android.widget.TextView")).size == 1)
            val after = metrics()
            check(after.optInt("promptRequests") - before.optInt("promptRequests") == 1)
            check(after.optInt("promptsAccepted") - before.optInt("promptsAccepted") == 1)
            val variants = after.getJSONArray("promptVariants")
            check(variants.length() == before.optJSONArray("promptVariants")?.length()?.plus(1))
            check(variants.getString(variants.length()-1) == "thoughtful")
            capture("10-response-completed",JSONObject().put("effectiveVariant","thoughtful").put("singleVisibleUser",true))
            if(fullIme()) device.pressBack()
            // Disclosure only: no Continue, permission request, recognizer start or fabricated audio.
            field().click(); await("dictation control") { device.hasObject(By.desc("Dictate message")) }
            device.findObject(By.desc("Dictate message")).click()
            await("Android dictation disclosure") { device.hasObject(By.text("Dictate with Android")) }
            capture("11-dictation-disclosure-no-audio")
            device.findObject(By.text("Cancel")).click()
            await("closed dictation disclosure") { !device.hasObject(By.text("Dictate with Android")) }
            device.pressBack(); SystemClock.sleep(300)
            sidebarGestures()
            showFullIme(); chooseVariant(originalVariant)
            device.findObject(By.desc("Close reasoning selector")).click()
            device.pressBack(); SystemClock.sleep(300)
            openModelSheet("Fixture model"); chooseModel(originalModel)
            if(fullIme()) { device.pressBack(); SystemClock.sleep(300) }
            check(metrics().optInt("promptRequests") - before.optInt("promptRequests") == 1)
            capture("17-finished-variant-restored",JSONObject().put("restoredVariant",originalVariant)
                .put("restoredModel",originalModel).put("audioAcceptance",false))
        } catch(failure: Throwable) {
            try { capture("99-failure",JSONObject().put("exception",failure.toString())) } catch(_: Throwable) { }
            throw failure
        }
    }
}
