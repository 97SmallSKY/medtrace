package com.example

import com.example.auth.GoogleSignInHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleLoginConfigTest {
  @Test
  fun builtInGoogleClientIdIsConfigured() {
    assertEquals(
      "417156948098-qtb4t7pnd7hbejjdqcp37t3dmrrckckg.apps.googleusercontent.com",
      GoogleSignInHelper.DEFAULT_WEB_CLIENT_ID
    )
    assertTrue(GoogleSignInHelper.isDefaultClientIdConfigured())
  }
}
