package app.lattice.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Base64InputStream
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.key.Keyer
import coil.request.Options
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal object AttachmentRemoteRead {
    const val maxBytes = 20L * 1024 * 1024
    /** Body consumption stays owned by a cancellable call, and response.use
     * closes sockets on success, failure and cancellation, before Coil decodes. */
    suspend fun fetch(request: Request,client: OkHttpClient = OpenCodeApi.defaultClient): Pair<Buffer,String?> = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object: Callback {
            override fun onFailure(call: Call,e: IOException) { if(continuation.isActive) continuation.resumeWithException(e) }
            override fun onResponse(call: Call,response: Response) {
                response.use { r ->
                    try {
                        if(!r.isSuccessful) throw IOException("File unavailable (HTTP ${r.code}).")
                        val body = r.body ?: throw IOException("Empty file response.")
                        if(body.contentLength() > maxBytes) throw IOException("File exceeds 20 MiB.")
                        val result = Buffer(); val source = body.source()
                        while(true) {
                            if(!continuation.isActive) return
                            val n = source.read(result,minOf(32 * 1024L,maxBytes + 1 - result.size))
                            if(n < 0) break
                            if(result.size > maxBytes) throw IOException("File exceeds 20 MiB.")
                        }
                        if(continuation.isActive) continuation.resume(result to body.contentType()?.toString())
                    } catch(e: Exception) { if(continuation.isActive) continuation.resumeWithException(e) }
                }
            }
        })
    }
}

internal object AttachmentRequestPolicy {
    fun request(uri: String,profile: ServerProfile?): Request {
        val base = profile?.let { EndpointPolicy.validate(it) }
        val url = uri.toHttpUrlOrNull() ?: base?.resolve(uri) ?: throw IOException("Image address unavailable.")
        val sameOrigin = base != null && url.scheme == base.scheme && url.host == base.host && url.port == base.port
        require(url.username.isEmpty() && url.password.isEmpty()) { "Credentials in image URLs are not supported." }
        require(url.isHttps || sameOrigin && profile?.allowLocalHttp == true) { "Insecure remote image blocked." }
        val request = Request.Builder().url(url).header("Accept","image/*")
        // The shared client refuses redirects; no credential forwarding to another origin.
        if(sameOrigin) profile?.authenticate(request)
        return request.build()
    }
}

/** Never stringify image bytes, signed URLs or credentials into Coil diagnostics. */
class AttachmentImage(val uri: String,val profile: ServerProfile?) {
    override fun toString() = "AttachmentImage([private])"
    class Key: Keyer<AttachmentImage> {
        override fun key(data: AttachmentImage,options: Options): String = java.security.MessageDigest.getInstance("SHA-256")
            .digest(((data.profile?.let(LocalCache::scope) ?: "local") + ":" + data.uri).toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
    class Factory(private val context: Context): Fetcher.Factory<AttachmentImage> {
        override fun create(data: AttachmentImage,options: Options,imageLoader: ImageLoader): Fetcher = Fetcher {
            // Coil owns this context through fetch AND decode. The nested IO context
            // completes when fetch returns, before a lazy ImageSource is consumed.
            val owner = currentCoroutineContext()
            withContext(Dispatchers.IO) {
                val uri = data.uri
                var mime: String? = null
                val source: Source = when {
                    uri.startsWith("data:") -> {
                        val comma = uri.indexOf(','); require(comma in 5..256) { "Invalid inline image." }
                        val header = uri.substring(5,comma); mime = header.substringBefore(';')
                        require(header.endsWith(";base64")) { "Unsupported inline image encoding." }
                        require(uri.length - comma <= 28 * 1024 * 1024) { "Inline preview exceeds the image limit." }
                        Base64InputStream(ByteArrayInputStream(uri.substring(comma+1).toByteArray(Charsets.US_ASCII)),Base64.DEFAULT).source()
                    }
                    uri.startsWith("content:") -> (context.contentResolver.openInputStream(Uri.parse(uri)) ?: throw IOException("Image unavailable.")).source()
                    uri.startsWith("file:") -> File(Uri.parse(uri).path ?: "").source()
                    uri.startsWith("/") && !uri.startsWith("//") && !uri.startsWith("/api/") -> File(uri).source()
                    else -> {
                        val (body,contentType) = AttachmentRemoteRead.fetch(AttachmentRequestPolicy.request(uri,data.profile))
                        mime = contentType
                        body
                    }
                }
                val bounded = object: ForwardingSource(source) {
                    var read = 0L
                    override fun read(sink: Buffer,byteCount: Long): Long {
                        owner.ensureActive()
                        val n = super.read(sink,byteCount); if(n > 0) read += n
                        if(read > 20L * 1024 * 1024) { close(); throw IOException("Image preview exceeds 20 MiB.") }
                        return n
                    }
                }
                SourceResult(ImageSource(bounded.buffer(),context),mime,if(uri.startsWith("http") || uri.startsWith("/api/")) DataSource.NETWORK else DataSource.DISK)
            }
        }
    }
}
