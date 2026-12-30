package space.wanderstories.ridgeline

import android.os.Looper
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import space.wanderstories.ridgeline.data.SyncState
import space.wanderstories.ridgeline.data.WriteTracker

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WriteTrackerTest {

    private val writes = WriteTracker()

    @Test
    fun `a confirmed write is synced`() = runTest {
        assertEquals(SyncState.SYNCED, writes.await(Tasks.forResult(null)) {})
    }

    @Test
    fun `a write the server never answers is queued instead of hanging`() = runTest {
        val offline = TaskCompletionSource<Void>().task
        assertEquals(SyncState.QUEUED, writes.await(offline) {})
        assertEquals(3000L, currentTime)
    }

    @Test
    fun `later offline writes wait less until the server answers again`() = runTest {
        val first = TaskCompletionSource<Void>()
        writes.await(first.task) {}
        val afterFirst = currentTime
        writes.await(TaskCompletionSource<Void>().task) {}
        assertEquals(300L, currentTime - afterFirst)

        first.setResult(null)
        shadowOf(Looper.getMainLooper()).idle()
        val afterReconnect = currentTime
        writes.await(TaskCompletionSource<Void>().task) {}
        assertEquals(3000L, currentTime - afterReconnect)
    }

    @Test
    fun `a rejected write throws`() = runTest {
        val error = IllegalStateException("rejected")
        val result = runCatching { writes.await(Tasks.forException<Void>(error)) {} }
        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `a write rejected after it was queued is reported`() = runTest {
        val source = TaskCompletionSource<Void>()
        var reported: Exception? = null
        writes.await(source.task) { reported = it }
        val error = IllegalStateException("rejected later")
        source.setException(error)
        shadowOf(Looper.getMainLooper()).idle()
        assertSame(error, reported)
    }
}
