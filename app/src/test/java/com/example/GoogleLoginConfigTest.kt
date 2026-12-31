package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.config.AppConfig
import com.example.data.config.SecureConfigStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleLoginConfigTest {
  @Test
  fun freshInstallAndBlankSettingsUseBuiltInClientId() = runBlocking {
    val store = SecureConfigStore(ApplicationProvider.getApplicationContext<Context>())
    val defaultId = AppConfig.DEFAULT_GOOGLE_WEB_CLIENT_ID
    assertEquals(defaultId, store.getCurrentConfig().googleWebClientId)
    store.updateGoogleConfig("custom.apps.googleusercontent.com", "")
    assertEquals("custom.apps.googleusercontent.com", store.getCurrentConfig().googleWebClientId)
    store.updateGoogleConfig("", "")
    assertEquals(defaultId, store.getCurrentConfig().googleWebClientId)
  }
}
