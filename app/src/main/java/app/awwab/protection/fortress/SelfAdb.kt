package app.awwab.protection.fortress

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec

/**
 * Awwab talking to its own phone's adb daemon over Wireless debugging (Android 11+), only to set up Fortress.
 * The key lives in no-backup storage and is deleted once Fortress is set up ([forget]), so Awwab keeps no shell
 * access afterwards. Built on LibADB Android (vendored under io.github.muntashirakon, GPL-3.0-or-later OR Apache-2.0).
 */
class SelfAdb private constructor(private val dir: File) : AbsAdbConnectionManager() {
    private val keyFile = File(dir, "adb_key.pk8")
    private val certFile = File(dir, "adb_cert.der")
    private val privateKey: PrivateKey
    private val certificate: Certificate

    init {
        setApi(Build.VERSION.SDK_INT)
        setTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        if (keyFile.exists() && certFile.exists()) {
            privateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
            certificate = CertificateFactory.getInstance("X.509").generateCertificate(certFile.inputStream())
        } else {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            privateKey = pair.private
            val der = SelfSignedCert.build(pair.public.encoded, pair.private)
            certificate = CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream())
            dir.mkdirs()
            keyFile.writeBytes(pair.private.encoded)
            certFile.writeBytes(der)
        }
    }

    override fun getPrivateKey(): PrivateKey = privateKey
    override fun getCertificate(): Certificate = certificate
    override fun getDeviceName(): String = "awwab"

    /** Runs a shell command and returns everything it printed. */
    fun shell(command: String): String {
        val stream = openStream("shell:$command")
        val out = ByteArrayOutputStream()
        stream.openInputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = try { input.read(buf) } catch (_: java.io.IOException) { -1 }
                if (n < 0) break
                out.write(buf, 0, n)
            }
        }
        runCatching { stream.close() }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        private fun dir(context: Context) = File(context.noBackupFilesDir, "self_adb")
        fun get(context: Context) = SelfAdb(dir(context))

        /** Deletes the key: after this Awwab can't reach adb again without a new pairing. */
        fun forget(context: Context) {
            dir(context).deleteRecursively()
        }
    }
}

/** A minimal self-signed X.509 v1 certificate (DER), which is all adb's TLS needs to carry the public key. */
internal object SelfSignedCert {
    private val SHA256_WITH_RSA = byteArrayOf(0x2a, 0x86.toByte(), 0x48, 0x86.toByte(), 0xf7.toByte(), 0x0d, 0x01, 0x01, 0x0b)
    private val COMMON_NAME = byteArrayOf(0x55, 0x04, 0x03)

    fun build(subjectPublicKeyInfo: ByteArray, key: PrivateKey): ByteArray {
        val alg = seq(tlv(0x06, SHA256_WITH_RSA), byteArrayOf(0x05, 0x00))
        val name = seq(tlv(0x31, seq(tlv(0x06, COMMON_NAME), tlv(0x0c, "awwab".toByteArray()))))
        val validity = seq(tlv(0x17, "250101000000Z".toByteArray()), tlv(0x17, "491231235959Z".toByteArray()))
        val serial = tlv(0x02, BigInteger.valueOf(System.currentTimeMillis()).toByteArray())
        val tbs = seq(serial, alg, name, validity, name, subjectPublicKeyInfo)
        val sig = Signature.getInstance("SHA256withRSA").apply { initSign(key); update(tbs) }.sign()
        return seq(tbs, alg, tlv(0x03, byteArrayOf(0) + sig))
    }

    private fun seq(vararg parts: ByteArray) = tlv(0x30, parts.fold(ByteArray(0)) { a, b -> a + b })

    internal fun tlv(tag: Int, value: ByteArray): ByteArray {
        val len = value.size
        val lenBytes = when {
            len < 0x80 -> byteArrayOf(len.toByte())
            len < 0x100 -> byteArrayOf(0x81.toByte(), len.toByte())
            len < 0x10000 -> byteArrayOf(0x82.toByte(), (len shr 8).toByte(), len.toByte())
            else -> byteArrayOf(0x83.toByte(), (len shr 16).toByte(), (len shr 8).toByte(), len.toByte())
        }
        return byteArrayOf(tag.toByte()) + lenBytes + value
    }
}
