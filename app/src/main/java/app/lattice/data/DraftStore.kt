package app.lattice.data

import kotlinx.coroutines.*

/** Main-thread confined drafts: navigation must not cancel unsaved edits. */
class DraftStore(
    private val scope: CoroutineScope,
    private val readStored: suspend (String) -> String,
    private val writeStored: suspend (String,String) -> Unit,
    private val clearStored: suspend () -> Unit,
    private val onFailure: (Throwable) -> Unit = {},
) {
    private val values = mutableMapOf<String,String>()
    private val pending = mutableMapOf<String,String>()
    private val revisions = mutableMapOf<String,Long>()
    private var debounce: Job? = null
    private var writes: Deferred<Unit>? = null
    private var clearGeneration = 0
    private var revision = 0L

    suspend fun read(key: String): String {
        values[key]?.let { return it }
        val generation = clearGeneration
        val stored = readStored(key)
        // An edit or clear during the disk read owns the newer value.
        if(generation != clearGeneration) return values[key].orEmpty()
        return values.getOrPut(key) { stored }
    }

    fun update(key: String,value: String) {
        revisions[key] = ++revision
        values[key] = value
        pending[key] = value
        debounce?.cancel()
        debounce = scope.launch { delay(350); commitPending() }
    }

    fun version(key: String): Long = revisions[key] ?: revision
    fun consume(key: String,expectedVersion: Long): Boolean {
        // A new draft, including identical text typed again, is not the submitted draft.
        if(version(key) != expectedVersion) return false
        update(key,"")
        return true
    }

    fun restoreIfUnchangedEmpty(key: String,expectedVersion: Long,value: String): Boolean {
        if(version(key) != expectedVersion || !values[key].isNullOrEmpty()) return false
        update(key,value)
        return true
    }

    fun flush(): Deferred<Unit>? {
        debounce?.cancel(); debounce = null
        return commitPending()
    }

    fun clear(): Deferred<Unit> {
        debounce?.cancel(); debounce = null
        // Invalidate outstanding consumers/restorers as well as stale disk reads.
        val clearedRevision = ++revision
        revisions.keys.toList().forEach { revisions[it] = clearedRevision }
        pending.clear(); values.clear(); clearGeneration++
        // Serialize the clear after any dispatched write; old text cannot reappear.
        return enqueue { clearStored() }
    }

    private fun commitPending(): Deferred<Unit>? {
        if(pending.isEmpty()) return writes
        val batch = pending.toMap(); pending.clear()
        val versions = batch.keys.associateWith(::version); val generation = clearGeneration
        return enqueue(onFailure = {
            if(generation == clearGeneration) batch.forEach { (key,value) ->
                if(version(key) == versions[key] && key !in pending) pending[key] = value
            }
        }) { batch.forEach { (key,value) -> writeStored(key,value) } }
    }

    private fun enqueue(onFailure: () -> Unit = {},block: suspend () -> Unit): Deferred<Unit> {
        val previous = writes
        val result = CompletableDeferred<Unit>()
        writes = result
        val job = scope.launch {
            try { previous?.join(); block(); result.complete(Unit) }
            catch(c: CancellationException) { result.cancel(c); throw c }
            catch(failure: Exception) { onFailure(); this@DraftStore.onFailure(failure); result.completeExceptionally(failure) }
        }
        job.invokeOnCompletion { if(it is CancellationException) result.cancel(it) }
        return result
    }
}
