package space.wanderstories.ridgeline.data

import com.google.android.gms.tasks.Task
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Whether a write reached the server, is stored on this device waiting for a connection, or belongs
 * only on this device because there is no account.
 */
enum class SyncState { SYNCED, QUEUED, LOCAL }

/**
 * Waits briefly for the server to confirm a Firestore write.
 *
 * Firestore stores a write on the device straight away, but its task only finishes once the server
 * answers. Offline that never happens, so waiting for the task alone would hang.
 */
class WriteTracker {
    @Volatile
    private var serverReachable = true

    /** Throws if the server rejects the write in time; later rejections go to [onLateFailure]. */
    suspend fun await(task: Task<*>, onLateFailure: (Exception) -> Unit): SyncState {
        // After one timeout, wait less for the rest, so a large offline import stays quick.
        val timeout = if (serverReachable) TIMEOUT_MILLIS else UNREACHABLE_TIMEOUT_MILLIS
        val confirmed = withTimeoutOrNull(timeout) {
            task.await()
            true
        } ?: false
        serverReachable = confirmed
        if (confirmed) return SyncState.SYNCED
        task.addOnSuccessListener { serverReachable = true }
        task.addOnFailureListener(onLateFailure)
        return SyncState.QUEUED
    }

    private companion object {
        const val TIMEOUT_MILLIS = 3000L
        const val UNREACHABLE_TIMEOUT_MILLIS = 300L
    }
}
