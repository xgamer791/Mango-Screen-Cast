package com.mangoscreencast.tv.shell

import android.content.Context
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.interfaces.RSAPrivateCrtKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAPublicKeySpec
import java.util.Date

/**
 * Mango's adb key: an RSA key the TV's Wireless debugging pairs with once (Pairing), as a computer's adb key
 * is, and the certificate it's shown in over adb's TLS. Made the first time it's needed and kept in Mango's
 * own files (`adb/key.pk8`), which nothing else on the TV can read; the certificate is made again from it
 * when it's missing.
 */
internal class MangoKey(val privateKey: PrivateKey, val certificate: Certificate) {
    companion object {
        private const val DIR = "adb"
        private const val KEY = "key.pk8"
        private const val CERT = "cert.der"
        private const val BITS = 2048
        private const val NAME = "CN=Mango Screen Cast"
        private const val YEARS_MS = 30L * 365 * 24 * 60 * 60 * 1000

        @Synchronized
        fun load(context: Context): MangoKey {
            val dir = File(context.filesDir, DIR).apply { mkdirs() }
            val keyFile = File(dir, KEY)
            val certFile = File(dir, CERT)
            val privateKey = if (keyFile.exists()) {
                KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
            } else {
                val made = KeyPairGenerator.getInstance("RSA").apply { initialize(BITS, SecureRandom()) }.generateKeyPair()
                keyFile.writeBytes(made.private.encoded)
                certFile.delete()
                made.private
            }
            val certificate = if (certFile.exists()) {
                CertificateFactory.getInstance("X.509").generateCertificate(certFile.inputStream().buffered())
            } else {
                certificate(privateKey).also { certFile.writeBytes(it.encoded) }
            }
            return MangoKey(privateKey, certificate)
        }

        /** A self-signed certificate for the key: adb's TLS only looks at the public key in it. */
        private fun certificate(privateKey: PrivateKey): Certificate {
            val publicKey = publicKey(privateKey)
            val name = X500Name(NAME)
            val now = System.currentTimeMillis()
            val holder = JcaX509v3CertificateBuilder(name, BigInteger.valueOf(now), Date(now - 24 * 60 * 60 * 1000),
                Date(now + YEARS_MS), name, publicKey)
                .build(JcaContentSignerBuilder("SHA256withRSA").build(privateKey))
            return JcaX509CertificateConverter().getCertificate(holder)
        }

        private fun publicKey(privateKey: PrivateKey): PublicKey {
            val rsa = privateKey as RSAPrivateCrtKey
            return KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(rsa.modulus, rsa.publicExponent))
        }
    }
}
