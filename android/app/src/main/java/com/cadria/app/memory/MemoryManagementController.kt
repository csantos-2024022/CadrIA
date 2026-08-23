package com.cadria.app.memory

class MemoryManagementController(private val gateway: MemoryGateway) {
    suspend fun load(): MemoryManagementState {
        val memories = gateway.list()
        val setting = gateway.getSuggestionsEnabled()
        return if (memories.isSuccess && setting.isSuccess) {
            MemoryManagementState(memories.getOrThrow(), setting.getOrThrow())
        } else {
            MemoryManagementState(error = "No pude cargar la memoria.")
        }
    }

    suspend fun update(state: MemoryManagementState, id: Int, value: String): MemoryManagementState =
        gateway.update(id, value.trim()).fold(
            onSuccess = { updated -> state.copy(
                memories = state.memories.map { if (it.id == id) updated else it }, error = null,
            ) },
            onFailure = { state.copy(error = "No pude actualizar el recuerdo.") },
        )

    suspend fun delete(state: MemoryManagementState, id: Int): MemoryManagementState =
        gateway.delete(id).fold(
            onSuccess = { state.copy(memories = state.memories.filterNot { it.id == id }, error = null) },
            onFailure = { state.copy(error = "No pude eliminar el recuerdo.") },
        )

    suspend fun deleteAll(state: MemoryManagementState): MemoryManagementState =
        gateway.deleteAll().fold(
            onSuccess = { state.copy(memories = emptyList(), error = null) },
            onFailure = { state.copy(error = "No pude borrar la memoria.") },
        )

    suspend fun setSuggestions(state: MemoryManagementState, enabled: Boolean): MemoryManagementState =
        gateway.setSuggestionsEnabled(enabled).fold(
            onSuccess = { state.copy(suggestionsEnabled = it, error = null) },
            onFailure = { state.copy(error = "No pude guardar la configuración.") },
        )
}
