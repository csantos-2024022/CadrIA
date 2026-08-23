package com.cadria.app.memory

data class MemoryItem(
    val id: Int,
    val key: String,
    val value: String,
    val category: String,
    val updatedAt: String,
)

data class MemoryManagementState(
    val memories: List<MemoryItem> = emptyList(),
    val suggestionsEnabled: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
)

interface MemoryGateway {
    suspend fun list(): Result<List<MemoryItem>>
    suspend fun update(id: Int, value: String): Result<MemoryItem>
    suspend fun delete(id: Int): Result<Unit>
    suspend fun deleteAll(): Result<Int>
    suspend fun getSuggestionsEnabled(): Result<Boolean>
    suspend fun setSuggestionsEnabled(enabled: Boolean): Result<Boolean>
}
