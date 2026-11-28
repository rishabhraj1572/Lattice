package app.lattice.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lattice.data.readBounded
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.journeyapps.barcodescanner.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Native camera preview and offline image decoding. Neither images nor decoded text are logged. */
@Composable fun QrScanner(onDismiss: () -> Unit, onResult: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val currentResult by rememberUpdatedState(onResult)
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    val hasFlash = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH) }
    var permission by remember { mutableStateOf(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var denied by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var decoding by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<BarcodeView?>(null) }
    var handled by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> permission = granted; denied = !granted }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri != null && !decoding) scope.launch {
            decoding = true; error = null
            try {
                val text = withContext(Dispatchers.IO) { QrImageDecoder.decode(context.contentResolver,uri) }
                handled = true; currentResult(text)
            } catch(c: CancellationException) { throw c }
            catch(_: Exception) { error = "No readable connection QR was found. Choose a clear image containing one QR code." }
            finally { decoding = false }
        }
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _,_ ->
            resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            permission = ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(preview,permission,resumed,handled,decoding) {
        val view = preview
        if(permission && resumed && !handled && !decoding) view?.resume() else view?.pause()
        onDispose { view?.pause() }
    }
    LaunchedEffect(torch,preview) { preview?.setTorch(torch) }
    Dialog(onDismissRequest = onDismiss,properties = DialogProperties(usePlatformDefaultWidth = false,securePolicy = SecureFlagPolicy.SecureOn)) {
        Surface(Modifier.fillMaxSize(),color = MaterialTheme.colorScheme.background) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding().padding(20.dp),horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
                    Text("Scan connection QR",style = MaterialTheme.typography.titleLarge,modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close,"Close scanner") }
                }
                Text("Point your camera at the QR shown by OpenWork or OpenCode. The link is never displayed or saved as a photo.",style = MaterialTheme.typography.bodyMedium,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(vertical = 16.dp))
                Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black),contentAlignment = Alignment.Center) {
                    if(permission && hasCamera) AndroidView(factory = { ctx ->
                        BarcodeView(ctx).apply {
                            decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
                            addStateListener(object : CameraPreview.StateListener {
                                override fun previewSized() = Unit
                                override fun previewStarted() = Unit
                                override fun previewStopped() = Unit
                                override fun cameraClosed() = Unit
                                override fun cameraError(e: Exception?) { error = "The camera is unavailable. Close other camera apps, or choose an image instead." }
                            })
                            decodeSingle(object : BarcodeCallback {
                                override fun barcodeResult(result: BarcodeResult?) {
                                    val text = result?.text ?: return
                                    if(!handled) { handled = true; pause(); currentResult(text) }
                                }
                            })
                            preview = this
                        }
                    },modifier = Modifier.fillMaxSize())
                    else Column(Modifier.padding(24.dp),horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.QrCodeScanner,null,tint = Color.White,modifier = Modifier.size(56.dp))
                        Spacer(Modifier.height(16.dp))
                        Text(if(!hasCamera) "No camera detected. Choose a QR image instead." else if(denied) "Camera access is off. You can allow it in settings, or choose an image without camera access." else "Camera access is used only while this scanner is open.",color = Color.White)
                        if(hasCamera) Button(onClick = { if(denied) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:${context.packageName}"))) else requestPermission.launch(Manifest.permission.CAMERA) },modifier = Modifier.padding(top = 16.dp)) { Text(if(denied) "Open camera settings" else "Allow camera") }
                    }
                    if(decoding) CircularProgressIndicator()
                }
                error?.let { Text(it,color = MaterialTheme.colorScheme.error,style = MaterialTheme.typography.bodySmall,modifier = Modifier.padding(top = 12.dp)) }
                Row(Modifier.fillMaxWidth().padding(top = 16.dp),horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { gallery.launch("image/*") },enabled = !decoding,modifier = Modifier.weight(1f).height(52.dp)) { Icon(Icons.Outlined.PhotoLibrary,null); Spacer(Modifier.width(8.dp)); Text("Choose image") }
                    if(hasFlash && permission) OutlinedIconButton(onClick = { torch = !torch },enabled = !decoding,modifier = Modifier.size(52.dp)) { Icon(if(torch) Icons.Outlined.FlashlightOff else Icons.Outlined.FlashlightOn,if(torch) "Turn flashlight off" else "Turn flashlight on") }
                }
                Text("Processed on this device · Screenshots disabled",style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(top = 14.dp,bottom = 8.dp))
            }
        }
    }
}

internal object QrImageDecoder {
    fun decode(resolver: android.content.ContentResolver, uri: Uri): String {
        val bytes = resolver.openInputStream(uri)?.use { it.readBounded(12 * 1024 * 1024 + 1) }
            ?: throw IllegalArgumentException("Image unavailable")
        require(bytes.size <= 12 * 1024 * 1024) { "Image is too large" }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth.toLong() * bounds.outHeight < 200_000_000) { "Invalid image" }
        var sample = 1
        while(maxOf(bounds.outWidth,bounds.outHeight) / sample > 2048) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IllegalArgumentException("Image unavailable")
        return try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
            val source = RGBLuminanceSource(bitmap.width,bitmap.height,pixels)
            val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),DecodeHintType.TRY_HARDER to true)
            val text = try { MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)),hints).text }
                catch(_: NotFoundException) { MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source.invert())),hints).text }
            require(text.length <= 16_384) { "QR payload too large" }
            text
        } finally { bitmap.recycle() }
    }
}
