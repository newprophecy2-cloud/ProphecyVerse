package com.example.data.streaming

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface StreamingCloudStore {
    data class RemoteSnapshot(
        val id: String,
        val exists: Boolean,
        val data: Map<String, Any?> = emptyMap()
    )

    data class DocWrite(
        val path: String,
        val data: Map<String, Any?>
    )

    suspend fun getDoc(operation: String, path: String, preferCache: Boolean = false): RemoteSnapshot?
    suspend fun listCollection(operation: String, path: String, preferCache: Boolean = false): List<RemoteSnapshot>
    suspend fun mergeDoc(operation: String, path: String, data: Map<String, Any?>)
    suspend fun commitBatch(operation: String, writes: List<DocWrite>)
    suspend fun <T> runTx(
        operation: String,
        path: String,
        block: (RemoteSnapshot?) -> Pair<T, List<DocWrite>>
    ): T
    fun observeDoc(
        path: String,
        onUpdate: (RemoteSnapshot?) -> Unit,
        onError: (Throwable) -> Unit
    ): () -> Unit = { {} }
    fun observeCollection(
        collectionPath: String,
        onUpdate: (List<RemoteSnapshot>) -> Unit,
        onError: (Throwable) -> Unit
    ): () -> Unit = { {} }
}

open class FirestoreStreamingCloudStore(
    @Suppress("UNUSED_PARAMETER") private val db: Any? = null
) : StreamingCloudStore {
    override suspend fun getDoc(operation: String, path: String, preferCache: Boolean): StreamingCloudStore.RemoteSnapshot? = null
    override suspend fun listCollection(operation: String, path: String, preferCache: Boolean): List<StreamingCloudStore.RemoteSnapshot> = emptyList()
    override suspend fun mergeDoc(operation: String, path: String, data: Map<String, Any?>) {}
    override suspend fun commitBatch(operation: String, writes: List<StreamingCloudStore.DocWrite>) {}
    override suspend fun <T> runTx(
        operation: String,
        path: String,
        block: (StreamingCloudStore.RemoteSnapshot?) -> Pair<T, List<StreamingCloudStore.DocWrite>>
    ): T = block(null).first
    override fun observeDoc(
        path: String,
        onUpdate: (StreamingCloudStore.RemoteSnapshot?) -> Unit,
        onError: (Throwable) -> Unit
    ): () -> Unit = {}
    override fun observeCollection(
        collectionPath: String,
        onUpdate: (List<StreamingCloudStore.RemoteSnapshot>) -> Unit,
        onError: (Throwable) -> Unit
    ): () -> Unit = {}
}

class RealFirestoreCloudStore(
    db: Any? = null
) : FirestoreStreamingCloudStore(db)
