package com.zero.todo.data.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultVisibilityPreferencesTest {
    @Test
    fun `visibility survives reopening independently of the saved filter`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = SharedPrefsUserPreferencesRepository(context)
        assertTrue(repository.preferences.value.hideCompletedTasks)
        repository.setHideCompletedTasks(false)
        repository.saveVaultFilter("saved query")

        val reopened = SharedPrefsUserPreferencesRepository(context)
        assertFalse(reopened.preferences.value.hideCompletedTasks)
        reopened.setHideCompletedTasks(true)
        assertEquals("saved query", reopened.preferences.value.savedVaultFilter)
        assertTrue(SharedPrefsUserPreferencesRepository(context).preferences.value.hideCompletedTasks)
    }
}
