package app.lattice.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.journeyapps.barcodescanner.CameraPreview
import com.journeyapps.barcodescanner.SourceData
import com.journeyapps.barcodescanner.camera.PreviewCallback
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*

/** In-app live preview. One shutter press writes and attaches a frame; no review screen. */
@Composable internal fun CameraCapture(request: Int,ownerKey: String,instance: String,ready: Boolean,onBegin: () -> Boolean,
    onCaptured: (Uri,File,String,Boolean) -> Unit,onCancel: () -> Unit,onError: (String) -> Unit) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    var launched by rememberSaveable { mutableIntStateOf(0) }
    var captureOwner by rememberSaveable { mutableStateOf("") }
    var captureInstance by rememberSaveable { mutableStateOf("") }
    var permissionGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    fun cancel() { open = false; onCancel() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionGranted = granted
        if(!granted && open) { cancel(); onError("Camera access was not granted. Existing attachments and draft are unchanged.") }
    }
    LaunchedEffect(request) {
        if(request > launched) {
            launched = request
            if(!open && onBegin()) {
                if(!context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
                    onCancel(); onError("No camera is available. Use Photos or Files instead.")
                } else {
                    captureOwner = ownerKey; captureInstance = instance; open = true
                    permissionGranted = ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    if(!permissionGranted)
                        permission.launch(Manifest.permission.CAMERA)
                }
            }
        }
    }
    LaunchedEffect(ownerKey) { if(open && captureOwner != ownerKey) cancel() }
    if(open) InAppCamera(ready,permissionGranted,onClose = ::cancel,onCaptured = { uri,file ->
        open = false
        onCaptured(uri,file,captureOwner,captureInstance != instance)
    })
}

@Composable private fun InAppCamera(ready: Boolean,permissionGranted: Boolean,onClose: () -> Unit,onCaptured: (Uri,File) -> Unit) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val currentCaptured by rememberUpdatedState(onCaptured)
    var preview by remember { mutableStateOf<CameraPreview?>(null) }
    var previewReady by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var permission by remember(permissionGranted) { mutableStateOf(permissionGranted) }
    var capturing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _,_ ->
            resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            permission = ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(preview,resumed,permission) {
        val view = preview
        if(resumed && permission) view?.resume() else view?.pause()
        onDispose { view?.pause() }
    }
    Dialog(onDismissRequest = onClose,properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding(),horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Close,"Close camera",tint = Color.White) }
                Text("Take a photo",color = Color.White,style = MaterialTheme.typography.titleMedium)
            }
            Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment = Alignment.Center) {
                if(permission) AndroidView(factory = { ctx -> CameraPreview(ctx).apply {
                    addStateListener(object: CameraPreview.StateListener {
                        override fun previewSized() = Unit
                        override fun previewStarted() { previewReady = true; error = null }
                        override fun previewStopped() { previewReady = false }
                        override fun cameraClosed() { previewReady = false }
                        override fun cameraError(e: Exception?) { previewReady = false; error = "The camera is unavailable. Close and reopen it, or use Photos or Files." }
                    })
                    preview = this
                } },modifier = Modifier.fillMaxSize())
                else Text("Waiting for camera access…",color = Color.White)
            }
            error?.let { Text(it,color = Color.White,modifier = Modifier.padding(16.dp)) }
            Button(enabled = ready && resumed && previewReady && !capturing,onClick = {
                val camera = preview?.cameraInstance ?: return@Button
                capturing = true; error = null
                scope.launch {
                    var file: File? = null; var delivered = false
                    try {
                        val frame = withTimeout(10_000) {
                            suspendCancellableCoroutine<SourceData> { continuation ->
                                camera.requestPreview(object: PreviewCallback {
                                    override fun onPreview(source: SourceData) { if(continuation.isActive) continuation.resume(source) }
                                    override fun onPreviewError(e: Exception) { if(continuation.isActive) continuation.resumeWithException(e) }
                                })
                            }
                        }
                        val target = File(File(context.cacheDir,"captures").apply { mkdirs() },"${UUID.randomUUID()}.jpg")
                        file = target
                        withContext(Dispatchers.IO) {
                            val bitmap = frame.bitmap ?: error("No camera frame")
                            try { target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,95,it)) } }
                            finally { bitmap.recycle() }
                        }
                        ensureActive()
                        currentCaptured(FileProvider.getUriForFile(context,"${context.packageName}.camera",target),target)
                        delivered = true
                    } catch(c: CancellationException) { throw c }
                    catch(_: Exception) { error = "The photo could not be captured. Try again, or use Photos or Files." }
                    finally { if(!delivered) file?.delete(); capturing = false }
                }
            },modifier = Modifier.padding(16.dp).height(60.dp)) {
                if(capturing) CircularProgressIndicator(Modifier.size(24.dp),strokeWidth = 2.dp)
                else Icon(Icons.Outlined.PhotoCamera,null)
                Spacer(Modifier.width(10.dp)); Text(if(capturing) "Attaching…" else "Capture photo")
            }
            Text("Captured photos attach immediately",color = Color.White,style = MaterialTheme.typography.labelSmall,modifier = Modifier.padding(bottom = 20.dp))
        }
    }
}
