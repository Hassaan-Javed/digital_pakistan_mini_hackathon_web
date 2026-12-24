package com.hxh.besafe.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.hxh.besafe.data.model.Contact
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.contactsDataStore: DataStore<Preferences> by preferencesDataStore(name = "safehands_contacts")

object ContactJsonCodec {
    const val MAX_CONTACTS = 5

    fun encode(contacts: List<Contact>): String {
        val arr = JSONArray()
        contacts.take(MAX_CONTACTS).forEachIndexed { index, c ->
            arr.put(
                JSONObject().apply {
                    put("id", c.id.ifBlank { UUID.randomUUID().toString() })
                    put("name", c.name)
                    put("phone", c.phone)
                    put("relation", c.relation)
                    put("order", index)
                }
            )
        }
        return arr.toString()
    }

    fun decode(json: String?): List<Contact> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until minOf(arr.length(), MAX_CONTACTS)) {
                    val obj = arr.getJSONObject(i)
                    add(
                        Contact(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            name = obj.optString("name", ""),
                            phone = obj.optString("phone", ""),
                            relation = obj.optString("relation", "Friend"),
                            order = obj.optInt("order", i),
                        )
                    )
                }
            }.sortedBy { it.order }.mapIndexed { idx, c -> c.copy(order = idx) }
        }.getOrDefault(emptyList())
    }
}

class ContactStore(private val context: Context) {
    private val keyContacts = stringPreferencesKey("contacts_json")

    val contacts: Flow<List<Contact>> = context.contactsDataStore.data.map { prefs ->
        ContactJsonCodec.decode(prefs[keyContacts])
    }

    suspend fun add(name: String, phone: String, relation: String): Boolean {
        var added = false
        context.contactsDataStore.edit { prefs ->
            val list = ContactJsonCodec.decode(prefs[keyContacts]).toMutableList()
            if (list.size >= ContactJsonCodec.MAX_CONTACTS) return@edit
            list.add(
                Contact(
                    id = UUID.randomUUID().toString(),
                    name = name.trim(),
                    phone = phone.trim(),
                    relation = relation.trim().ifEmpty { "Friend" },
                    order = list.size,
                )
            )
            prefs[keyContacts] = ContactJsonCodec.encode(list)
            added = true
        }
        return added
    }

    suspend fun remove(id: String) {
        context.contactsDataStore.edit { prefs ->
            val list = ContactJsonCodec.decode(prefs[keyContacts]).filterNot { it.id == id }
            prefs[keyContacts] = ContactJsonCodec.encode(list)
        }
    }

    suspend fun replaceAll(list: List<Contact>) {
        context.contactsDataStore.edit { prefs ->
            prefs[keyContacts] = ContactJsonCodec.encode(list)
        }
    }
}
