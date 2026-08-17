package com.cadria.app.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactMatcherTest {
    @Test
    fun `normaliza tildes emojis y simbolos`() {
        assertEquals("mama", ContactNormalizer.normalize("Mamá ❤️"))
        assertEquals("jose", ContactNormalizer.normalize("José"))
    }

    @Test
    fun `encuentra Mama con y sin tilde aunque el contacto tenga emoji`() {
        val contacts = listOf(contact(1, "Mamá ❤️", phone("5555 1234", "Móvil")))

        assertTrue(ContactMatcher.resolve(contacts, "mamá") is ContactResolution.Found)
        assertTrue(ContactMatcher.resolve(contacts, "mama") is ContactResolution.Found)
    }

    @Test
    fun `no elige Daniel cuando hay contactos relacionados`() {
        val contacts = listOf(
            contact(1, "Daniel", phone("1111", "Móvil")),
            contact(2, "Daniel Colegio", phone("2222", "Móvil")),
            contact(3, "Daniel López", phone("3333", "Móvil")),
        )

        assertTrue(ContactMatcher.resolve(contacts, "Daniel") is ContactResolution.MultipleContacts)
    }

    @Test
    fun `pide elegir cuando un contacto tiene varios numeros`() {
        val contacts = listOf(
            contact(1, "Carlos", phone("1111", "Móvil"), phone("2222", "Trabajo"))
        )

        assertTrue(ContactMatcher.resolve(contacts, "Carlos") is ContactResolution.MultipleNumbers)
    }

    @Test
    fun `selecciona el numero de trabajo solicitado`() {
        val work = phone("2222", "Trabajo")
        val contacts = listOf(contact(1, "Carlos", phone("1111", "Móvil"), work))

        val result = ContactMatcher.resolve(contacts, "Carlos", "trabajo")

        assertTrue(result is ContactResolution.Found)
        assertEquals(work, (result as ContactResolution.Found).phone)
    }

    @Test
    fun `admite apodos exactos`() {
        val candidate = ContactCandidate(
            contactId = 1,
            displayName = "María González",
            nicknames = listOf("Meri"),
            phones = listOf(phone("5555", "Móvil")),
        )

        assertTrue(ContactMatcher.resolve(listOf(candidate), "Meri") is ContactResolution.Found)
    }

    private fun contact(id: Long, name: String, vararg phones: ContactPhone) = ContactCandidate(
        contactId = id,
        displayName = name,
        phones = phones.toList(),
    )

    private fun phone(number: String, label: String) = ContactPhone(number, label, 0)
}
