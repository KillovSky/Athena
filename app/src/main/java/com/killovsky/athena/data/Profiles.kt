package com.killovsky.athena.data

import android.content.Context
import com.killovsky.athena.core.Json
import com.killovsky.athena.core.asList
import com.killovsky.athena.core.asObject
import com.killovsky.athena.core.text
import java.util.UUID

data class Profile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val url: String = "",
    val username: String = "User",
    /** Senha cifrada pelo [SecretBox]; vazia quando o usuário não quis salvá-la. */
    val sealedPassword: String = "",
    /** Impressão SHA-256 do certificado aceito manualmente. */
    val fingerprint: String = "",
) {
    fun password(): String = if (sealedPassword.isEmpty()) "" else SecretBox.open(sealedPassword)
}

class ProfileStore(context: Context) {
    private val preferences = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)

    fun all(): List<Profile> {
        val saved = preferences.getString(LIST, null) ?: return emptyList()
        return Json.parse(saved).asList().mapNotNull { it.asObject() }.map {
            Profile(
                id = it.text("id"),
                name = it.text("name"),
                url = it.text("url"),
                username = it.text("username"),
                sealedPassword = it.text("password"),
                fingerprint = it.text("fingerprint"),
            )
        }
    }

    var activeId: String
        get() = preferences.getString(ACTIVE, "").orEmpty()
        set(value) = preferences.edit().putString(ACTIVE, value).apply()

    fun active(): Profile? = all().find { it.id == activeId }

    fun save(profile: Profile) {
        val others = all()
        val index = others.indexOfFirst { it.id == profile.id }
        write(if (index < 0) others + profile else others.toMutableList().also { it[index] = profile })
    }

    fun delete(id: String) = write(all().filterNot { it.id == id })

    private fun write(profiles: List<Profile>) {
        val data = profiles.map {
            mapOf(
                "id" to it.id,
                "name" to it.name,
                "url" to it.url,
                "username" to it.username,
                "password" to it.sealedPassword,
                "fingerprint" to it.fingerprint,
            )
        }
        preferences.edit().putString(LIST, Json.write(data)).apply()
    }

    private companion object {
        const val LIST = "list"
        const val ACTIVE = "active"
    }
}

class Favorites(context: Context) {
    private val preferences = context.getSharedPreferences("favorites", Context.MODE_PRIVATE)

    fun all(): List<String> = preferences.getStringSet(KEY, emptySet()).orEmpty().sorted()

    operator fun contains(url: String): Boolean = url in all()

    /** Devolve true se o endereço passou a ser favorito. */
    fun toggle(url: String): Boolean {
        val current = all().toMutableSet()
        val added = current.add(url)
        if (!added) current.remove(url)
        preferences.edit().putStringSet(KEY, current).apply()
        return added
    }

    private companion object {
        const val KEY = "favorites"
    }
}
