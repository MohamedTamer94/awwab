package app.awwab.browser

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.GeckoResult
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Login(
    val guid: String,
    val origin: String,
    val formActionOrigin: String?,
    val httpRealm: String?,
    val username: String,
    val password: String,
)

/** The same site: same address up to "www." and a trailing slash. */
fun sameSite(a: String, b: String): Boolean {
    fun k(u: String) = (BrowserUrls.host(u) ?: u).removePrefix("www.").lowercase()
    return k(a) == k(b)
}

/**
 * Saved logins. The file is encrypted with a key that lives in the phone's hardware-backed keystore and never
 * leaves it, so the passwords can't be read from a copy of the app's files. Nothing is synced or sent anywhere.
 */
class PasswordStore(private val file: File) {
    private var cache: MutableList<Login>? = null

    @Synchronized fun all(): List<Login> = load().toList()

    /** Logins for a site, as asked by the engine ("example.com" or a full origin). */
    @Synchronized fun forDomain(domain: String): List<Login> {
        val d = (BrowserUrls.host(domain) ?: domain).removePrefix("www.").lowercase()
        return load().filter { l ->
            val h = (BrowserUrls.host(l.origin) ?: l.origin).removePrefix("www.").lowercase()
            h == d || h.endsWith(".$d") || d.endsWith(".$h")
        }
    }

    /** A login with a known id replaces that one; otherwise the same site and user is updated, else it is added. */
    @Synchronized fun save(entry: Login) {
        val list = load()
        val i = list.indexOfFirst { it.guid == entry.guid }.takeIf { it >= 0 }
            ?: list.indexOfFirst { sameSite(it.origin, entry.origin) && it.username == entry.username }.takeIf { it >= 0 }
        if (i != null) list[i] = entry.copy(guid = list[i].guid) else list.add(entry)
        write(list)
    }

    @Synchronized fun delete(guid: String) {
        val list = load()
        if (list.removeAll { it.guid == guid }) write(list)
    }

    @Synchronized fun clear() {
        cache = mutableListOf()
        file.delete()
    }

    private fun load(): MutableList<Login> {
        cache?.let { return it }
        val list = runCatching {
            val arr = JSONArray(decrypt(file.readBytes()))
            MutableList(arr.length()) { i ->
                arr.getJSONObject(i).let {
                    Login(
                        it.getString("guid"), it.getString("origin"),
                        it.optString("action").ifEmpty { null }, it.optString("realm").ifEmpty { null },
                        it.optString("user"), it.optString("pass"),
                    )
                }
            }
        }.getOrDefault(mutableListOf())
        cache = list
        return list
    }

    private fun write(list: List<Login>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("guid", it.guid).put("origin", it.origin).put("action", it.formActionOrigin ?: "")
                .put("realm", it.httpRealm ?: "").put("user", it.username).put("pass", it.password))
        }
        cache = list.toMutableList()
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeBytes(encrypt(arr.toString()))
            tmp.renameTo(file)
        }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(text: String): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(text.toByteArray())
    }

    private fun decrypt(bytes: ByteArray): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, IV)))
        return String(c.doFinal(bytes, IV, bytes.size - IV))
    }

    private companion object {
        const val ALIAS = "awwab_browser_logins"
        const val IV = 12
    }
}

/** Gives the engine the saved logins (to fill forms) and takes the ones the person chose to save. */
class PasswordDelegate(private val context: Context, private val store: PasswordStore) : Autocomplete.StorageDelegate {
    private fun on() = BrowserSettings.ownPasswords(context)

    private fun entry(l: Login) = Autocomplete.LoginEntry.Builder()
        .guid(l.guid).origin(l.origin).formActionOrigin(l.formActionOrigin).httpRealm(l.httpRealm)
        .username(l.username).password(l.password).build()

    override fun onLoginFetch(): GeckoResult<Array<Autocomplete.LoginEntry>> =
        GeckoResult.fromValue(if (on()) store.all().map(::entry).toTypedArray() else emptyArray())

    override fun onLoginFetch(domain: String): GeckoResult<Array<Autocomplete.LoginEntry>> =
        GeckoResult.fromValue(if (on()) store.forDomain(domain).map(::entry).toTypedArray() else emptyArray())

    override fun onLoginSave(login: Autocomplete.LoginEntry) {
        if (!on()) return
        store.save(Login(login.guid ?: UUID.randomUUID().toString(), login.origin.orEmpty(), login.formActionOrigin, login.httpRealm, login.username.orEmpty(), login.password.orEmpty()))
    }
}
