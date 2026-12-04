package com.example.data.firebase

internal enum class FirestoreFailureCategory {
    RESOURCE_EXHAUSTED,
    PERMISSION_DENIED,
    UNAUTHENTICATED,
    UNAVAILABLE,
    DEADLINE_EXCEEDED,
    NETWORK_ERROR,
    UNKNOWN_ERROR
}

internal class FirestoreOperationException(
    val category: FirestoreFailureCategory,
    val operation: String,
    val retryAfterMs: Long,
    cause: Throwable
) : Exception("Operation $operation failed (${category.name}).", cause)

internal fun extractFirebaseErrorCode(error: Throwable?): String? =
    (error as? FirestoreOperationException)?.category?.name

internal object FirestoreRequestGuard {
    fun cooldownRemainingMs(): Long = 0L
    fun canAttempt(): Boolean = true
    fun recordSuccess() {}
    fun recordFailure(@Suppress("UNUSED_PARAMETER") error: Throwable) {}
    fun recordReadFailure(@Suppress("UNUSED_PARAMETER") error: Throwable) {}
    fun recordListenerFailure(@Suppress("UNUSED_PARAMETER") error: Throwable) {}
}
