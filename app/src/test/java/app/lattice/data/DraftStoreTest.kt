package app.lattice.data

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DraftStoreTest {
    @Test fun pendingEditsAreReadableBeforeDebounceAndPersistOnFlush() = runTest {
        val disk = mutableMapOf<String,String>()
        val drafts = DraftStore(this,{ disk[it].orEmpty() },{ k,v -> disk[k] = v },{ disk.clear() })
        drafts.update("first","unsaved")
        assertEquals("unsaved",drafts.read("first")); assertTrue(disk.isEmpty())
        drafts.flush()?.await()
        assertEquals("unsaved",disk["first"])
    }

    @Test fun switchingKeysRetainsBothDraftsAndCoalescesLatestEdits() = runTest {
        val disk = mutableMapOf<String,String>(); val writes = mutableListOf<Pair<String,String>>()
        val drafts = DraftStore(this,{ disk[it].orEmpty() },{ k,v -> disk[k] = v; writes += k to v },{ disk.clear() })
        drafts.update("first","old"); drafts.update("first","latest"); drafts.update("second","other")
        assertEquals("latest",drafts.read("first")); assertEquals("other",drafts.read("second"))
        advanceTimeBy(351); runCurrent()
        assertEquals(mapOf("first" to "latest","second" to "other"),disk)
        assertEquals(2,writes.size)
    }

    @Test fun editWinsOverAnInFlightRestoration() = runTest {
        val started = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val drafts = DraftStore(this,{ started.complete(Unit); release.await(); "stale" },{ _,_ -> },{})
        val restoring = async { drafts.read("first") }
        started.await(); drafts.update("first","typed meanwhile"); release.complete(Unit)
        assertEquals("typed meanwhile",restoring.await())
    }

    @Test fun clearCannotBeUndoneByAnInFlightRestoration() = runTest {
        val started = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val drafts = DraftStore(this,{ started.complete(Unit); release.await(); "cleared text" },{ _,_ -> },{})
        val restoring = async { drafts.read("first") }
        started.await(); drafts.clear().await(); release.complete(Unit)
        assertEquals("",restoring.await())
    }

    @Test fun clearFollowsDispatchedWritesAndCancelsPendingOnes() = runTest {
        val disk = mutableMapOf<String,String>(); val started = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val drafts = DraftStore(this,{ disk[it].orEmpty() },{ k,v -> started.complete(Unit); release.await(); disk[k] = v },{ disk.clear() })
        drafts.update("first","dispatched"); drafts.flush(); started.await()
        drafts.update("second","not dispatched"); val cleared = drafts.clear()
        release.complete(Unit); cleared.await(); advanceUntilIdle()
        assertTrue(disk.isEmpty()); assertEquals("",drafts.read("first")); assertEquals("",drafts.read("second"))
    }

    @Test fun dispatchedWritesStayOrderedAndSentDraftStaysCleared() = runTest {
        val disk = mutableMapOf<String,String>()
        val drafts = DraftStore(this,{ disk[it].orEmpty() },{ k,v -> delay(20); disk[k] = v },{ disk.clear() })
        drafts.update("first","sent text"); drafts.flush()
        drafts.update("first",""); drafts.flush()?.await(); advanceUntilIdle()
        assertEquals("",disk["first"]); assertEquals("",drafts.read("first"))
    }
    @Test fun acknowledgmentCannotConsumeAnIdenticalNewDraft() = runTest {
        val disk = mutableMapOf<String,String>()
        val drafts = DraftStore(this,{ disk[it].orEmpty() },{ k,v -> disk[k] = v },{ disk.clear() })
        drafts.update("s","identical"); val submitted = drafts.version("s")
        drafts.update("s",""); drafts.update("s","identical")
        assertFalse(drafts.consume("s",submitted))
        drafts.flush()?.await(); assertEquals("identical",disk["s"])
    }
    @Test fun preSubmissionFailureRestoresConsumedTextDurably() = runTest {
        val disk = mutableMapOf<String,String>()
        val drafts = DraftStore(this,{ disk[it].orEmpty() },{ k,v -> disk[k] = v },{ disk.clear() })
        drafts.update("s","original"); assertTrue(drafts.consume("s",drafts.version("s")))
        assertTrue(drafts.restoreIfUnchangedEmpty("s",drafts.version("s"),"original"))
        drafts.flush()?.await()
        assertEquals("original",disk["s"])
    }
    @Test fun nextDraftAndDeliberateErasureWinOverFailureRestoration() = runTest {
        val drafts = DraftStore(this,{ "" },{ _,_ -> },{})
        drafts.update("s","original"); drafts.consume("s",drafts.version("s")); val empty = drafts.version("s")
        drafts.update("s","new")
        assertFalse(drafts.restoreIfUnchangedEmpty("s",empty,"original"))
        drafts.update("s","")
        assertFalse(drafts.restoreIfUnchangedEmpty("s",empty,"original"))
        assertEquals("",drafts.read("s"))
    }
    @Test fun explicitClearInvalidatesOutstandingConsumersAndRestorers() = runTest {
        val drafts = DraftStore(this,{ "" },{ _,_ -> },{})
        drafts.update("s","original"); val old = drafts.version("s")
        drafts.clear().await()
        assertFalse(drafts.consume("s",old)); assertFalse(drafts.restoreIfUnchangedEmpty("s",old,"original"))
    }
    @Test fun failedWriteRemainsRetryableAndDoesNotCancelTheOwner() = runTest {
        val disk = mutableMapOf<String,String>(); var fail = true; var errors = 0
        val drafts = DraftStore(this,{ disk[it].orEmpty() },{ k,v -> if(fail) error("disk unavailable") else disk[k] = v },{}, { errors++ })
        drafts.update("s","keep me")
        val failed = drafts.flush()!!; runCurrent()
        assertTrue(failed.isCancelled); assertEquals(1,errors); assertTrue(coroutineContext[kotlinx.coroutines.Job]!!.isActive)
        fail = false; drafts.flush()?.await(); assertEquals("keep me",disk["s"])
    }
    @Test fun failedOldWriteCannotReplaceNewerDraftOrResurrectAfterClear() = runTest {
        var fail = true; val disk = mutableMapOf<String,String>()
        val drafts = DraftStore(this,{ "" },{ k,v -> if(fail) error("disk") else disk[k] = v },{ disk.clear() })
        drafts.update("s","old"); drafts.flush(); drafts.update("s","new"); runCurrent()
        fail = false; drafts.flush()?.await(); assertEquals("new",disk["s"])
        val old = drafts.version("unseen"); drafts.clear().await()
        assertFalse(drafts.restoreIfUnchangedEmpty("unseen",old,"old")); assertTrue(disk.isEmpty())
    }
}
