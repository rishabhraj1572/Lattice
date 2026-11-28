package app.lattice.data

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*
import okhttp3.*
import okio.Buffer
import okio.buffer
import okio.sink

/** Documents are disk-backed, unlike bounded image decoding. No total-duration
 * cutoff for large downloads; the read timeout still detects stalled sockets. */
internal object AttachmentDocumentRead {
    private val client by lazy { OpenCodeApi.defaultClient.newBuilder().callTimeout(0,TimeUnit.SECONDS).build() }
    suspend fun copyTo(request: Request,target: File) {
        val finished = CompletableDeferred<Unit>()
        try { suspendCancellableCoroutine<Unit> { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object: Callback {
            override fun onFailure(call: Call,e: IOException) {
                try { if(continuation.isActive) continuation.resumeWithException(e) }
                finally { finished.complete(Unit) }
            }
            override fun onResponse(call: Call,response: Response) {
                try {
                    response.use { r ->
                        if(r.code != 200) throw IOException("File unavailable (HTTP ${r.code}).")
                        val body = r.body ?: throw IOException("Empty file response.")
                        target.sink().buffer().use { output ->
                            val chunk = Buffer()
                            val source = body.source()
                            while(continuation.isActive) {
                                val n = source.read(chunk,32*1024L)
                                if(n < 0) break
                                output.write(chunk,n)
                            }
                        }
                    }
                    if(continuation.isActive) continuation.resume(Unit)
                } catch(e: Exception) { if(continuation.isActive) continuation.resumeWithException(e) }
                finally { finished.complete(Unit) }
            }
        })
        } } finally {
            // Do not let preview/save cleanup race a callback still writing the
            // private target. Cancellation closes the socket, then joins its writer.
            withContext(NonCancellable) { finished.await() }
        }
    }
}
