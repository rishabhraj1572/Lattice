package app.lattice

import android.graphics.*
import android.os.Debug
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import java.io.File
import java.io.OutputStream
import java.net.URI
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okio.buffer
import okio.sink
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Synthetic images only. Measures sequential preparation/streaming, not live model capacity. */
@RunWith(AndroidJUnit4::class)
class Phase4ImageLoadTest {
    @Test fun progressivePreparationAndOneShotStreamingKeepAllImagesAndBoundMemory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("Never run synthetic file preparation over production data","app.lattice.debug",context.packageName)
        val dir = File(context.getExternalFilesDir(null),"phase4-image-load").apply { mkdirs() }
        val source = File(File(context.cacheDir,"captures").apply { mkdirs() },"phase4-synthetic-document.jpg")
        val bitmap = Bitmap.createBitmap(4096,3072,Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 68f }
            repeat(30) { drawText("LATTICE P4 · ROW ${it+1} · 1234567890 · READABLE SYNTHETIC TEXT",60f,120f + it*94f,paint) }
        }
        source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG,96,it)) }; bitmap.recycle()
        val uri = FileProvider.getUriForFile(context,"${context.packageName}.camera",source)
        val store = AttachmentStore(context)
        val samples = mutableListOf<JsonElement>()
        try {
            for(count in listOf(1,5,10,25,50,100)) {
                val prepared = mutableListOf<Attachment>()
                val runtime = Runtime.getRuntime()
                var peakJava = runtime.totalMemory()-runtime.freeMemory(); var peakNative = Debug.getNativeHeapAllocatedSize()
                val sampling = launch(Dispatchers.Default) { while(isActive) {
                    peakJava = maxOf(peakJava,runtime.totalMemory()-runtime.freeMemory()); peakNative = maxOf(peakNative,Debug.getNativeHeapAllocatedSize()); delay(25)
                } }
                try {
                    val start = System.nanoTime()
                    withContext(Dispatchers.IO) { repeat(count) { prepared += store.prepare(uri) } }
                    val ready = System.nanoTime(); AttachmentPolicy.validate(prepared)
                    assertEquals(count,prepared.size)
                    val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(File(URI(prepared.first().uri)).path,dimensions)
                    assertEquals(2560,dimensions.outWidth); assertEquals(1920,dimensions.outHeight)
                    if(count == 1) File(URI(prepared.first().uri)).copyTo(File(dir,"prepared-readable-document.jpg"),overwrite = true)
                    val body = StreamingPrompt(obj("text" to "Synthetic streamed image load; not submitted".j()),prepared) { _,_ -> }
                    var bytes = 0L
                    val output = object: OutputStream() {
                        override fun write(value: Int) { bytes++ }
                        override fun write(buffer: ByteArray,offset: Int,length: Int) { bytes += length }
                    }.sink().buffer()
                    withContext(Dispatchers.IO) { body.writeTo(output); output.flush() }
                    val streamed = System.nanoTime()
                    assertEquals(body.contentLength(),bytes)
                    sampling.cancelAndJoin()
                    samples += obj("count" to JsonPrimitive(count),"preparedCount" to JsonPrimitive(prepared.size),
                        "preparationMs" to JsonPrimitive((ready-start)/1e6),"streamToCountingSinkMs" to JsonPrimitive((streamed-ready)/1e6),
                        "preparedBytes" to JsonPrimitive(prepared.sumOf { it.size.toLong() }),"wireBytes" to JsonPrimitive(bytes),
                        "peakSampledJavaBytes" to JsonPrimitive(peakJava),"peakSampledNativeHeapBytes" to JsonPrimitive(peakNative))
                    File(dir,"result.json").writeText(obj("kind" to "synthetic-debug-emulator-image-preparation".j(),
                        "source" to "One repeated 4096x3072 synthetic text document; not varied camera photographs".j(),
                        "networkOrProviderMeasured" to JsonPrimitive(false),"memorySamplingMs" to JsonPrimitive(25),"samples" to JsonArray(samples)).toString())
                } finally { sampling.cancelAndJoin(); store.discard(prepared) }
            }
        } finally { source.delete() }
    }
}
