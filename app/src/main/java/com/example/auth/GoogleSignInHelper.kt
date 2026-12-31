package com.example.auth

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

data class GoogleAccountProfile(
  val displayName: String,
  val email: String,
  val avatarUrl: String,
  val idToken: String,
)

sealed interface GoogleSignInResult {
  data class Success(val profile: GoogleAccountProfile) : GoogleSignInResult
  data object MissingClientId : GoogleSignInResult
  data object Cancelled : GoogleSignInResult
  data class Error(val message: String) : GoogleSignInResult
}

/**
 * 基于 Jetpack Credential Manager 的真实 Google 登录封装。
 * 支持运行时配置的 Web Client ID，避免硬编码凭证。
 */
object GoogleSignInHelper {
  suspend fun signIn(activity: Activity, webClientId: String): GoogleSignInResult {
    val cleanClientId = webClientId.trim()
    if (cleanClientId.isEmpty()) {
      return GoogleSignInResult.MissingClientId
    }
    return try {
      val credentialManager = CredentialManager.create(activity)
      val googleOption =
        GetSignInWithGoogleOption.Builder(serverClientId = cleanClientId).build()
      val request = GetCredentialRequest.Builder().addCredentialOption(googleOption).build()
      val response = credentialManager.getCredential(request = request, context = activity)
      val credential = response.credential
      if (
        credential is CustomCredential &&
          credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
      ) {
        val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
        GoogleSignInResult.Success(
          GoogleAccountProfile(
            displayName = googleCred.displayName?.takeIf { it.isNotBlank() } ?: googleCred.id.substringBefore("@"),
            email = googleCred.id,
            avatarUrl = googleCred.profilePictureUri?.toString().orEmpty(),
            idToken = googleCred.idToken,
          )
        )
      } else {
        GoogleSignInResult.Error("返回了不支持的凭证类型")
      }
    } catch (_: GetCredentialCancellationException) {
      GoogleSignInResult.Cancelled
    } catch (_: NoCredentialException) {
      GoogleSignInResult.Error("当前设备未找到可用的 Google 账号或模拟器缺少 Google Play 服务")
    } catch (e: GoogleIdTokenParsingException) {
      GoogleSignInResult.Error("解析 Google 登录凭证失败：${e.localizedMessage ?: "格式异常"}")
    } catch (e: GetCredentialException) {
      GoogleSignInResult.Error("Google 登录失败：${e.localizedMessage ?: e.type}")
    } catch (e: Exception) {
      GoogleSignInResult.Error("Google 登录异常：${e.localizedMessage ?: e.javaClass.simpleName}")
    }
  }

  suspend fun signOut(context: Context) {
    try {
      CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    } catch (_: Exception) {
      // Ignore sign-out provider cleanup errors while clearing local session state
    }
  }
}
