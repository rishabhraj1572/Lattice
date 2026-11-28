package app.lattice

import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Explicit opt-in, SDK-only in-place-install witness. Never exports preferences,
 * filenames, content hashes or credentials; the private comparison stays in the UID.
 * Does not launch MainActivity, write app settings or mutate any server resource. */
@RunWith(AndroidJUnit4::class)
class Phase5InstalledStateTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val marker get() = File(context.filesDir,"phase5-preservation-snapshot.json")
    private fun sha(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(32*1024)
            while(true) { val n = input.read(buffer); if(n < 0) break; digest.update(buffer,0,n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
    private fun snapshot(): JSONObject {
        val preferences = File(context.filesDir,"datastore/lattice.preferences_pb")
        assertTrue("An existing persisted profile/settings store is required",preferences.isFile)
        val attachments = JSONObject()
        val root = File(context.filesDir,"attachment-drafts")
        if(root.isDirectory) root.walkTopDown().filter(File::isFile).sortedBy { it.relativeTo(root).path }.forEach {
            attachments.put(it.relativeTo(root).path,sha(it))
        }
        val info = context.packageManager.getPackageInfo(context.packageName,0)
        return JSONObject().put("uid",Process.myUid()).put("firstInstallTime",info.firstInstallTime)
            .put("preferences",sha(preferences)).put("attachments",attachments)
    }
    private fun report(stage: String,values: JSONObject) {
        val output = File(context.getExternalFilesDir(null),"phase5-installed-state").apply { mkdirs() }
        val info = context.packageManager.getPackageInfo(context.packageName,0)
        File(output,"$stage.json").writeText(values.put("kind","in-place-installed-state-witness")
            .put("stage",stage).put("versionName",info.versionName).put("versionCode",info.longVersionCode)
            .put("uid",Process.myUid()).put("credentialsExported",false).put("serverMutations",0).toString())
    }
    private fun requireOptIn(stage: String) {
        Assume.assumeTrue("Production-UID preservation witness requires explicit stage opt-in",
            context.packageName == "app.lattice" && InstrumentationRegistry.getArguments().getString("phase5Preservation") == stage)
    }
    @Test fun captureBeforeInPlaceInstall() {
        requireOptIn("capture")
        assertFalse("Refuse to overwrite an earlier private preservation witness",marker.exists())
        val before = snapshot(); marker.writeText(before.toString())
        report("before",JSONObject().put("captured",true).put("preparedFileCount",before.getJSONObject("attachments").length()))
    }
    @Test fun verifyAfterInPlaceInstall() {
        requireOptIn("verify")
        assertTrue("Capture the witness before the in-place install",marker.isFile)
        val before = JSONObject(marker.readText()); val after = snapshot()
        val sameUid = before.getInt("uid") == after.getInt("uid")
        val sameInstall = before.getLong("firstInstallTime") == after.getLong("firstInstallTime")
        val samePreferences = before.getString("preferences") == after.getString("preferences")
        val oldFiles = before.getJSONObject("attachments"); val newFiles = after.getJSONObject("attachments")
        val sameFiles = oldFiles.length() == newFiles.length() && oldFiles.keys().asSequence().all {
            newFiles.has(it) && oldFiles.getString(it) == newFiles.getString(it)
        }
        report("after",JSONObject().put("sameUid",sameUid).put("sameFirstInstallTime",sameInstall)
            .put("preferencesByteIdentical",samePreferences).put("preparedFilesByteIdentical",sameFiles)
            .put("preparedFileCount",newFiles.length()).put("scope","Persisted state at Phase 5 capture; not pre-Quick-Boot historical state"))
        assertTrue("Production UID changed",sameUid); assertTrue("First installation identity changed",sameInstall)
        assertTrue("Persisted preferences/drafts/profile store changed",samePreferences)
        assertTrue("Prepared attachment files/manifests changed",sameFiles)
    }
}
