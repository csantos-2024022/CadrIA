package com.cadria.app.memory

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryManagementControllerTest {
    @Test
    fun `loads memories and empty state`() = runBlocking {
        val gateway = Gateway(mutableListOf(item(1, "color favorito", "morado")))
        val loaded = MemoryManagementController(gateway).load()
        assertEquals(1, loaded.memories.size)
        gateway.memories.clear()
        assertTrue(MemoryManagementController(gateway).load().memories.isEmpty())
    }

    @Test
    fun `edits and deletes memory`() = runBlocking {
        val gateway = Gateway(mutableListOf(item(1, "color favorito", "morado")))
        val controller = MemoryManagementController(gateway)
        var state = controller.load()
        state = controller.update(state, 1, "azul")
        assertEquals("azul", state.memories.single().value)
        state = controller.delete(state, 1)
        assertTrue(state.memories.isEmpty())
    }

    @Test
    fun `toggles suggestions and deletes all`() = runBlocking {
        val gateway = Gateway(mutableListOf(item(1, "uno", "1"), item(2, "dos", "2")))
        val controller = MemoryManagementController(gateway)
        var state = controller.load()
        assertFalse(state.suggestionsEnabled)
        state = controller.setSuggestions(state, true)
        assertTrue(state.suggestionsEnabled)
        state = controller.deleteAll(state)
        assertTrue(state.memories.isEmpty())
    }

    @Test
    fun `shows backend error`() = runBlocking {
        val state = MemoryManagementController(Gateway(fail = true)).load()
        assertEquals("No pude cargar la memoria.", state.error)
    }

    private class Gateway(
        val memories: MutableList<MemoryItem> = mutableListOf(),
        var enabled: Boolean = false,
        val fail: Boolean = false,
    ) : MemoryGateway {
        override suspend fun list() = if (fail) Result.failure(IllegalStateException()) else Result.success(memories.toList())
        override suspend fun update(id: Int, value: String): Result<MemoryItem> {
            val index = memories.indexOfFirst { it.id == id }
            if (index < 0) return Result.failure(IllegalStateException())
            val updated = memories[index].copy(value = value)
            memories[index] = updated
            return Result.success(updated)
        }
        override suspend fun delete(id: Int): Result<Unit> { memories.removeAll { it.id == id }; return Result.success(Unit) }
        override suspend fun deleteAll(): Result<Int> { val count = memories.size; memories.clear(); return Result.success(count) }
        override suspend fun getSuggestionsEnabled() = if (fail) Result.failure(IllegalStateException()) else Result.success(enabled)
        override suspend fun setSuggestionsEnabled(enabled: Boolean): Result<Boolean> { this.enabled = enabled; return Result.success(enabled) }
    }

    private fun item(id: Int, key: String, value: String) = MemoryItem(
        id, key, value, "general", "2026-01-01T00:00:00.000Z",
    )
}
