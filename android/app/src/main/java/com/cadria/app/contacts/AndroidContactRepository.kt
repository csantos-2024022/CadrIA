package com.cadria.app.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

class AndroidContactRepository(private val context: Context, private val useAliases: Boolean = true) : ContactDirectory {
    private fun candidates(query: String): List<ContactCandidate> {
        val all = loadContacts()
        if (useAliases) com.cadria.app.personalization.AndroidPersonalizationStore.get(context)
            .aliasContacts(query, all)?.let { return it }
        return ContactMatcher.findCandidates(all, query)
    }
    override fun resolve(query: String, preferredLabel: String?): ContactResolution {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) return ContactResolution.PermissionRequired

        val matches = candidates(query)
        val alias = useAliases && com.cadria.app.personalization.AndroidPersonalizationStore.get(context).alias(query) != null
        return ContactMatcher.resolve(matches, if (alias) matches.singleOrNull()?.displayName ?: query else query, preferredLabel)
    }

    override fun search(query: String): ContactSearchResult {
        if (!hasPermission()) return ContactSearchResult.PermissionRequired
        return ContactSearchResult.Found(candidates(query))
    }

    override fun contact(contactId: Long): ContactCandidate? =
        if (hasPermission()) loadContacts().firstOrNull { it.contactId == contactId } else null

    override fun contactByLookupKey(lookupKey: String): ContactCandidate? =
        if (hasPermission()) loadContacts().singleOrNull { it.lookupKey == lookupKey } else null

    private fun hasPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
        PackageManager.PERMISSION_GRANTED

    private fun loadContacts(): List<ContactCandidate> {
        data class MutableContact(
            val id: Long,
            var name: String,
            val lookupKey: String,
            val phones: MutableList<ContactPhone> = mutableListOf(),
            val nicknames: MutableList<String> = mutableListOf(),
        )

        val contacts = linkedMapOf<Long, MutableContact>()
        val phoneProjection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL,
            ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER,
        )
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            phoneProjection,
            null,
            null,
            null,
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
            val lookupIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY)
            val numberIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val typeIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.TYPE)
            val labelIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.LABEL)
            val normalizedIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIndex)
                val name = cursor.getString(nameIndex).orEmpty()
                val number = cursor.getString(numberIndex).orEmpty()
                val type = cursor.getInt(typeIndex)
                val customLabel = cursor.getString(labelIndex)
                val normalizedNumber = cursor.getString(normalizedIndex)
                val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                    context.resources,
                    type,
                    customLabel,
                ).toString()
                contacts.getOrPut(id) { MutableContact(id, name, cursor.getString(lookupIndex).orEmpty()) }.apply {
                    if (this.name.isBlank()) this.name = name
                    phones += ContactPhone(number, label, type, normalizedNumber)
                }
            }
        }

        if (contacts.isNotEmpty()) {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.CONTACT_ID, ContactsContract.CommonDataKinds.Nickname.NAME),
                "${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE),
                null,
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(ContactsContract.Data.CONTACT_ID)
                val nicknameIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Nickname.NAME)
                while (cursor.moveToNext()) {
                    contacts[cursor.getLong(idIndex)]?.nicknames?.add(cursor.getString(nicknameIndex).orEmpty())
                }
            }
        }

        return contacts.values.map {
            ContactCandidate(it.id, it.name, it.nicknames.toList(), it.phones.toList(), it.lookupKey)
        }
    }
}
