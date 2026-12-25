package com.hybridai.storyengine.data

import android.content.Context
import android.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets
import java.security.SecureRandom

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultStoreAuthenticatedDecryptionTest {
    private lateinit var vaultStore: VaultStore
    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        vaultStore = VaultStore(context)
    }

    @Test
    fun decryptsAuthenticatedAesGcmPayloadWithSuppliedKey() {
        val plaintext = """[{"id":"story-1","title":"Test"}]"""
        val encoded = encryptForTest(plaintext)

        assertEquals(plaintext, vaultStore.decryptWithKey(encoded, key))
    }

    @Test
    fun rejectsPayloadWhoseAuthenticationTagWasModified() {
        val packed = Base64.decode(encryptForTest("authenticated content"), Base64.NO_WRAP)
        packed[packed.lastIndex] = (packed.last().toInt() xor 0x01).toByte()
        val tampered = Base64.encodeToString(packed, Base64.NO_WRAP)

        assertThrows(Exception::class.java) {
            vaultStore.decryptWithKey(tampered, key)
        }
    }

    @Test
    fun rejectsPayloadTooShortToContainIvAndCiphertext() {
        val shortPayload = Base64.encodeToString(ByteArray(12), Base64.NO_WRAP)

        assertThrows(IllegalArgumentException::class.java) {
            vaultStore.decryptWithKey(shortPayload, key)
        }
    }

    private fun encryptForTest(plaintext: String): String {
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(iv + encrypted, Base64.NO_WRAP)
    }
}
