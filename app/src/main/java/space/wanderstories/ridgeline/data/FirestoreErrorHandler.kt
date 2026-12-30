package space.wanderstories.ridgeline.data

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

/** Logs a failed Firestore call without the user's ID, email or document contents. */
fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
) {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception
    val reason = (rootError as? FirebaseFirestoreException)?.code?.name
        ?: rootError.javaClass.simpleName
    // Paths look like users/{uid}/{collection}/{id}; only the collection is safe to log.
    val collection = path?.split('/')?.getOrNull(2) ?: "unknown"
    Log.e("FirestoreError", "${operationType.value} on $collection failed: $reason")
}
