package app.lattice

import android.content.Intent
import androidx.activity.ComponentActivity
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import app.lattice.data.OpenCodeApi
import app.lattice.data.ServerProfile
import kotlinx.coroutines.launch

/** Included only in the isolated benchmarktarget APK, never in a production APK. */
class BenchmarkSetupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val app = application as LatticeApplication
            val profile = ServerProfile(id = "benchmark-fixture",name = "Benchmark · synthetic fixture",
                url = "http://10.0.2.2:4103",allowLocalHttp = true)
            OpenCodeApi(profile).call("/test/reset","POST",scoped = false)
            app.settings.saveProfiles(listOf(profile))
            app.settings.put("activeProfile",profile.id)
            app.settings.put("theme","Light")
            startActivity(Intent(this@BenchmarkSetupActivity,MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            finish()
        }
    }
}
