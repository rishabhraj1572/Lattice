package app.lattice.data

import org.junit.Assert.*
import org.junit.Test

class AttachmentRequestsTest {
    private val owner = AttachmentRequests.Owner(1,4,"synthetic-draft")
    @Test fun pickerIsSingleUseAndCannotBeOverlapped() {
        val requests = AttachmentRequests()
        assertTrue(requests.begin(owner)); assertFalse(requests.begin(owner))
        val ticket = requests.take()!!
        assertNull(requests.take()); assertTrue(requests.owns(ticket,owner))
    }
    @Test fun restorationSnapshotDoesNotReserveAPickerAndCannotSurviveSendOrNewSelection() {
        val requests = AttachmentRequests(); val saved = requests.snapshot(owner)
        assertTrue(requests.owns(saved,owner)); assertNull(requests.take())
        assertTrue(requests.begin(owner)); assertFalse(requests.owns(saved,owner))
        val picker = requests.take()!!; val newer = requests.snapshot(owner)
        assertTrue(requests.owns(picker,owner)); assertTrue(requests.owns(newer,owner))
        requests.invalidate()
        assertFalse(requests.owns(picker,owner)); assertFalse(requests.owns(newer,owner))
        assertFalse(requests.owns(newer,owner.copy(view = owner.view + 1)))
    }
    @Test fun resultCannotCrossConnectionNavigationOrConversationBoundaries() {
        val requests = AttachmentRequests(); requests.begin(owner); val ticket = requests.take()!!
        listOf(owner.copy(connection = 2),owner.copy(view = 5),owner.copy(conversation = "other-draft")).forEach {
            assertFalse(requests.owns(ticket,it))
        }
        assertTrue(requests.owns(ticket,owner))
    }
    @Test fun sendOrRemovalInvalidatesBothPickerAndPendingRead() {
        val requests = AttachmentRequests(); requests.begin(owner); requests.invalidate()
        assertFalse(requests.owns(requests.take()!!,owner))
        requests.begin(owner); val reading = requests.take()!!; requests.invalidate()
        assertFalse(requests.owns(reading,owner))
    }
    @Test fun newerSelectionInvalidatesAnOlderReadWithoutRequiringDifferentFiles() {
        val requests = AttachmentRequests(); requests.begin(owner); val old = requests.take()!!
        requests.begin(owner); val newer = requests.take()!!
        assertFalse(requests.owns(old,owner)); assertTrue(requests.owns(newer,owner))
    }
    @Test fun returningToAnIdenticalOwnerDoesNotReviveInvalidatedSelection() {
        val requests = AttachmentRequests(); requests.begin(owner); requests.invalidate(); requests.invalidate()
        assertFalse(requests.owns(requests.take()!!,owner))
        assertTrue(requests.begin(owner)); assertTrue(requests.owns(requests.take()!!,owner))
    }
    @Test fun restoredCameraReservationCannotReviveStaleOrDifferentPicker() {
        val requests = AttachmentRequests()
        assertTrue(requests.resume(owner)); assertTrue(requests.resume(owner))
        assertFalse(requests.resume(owner.copy(view = 99)))
        requests.invalidate(); assertFalse(requests.resume(owner))
        requests.take()
        assertTrue(requests.resume(owner)); assertTrue(requests.owns(requests.take()!!,owner))
    }
}
