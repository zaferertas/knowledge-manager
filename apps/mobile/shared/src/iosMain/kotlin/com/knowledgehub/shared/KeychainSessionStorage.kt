@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.knowledgehub.shared

import io.ktor.http.Url
import kotlinx.cinterop.COpaquePointerVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.kCFBooleanFalse
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecAttrSynchronizable
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

fun createPersistentApi(apiOrigin: String, deploymentOrigin: String): KtorApi {
    val endpoint = Url(apiOrigin)
    return KtorApi(
        endpoint,
        deploymentOrigin,
        createPlatformApiClient(),
        storage = KeychainSessionStorage(endpoint.toString().removeSuffix("/")),
    )
}

internal class KeychainSessionStorage(private val origin: String) : SessionStorage {
    override fun read(): String? = query { query ->
        CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
        CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
        memScoped {
            val result = alloc<COpaquePointerVar>()
            when (val status = SecItemCopyMatching(query, result.ptr)) {
                errSecItemNotFound -> null
                errSecSuccess -> {
                    val data: CFDataRef = checkNotNull(result.value).reinterpret()
                    try {
                        val bytes = CFDataGetBytePtr(data)
                        ByteArray(CFDataGetLength(data).toInt()) { index -> checkNotNull(bytes)[index].toByte() }
                            .decodeToString()
                    } finally {
                        CFRelease(data)
                    }
                }
                else -> error("Keychain read failed with status $status.")
            }
        }
    }

    override fun write(value: String) = query { query ->
        val bytes = value.encodeToByteArray()
        val data = checkNotNull(bytes.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret(), bytes.size.toLong()) })
        try {
            dictionary { changes ->
                CFDictionarySetValue(changes, kSecValueData, data)
                when (val status = SecItemUpdate(query, changes)) {
                    errSecSuccess -> Unit
                    errSecItemNotFound -> {
                        CFDictionarySetValue(query, kSecValueData, data)
                        CFDictionarySetValue(query, kSecAttrAccessible, kSecAttrAccessibleWhenUnlockedThisDeviceOnly)
                        val addStatus = SecItemAdd(query, null)
                        check(addStatus == errSecSuccess) { "Keychain insert failed with status $addStatus." }
                    }
                    else -> error("Keychain update failed with status $status.")
                }
            }
        } finally {
            CFRelease(data)
        }
    }

    override fun clear() = query { query ->
        val status = SecItemDelete(query)
        check(status == errSecSuccess || status == errSecItemNotFound) { "Keychain delete failed with status $status." }
    }

    private fun <T> query(action: (CFMutableDictionaryRef) -> T): T = dictionary { query ->
        val service = checkNotNull(CFStringCreateWithCString(null, "com.knowledgehub.shared.session", kCFStringEncodingUTF8))
        try {
            val account = checkNotNull(CFStringCreateWithCString(null, origin, kCFStringEncodingUTF8))
            try {
                CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                CFDictionarySetValue(query, kSecAttrService, service)
                CFDictionarySetValue(query, kSecAttrAccount, account)
                CFDictionarySetValue(query, kSecAttrSynchronizable, kCFBooleanFalse)
                action(query)
            } finally {
                CFRelease(account)
            }
        } finally {
            CFRelease(service)
        }
    }
}

private fun <T> dictionary(action: (CFMutableDictionaryRef) -> T): T {
    val dictionary = checkNotNull(
        CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr),
    )
    try {
        return action(dictionary)
    } finally {
        CFRelease(dictionary)
    }
}
