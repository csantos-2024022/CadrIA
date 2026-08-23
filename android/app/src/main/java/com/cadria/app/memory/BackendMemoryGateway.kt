package com.cadria.app.memory

import com.cadria.app.network.BackendClient

object BackendMemoryGateway : MemoryGateway {
    override suspend fun list() = BackendClient.listMemories()
    override suspend fun update(id: Int, value: String) = BackendClient.updateMemory(id, value)
    override suspend fun delete(id: Int) = BackendClient.deleteMemory(id)
    override suspend fun deleteAll() = BackendClient.deleteAllMemories()
    override suspend fun getSuggestionsEnabled() = BackendClient.getMemorySuggestionsEnabled()
    override suspend fun setSuggestionsEnabled(enabled: Boolean) = BackendClient.setMemorySuggestionsEnabled(enabled)
}
