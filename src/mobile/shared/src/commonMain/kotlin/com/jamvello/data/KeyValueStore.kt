package com.jamvello.data

/** Small settings kept on the phone. */
interface KeyValueStore {
    fun get(key: String): String?

    /** A null [value] removes the setting. */
    fun set(key: String, value: String?)
}

/** Forgets everything when the app closes. */
class InMemoryStore : KeyValueStore {
    private val values = mutableMapOf<String, String>()
    override fun get(key: String) = values[key]
    override fun set(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }
}
