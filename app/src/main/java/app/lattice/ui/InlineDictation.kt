package app.lattice.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.util.Locale

/** Owned by one composer. All entry points and Android callbacks run on the main thread.
 * No recorder/file/upload, invented partial transcript, timer-driven waveform, or auto-send. */
internal class InlineDictation(context: Context,private val onResult: (String) -> Unit,private val onError: (String) -> Unit,
    private val recognizerFactory: ((Context) -> SpeechRecognizer)? = null) {
    private val context = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private val session = DictationSession()
    private var timeout: Runnable? = null
    val phase get() = session.phase
    val levels = mutableStateListOf<Float>()
    fun cancel() {
        session.cancel(); timeout?.let(handler::removeCallbacks); timeout = null
        val service = recognizer; recognizer = null
        service?.let { runCatching { it.cancel() }; runCatching { it.destroy() } }
        levels.clear()
    }
    fun start() {
        cancel()
        val ticket = session.begin()
        try {
            val service = if(recognizerFactory != null) recognizerFactory(context) else {
                val onDevice = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
                if(!onDevice && !SpeechRecognizer.isRecognitionAvailable(context)) {
                    cancel(); onError("No Android speech recognition service is available. Install or enable a speech service to dictate."); return
                }
                if(onDevice && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context)
            }
            recognizer = service
            fun current() = session.current(ticket)
            fun fail(message: String) { if(current()) { cancel(); onError(message) } }
            service.setRecognitionListener(object: RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { session.listening(ticket) }
                override fun onBeginningOfSpeech() { session.listening(ticket) }
                override fun onRmsChanged(rmsdB: Float) {
                    if(current() && phase == DictationPhase.Listening && rmsdB.isFinite()) {
                        if(levels.size == 40) levels.removeAt(0)
                        levels += ((rmsdB + 2f) / 14f).coerceIn(0f,1f)
                    }
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { if(session.transcribe(ticket)) armTimeout(ticket) }
                override fun onError(error: Int) = fail(when(error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone access was denied. Allow it in Android Settings to dictate."
                    SpeechRecognizer.ERROR_NO_MATCH,SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech was recognised. Your draft is unchanged."
                    SpeechRecognizer.ERROR_NETWORK,SpeechRecognizer.ERROR_NETWORK_TIMEOUT,SpeechRecognizer.ERROR_SERVER -> "Android's speech service could not transcribe. Check its connection or offline language pack. Your draft is unchanged."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Android's speech service is busy. Try again when it is available."
                    SpeechRecognizer.ERROR_AUDIO -> "Android could not open microphone audio. Check whether another app is recording. Your draft is unchanged."
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "The speech service does not support this language. Choose a supported Android language. Your draft is unchanged."
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "The speech language pack is unavailable. Download it in Android's speech settings. Your draft is unchanged."
                    else -> "Android dictation failed (code $error). Your draft is unchanged."
                })
                override fun onResults(results: Bundle?) {
                    if(!current()) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
                    cancel()
                    if(text.isNotEmpty()) onResult(text) else onError("No speech was recognised. Your draft is unchanged.")
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int,params: Bundle?) = Unit
            })
            service.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,Locale.getDefault().toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false))
            if(session.current(ticket) && phase != DictationPhase.Transcribing) armTimeout(ticket,60_000)
        } catch(_: Exception) { cancel(); onError("Android's speech service could not start. Your draft is unchanged.") }
    }
    private fun armTimeout(ticket: Int,delay: Long = 20_000) {
        timeout?.let(handler::removeCallbacks)
        timeout = Runnable { if(session.current(ticket)) { cancel(); onError("Dictation timed out. Your draft is unchanged.") } }.also { handler.postDelayed(it,delay) }
    }
    fun stop() {
        val ticket = session.currentTicket()
        if(!session.transcribe(ticket)) return
        armTimeout(ticket)
        try { recognizer?.stopListening() } catch(_: Exception) { cancel(); onError("Dictation could not finish. Your draft is unchanged.") }
    }
}

@Composable internal fun DictationControls(dictation: InlineDictation) {
    val label = when(dictation.phase) { DictationPhase.Starting -> "Starting microphone…"; DictationPhase.Listening -> "Listening"; DictationPhase.Transcribing -> "Transcribing…"; else -> "Dictation" }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { stateDescription = label; liveRegion = LiveRegionMode.Polite },verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        IconButton(onClick = dictation::cancel) { Icon(Icons.Outlined.Close,"Cancel dictation") }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(label,style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
            val color = MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxWidth().height(27.dp).clearAndSetSemantics { }) {
                val gap = size.width / 40f
                for(index in 0 until 40) {
                    val level = dictation.levels.getOrNull(index - (40 - dictation.levels.size)) ?: 0f
                    val half = (size.height * .45f * level).coerceAtLeast(.7.dp.toPx())
                    val x = gap * (index + .5f)
                    drawLine(color.copy(alpha = if(dictation.phase == DictationPhase.Transcribing) .45f else .9f),Offset(x,size.height/2-half),Offset(x,size.height/2+half),2.dp.toPx(),StrokeCap.Round)
                }
            }
        }
        IconButton(onClick = dictation::stop,enabled = dictation.phase != DictationPhase.Transcribing) {
            if(dictation.phase == DictationPhase.Transcribing) CircularProgressIndicator(Modifier.size(21.dp),strokeWidth = 2.dp)
            else Icon(Icons.Outlined.Check,"Complete dictation")
        }
    }
}
