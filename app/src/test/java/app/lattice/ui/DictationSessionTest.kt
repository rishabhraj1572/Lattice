package app.lattice.ui

import org.junit.Assert.*
import org.junit.Test

class DictationSessionTest {
    @Test fun stopBeforeReadyCannotReturnToListening() {
        val state = DictationSession(); val ticket = state.begin()
        assertTrue(state.transcribe(ticket)); state.listening(ticket)
        assertEquals(DictationPhase.Transcribing,state.phase)
        assertFalse(state.transcribe(ticket))
    }
    @Test fun endOfSpeechCannotBeUndoneByLateBeginningCallback() {
        val state = DictationSession(); val ticket = state.begin(); state.listening(ticket)
        assertEquals(DictationPhase.Listening,state.phase)
        assertTrue(state.transcribe(ticket)); state.listening(ticket)
        assertEquals(DictationPhase.Transcribing,state.phase)
    }
    @Test fun cancelledCallbacksCannotAffectANewCapture() {
        val state = DictationSession(); val old = state.begin(); state.cancel()
        assertFalse(state.current(old)); state.listening(old)
        assertEquals(DictationPhase.Idle,state.phase)
        val next = state.begin(); state.listening(old)
        assertFalse(state.transcribe(old)); assertTrue(state.current(next))
        assertEquals(DictationPhase.Starting,state.phase)
        state.listening(next); assertEquals(DictationPhase.Listening,state.phase)
    }
    @Test fun cancellationDuringTranscriptionInvalidatesResults() {
        val state = DictationSession(); val ticket = state.begin(); state.transcribe(ticket); state.cancel()
        assertFalse(state.current(ticket)); assertEquals(DictationPhase.Idle,state.phase)
    }
}
