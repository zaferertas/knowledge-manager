package com.knowledgehub.shared

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidSessionStorageTest {
    @Test
    fun persistsEncryptedRecordAcrossInstancesAndClearsIt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val origin = "https://android-storage-test.invalid"
        val store = AndroidSessionStorage(context, origin)
        val other = AndroidSessionStorage(context, "https://other-storage-test.invalid")
        val fixture = "synthetic-opaque-session-fixture"
        store.clear()
        other.clear()
        val existing = context.noBackupFilesDir.listFiles().orEmpty().toSet()
        try {
            store.write(fixture)
            val added = (context.noBackupFilesDir.listFiles().orEmpty().toSet() - existing).single()
            assertFalse(added.readBytes().decodeToString().contains(fixture))
            val restored = AndroidSessionStorage(context, origin)
            assertEquals(fixture, restored.read())
            assertNull(other.read())
            restored.write("replacement-fixture")
            assertEquals("replacement-fixture", store.read())
            restored.clear()
            assertNull(store.read())
        } finally {
            store.clear()
        }
    }
}
