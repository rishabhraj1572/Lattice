package app.lattice

import android.app.Application
import androidx.room.Room
import app.lattice.data.*
import kotlinx.coroutines.*

open class LatticeApplication: Application(), coil.ImageLoaderFactory {
    // Short best-effort cleanup may outlive Activity/ViewModel destruction. No
    // timer expires an open chat, and this is not an OS/process-death guarantee.
    internal val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    // One write chain survives ViewModel recreation; a new owner restores only after it drains.
    internal var deviceReadWrite: Job? = null
    internal var temporaryTaskRemoved: (() -> Unit)? = null
    // Overridable storage lets synthetic ViewModel tests use a fresh preference
    // store and in-memory Room database without opening any saved connection.
    open val settings by lazy { Settings(this) }
    open val cache by lazy { LocalCache(Room.databaseBuilder(this,LatticeDatabase::class.java,"lattice-cache.db").build()) { settings.string("cache","true") == "true" } }
    override fun newImageLoader() = coil.ImageLoader.Builder(this)
        .components { add(AttachmentImage.Key()); add(AttachmentImage.Factory(this@LatticeApplication)) }
        .memoryCache { coil.memory.MemoryCache.Builder(this).maxSizeBytes(40 * 1024 * 1024).build() }
        .diskCachePolicy(coil.request.CachePolicy.DISABLED)
        .build()
}
