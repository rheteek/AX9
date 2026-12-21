package io.github.rheteek.ax9

import android.util.Base64
import com.google.firebase.database.DatabaseReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

fun cleanHandle(raw:String):String {
    val value=raw.trim().removePrefix("@").lowercase()
    require(value.matches(Regex("[a-z][a-z0-9_]{2,24}"))) {
        "Use 3–25 letters, digits or underscores. Start with a letter."
    }
    return value
}

fun phone(value: String): String {
    val n = value.filterNot { it in " -()" }
    require(n.matches(Regex("[+][1-9][0-9]{7,14}"))) { "Include your country code, like +1 202 555 0123." }
    return n
}
fun hash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
fun numberKey(number: String) = hash(phone(number).toByteArray())

// A password-derived exact address and a separately keyed encrypted email hint.
// Only Firebase Auth decides whether a password is valid.
class Alias private constructor(val address: String, private val key: SecretKeySpec) {
    fun seal(email: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE,key)
        return Base64.encodeToString(c.iv + c.doFinal(email.toByteArray()),Base64.NO_WRAP)
    }
    fun open(box: String): String {
        val bytes = Base64.decode(box,Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,bytes,0,12))
        return String(c.doFinal(bytes,12,bytes.size-12))
    }
    companion object {
        suspend fun derive(name: String, password: String) = withContext(Dispatchers.Default) {
            val spec = PBEKeySpec(password.toCharArray(),("AX9-v1|" + name.lowercase()).toByteArray(),600000,256)
            val derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            spec.clearPassword()
            val secret = MessageDigest.getInstance("SHA-256").digest(derived + 1.toByte())
            Alias(hash(derived + 0.toByte()),SecretKeySpec(secret,"AES"))
        }
    }
}

suspend fun DatabaseReference.lookupLogin(raw: String, password: String): String {
    val input = raw.trim().removePrefix("@")
    if ('@' in input) return input
    val name = if (input.startsWith("+")) phone(input) else input
    val key = Alias.derive(name,password)
    val box = child("aliases/${key.address}/box").get().await().value as? String
        ?: error("Check your sign-in details. After a reset, use your email first.")
    return key.open(box)
}

suspend fun DatabaseReference.refreshAliases(uid: String, handle: String, number: String, email: String, password: String, oldNumber: String? = null, previousHandle:String? = null) {
    val prior = child("private/$uid").get().await()
    val changes = mutableMapOf<String,Any?>()
    suspend fun bind(field: String, name: String) {
        val prev = prior.child(field).value as? String
        val key = name.takeIf { it.isNotBlank() }?.let { Alias.derive(it,password) }
        if (prev != null && prev != key?.address) changes["aliases/$prev"] = null
        changes["private/$uid/$field"] = key?.address
        if (key != null) changes["aliases/${key.address}"] = mapOf("uid" to uid,"box" to key.seal(email))
    }
    bind("handleKey",handle)
    if(previousHandle==null) bind("phoneKey",number)
    else {
        // Reserve, release and rotate login credentials in a single server write.
        changes["handles/$handle"]=uid
        changes["cards/$uid/handle"]=handle
        changes["handles/$previousHandle"]=null
    }
    if (oldNumber != null && oldNumber != number) {
        if (oldNumber.isNotBlank()) changes["numbers/${numberKey(oldNumber)}"] = null
        if (number.isNotBlank()) changes["numbers/${numberKey(number)}"] = uid
        changes["private/$uid/number"] = number.ifBlank { null }
    }
    updateChildren(changes).await()
}
