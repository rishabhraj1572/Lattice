package app.lattice.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal enum class DictationPhase { Idle, Starting, Listening, Transcribing }

/** Callback tickets and one-way capture phases, independently testable without a microphone. */
internal class DictationSession {
    private var generation = 0
    var phase by mutableStateOf(DictationPhase.Idle)
        private set
    fun begin(): Int { generation++; phase = DictationPhase.Starting; return generation }
    fun cancel() { generation++; phase = DictationPhase.Idle }
    fun current(ticket: Int) = ticket == generation && phase != DictationPhase.Idle
    fun listening(ticket: Int) {
        if(current(ticket) && phase == DictationPhase.Starting) phase = DictationPhase.Listening
    }
    fun transcribe(ticket: Int): Boolean {
        if(!current(ticket) || phase !in listOf(DictationPhase.Starting,DictationPhase.Listening)) return false
        phase = DictationPhase.Transcribing
        return true
    }
    fun currentTicket(): Int = generation
}
