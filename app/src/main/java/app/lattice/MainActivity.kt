package app.lattice

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import app.lattice.ui.LatticeApp

class MainActivity: ComponentActivity() {
    private lateinit var chatModel: ChatViewModel
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        chatModel = ViewModelProvider(this)[ChatViewModel::class.java]
        enableEdgeToEdge()
        setContent { LatticeApp(chatModel) }
        consumeConnectionIntent(intent)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeConnectionIntent(intent)
    }
    override fun onDestroy() {
        // Configuration changes, Home, settings and image dialogs are not exits.
        // ON_DESTROY can already have cleared the store. Never ask the provider
        // for a model here: that would initialize a replacement while exiting.
        if(isFinishing && !isChangingConfigurations && ::chatModel.isInitialized) chatModel.exitTemporary()
        super.onDestroy()
    }
    private fun consumeConnectionIntent(incoming: Intent?) {
        if(incoming?.action == TaskNotifications.OPEN) {
            val profileId = incoming.getStringExtra(TaskNotifications.PROFILE).orEmpty()
            val scope = incoming.getStringExtra(TaskNotifications.SCOPE).orEmpty()
            val session = incoming.getStringExtra(TaskNotifications.SESSION).orEmpty()
            clearEntryIntent()
            chatModel.openTaskNotification(profileId,scope,session)
            return
        }
        if(incoming?.action != Intent.ACTION_VIEW) return
        val raw = incoming.dataString ?: return
        // Do not retain the one-use link in Activity state or expose it through later intent inspection.
        incoming.data = null
        clearEntryIntent()
        chatModel.connectLink(raw)
    }
    private fun clearEntryIntent() {
        // A neutral launcher identity survives recreation without replaying entry data.
        // Keep the normal action/category so lifecycle observers can still identify us.
        intent = Intent(this,MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    }
}
