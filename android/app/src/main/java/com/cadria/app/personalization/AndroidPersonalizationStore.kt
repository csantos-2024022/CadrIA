package com.cadria.app.personalization

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object AndroidPersonalizationStore {
    @Volatile private var instance: PersonalizationStore? = null
    @Synchronized fun get(context: Context): PersonalizationStore {
        instance?.let { return it }
        val preferences = context.applicationContext.getSharedPreferences("personalization_v1", Context.MODE_PRIVATE)
        val raw = preferences.getString("data", null)
        // Fail closed if storage cannot be decoded; never silently replace contact identities.
        val data = if (raw == null) PersonalizationData() else decode(JSONObject(raw))
        return PersonalizationStore(data, persist = { next ->
            check(preferences.edit().putString("data", encode(next).toString()).commit()) { "No pude guardar los cambios en el teléfono." }
        }).also { instance = it }
    }
    private fun decode(json: JSONObject): PersonalizationData {
        val aliases = json.getJSONArray("aliases")
        val places = json.getJSONArray("places")
        return PersonalizationData(
            (0 until aliases.length()).map { aliases.getJSONObject(it).let { item -> ContactAlias(item.getString("alias"), item.getString("lookupKey"), item.getString("label")) } },
            (0 until places.length()).map { places.getJSONObject(it).let { item -> PersonalPlace(item.getString("id"), item.getString("alias"), item.getString("label"), item.getString("destination"), item.getLong("createdAt"), item.getLong("updatedAt")) } },
        )
    }
    private fun encode(data: PersonalizationData) = JSONObject().put("aliases", JSONArray().apply {
        data.aliases.forEach { put(JSONObject().put("alias", it.alias).put("lookupKey", it.lookupKey).put("label", it.label)) }
    }).put("places", JSONArray().apply {
        data.places.forEach { put(JSONObject().put("id", it.id).put("alias", it.alias).put("label", it.label).put("destination", it.destination).put("createdAt", it.createdAt).put("updatedAt", it.updatedAt)) }
    })
}
