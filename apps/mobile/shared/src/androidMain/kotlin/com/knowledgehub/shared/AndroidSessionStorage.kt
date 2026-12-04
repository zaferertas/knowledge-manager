package com.knowledgehub.shared

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import io.ktor.http.Url
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

fun createPersistentApi(context: Context, apiOrigin: String, deploymentOrigin: String): KtorApi {
    val endpoint = Url(apiOrigin)
    return KtorApi(
        endpoint,
        deploymentOrigin,
        createPlatformApiClient(),
        storage = AndroidSessionStorage(context.applicationContext, endpoint.toString().removeSuffix("/")),
    )
}

internal class AndroidSessionStorage(context: Context, origin: String) : SessionStorage {
    private val scopedName = Base64.encodeToString(
        MessageDigest.getInstance("SHA-256").digest(origin.encodeToByteArray()),
        Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
    )
    private val alias = "com.knowledgehub.shared.session.$scopedName"
    private val file = AtomicFile(File(context.noBackupFilesDir, "knowledge-hub-session-$scopedName"))

    override fun read(): String? {
        val encrypted = try {
            file.readFully()
        } catch (_: FileNotFoundException) {
            return null
        }
        val key = existingKey()
        if (key == null || encrypted.size <= ivSize + tagBytes) {
            clear()
            return null
        }
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(tagBytes * 8, encrypted, 0, ivSize))
        return try {
            cipher.doFinal(encrypted, ivSize, encrypted.size - ivSize).decodeToString()
        } catch (_: AEADBadTagException) {
            clear()
            null
        }
    }

    override fun write(value: String) {
        val key = existingKey() ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, provider).run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == ivSize)
        val encrypted = cipher.iv + cipher.doFinal(value.encodeToByteArray())
        val output = file.startWrite()
        try {
            output.write(encrypted)
            output.fd.sync()
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
        check(file.readFully().contentEquals(encrypted))
    }

    override fun clear() {
        file.delete()
        check(!file.baseFile.exists() && !File("${file.baseFile.path}.bak").exists())
    }

    private fun existingKey(): SecretKey? = KeyStore.getInstance(provider).run {
        load(null)
        getKey(alias, null) as? SecretKey
    }

    private companion object {
        const val provider = "AndroidKeyStore"
        const val transformation = "AES/GCM/NoPadding"
        const val ivSize = 12
        const val tagBytes = 16
    }
}
