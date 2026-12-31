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
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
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
 * 使用内置常量 DEFAULT_WEB_CLIENT_ID，移除界面手动配置入口。
 */
object GoogleSignInHelper {
  const val DEFAULT_WEB_CLIENT_ID =
    "417156948098-qtb4t7pnd7hbejjdqcp37t3dmrrckckg.apps.googleusercontent.com"

  fun isDefaultClientIdConfigured(): Boolean {
    val clean = DEFAULT_WEB_CLIENT_ID.trim()
    return clean.isNotEmpty() && !clean.contains("填入你的真实") && !clean.startsWith("【")
  }

  suspend fun signIn(
    activity: Activity,
    webClientId: String = DEFAULT_WEB_CLIENT_ID,
  ): GoogleSignInResult {
    val cleanClientId = webClientId.trim()
    if (cleanClientId.isEmpty() || cleanClientId.contains("填入你的真实") || cleanClientId.startsWith("【")) {
      DiagnosticLogger.warn(LogTag.AUTH, "Google 登录中止：DEFAULT_WEB_CLIENT_ID 尚未替换为真实 Web Client ID")
      return GoogleSignInResult.MissingClientId
    }
    DiagnosticLogger.info(LogTag.AUTH, "发起 Credential Manager Google 登录")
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
        val profile =
          GoogleAccountProfile(
            displayName = googleCred.displayName?.takeIf { it.isNotBlank() } ?: googleCred.id.substringBefore("@"),
            email = googleCred.id,
            avatarUrl = googleCred.profilePictureUri?.toString().orEmpty(),
            idToken = googleCred.idToken,
          )
        DiagnosticLogger.info(LogTag.AUTH, "Google 登录成功：displayName=${profile.displayName}, email=${profile.email}")
        GoogleSignInResult.Success(profile)
      } else {
        DiagnosticLogger.warn(LogTag.AUTH, "Google 登录返回不支持的凭证类型：type=${credential.type}")
        GoogleSignInResult.Error("返回了不支持的凭证类型")
      }
    } catch (_: GetCredentialCancellationException) {
      DiagnosticLogger.info(LogTag.AUTH, "用户取消了 Google 登录弹窗")
      GoogleSignInResult.Cancelled
    } catch (e: NoCredentialException) {
      DiagnosticLogger.warn(LogTag.AUTH, "设备未找到可用 Google 账号或缺少 Google Play 服务", throwable = e)
      GoogleSignInResult.Error("当前设备未找到可用的 Google 账号或模拟器缺少 Google Play 服务")
    } catch (e: GoogleIdTokenParsingException) {
      DiagnosticLogger.error(LogTag.AUTH, "解析 Google ID Token 失败", throwable = e)
      GoogleSignInResult.Error("解析 Google 登录凭证失败：${e.localizedMessage ?: "格式异常"}")
    } catch (e: GetCredentialException) {
      DiagnosticLogger.error(LogTag.AUTH, "CredentialManager.getCredential 失败 (type=${e.type})", throwable = e)
      GoogleSignInResult.Error("Google 登录失败：${e.localizedMessage ?: e.type}")
    } catch (e: Exception) {
      DiagnosticLogger.error(LogTag.AUTH, "Google 登录未预期异常", throwable = e)
      GoogleSignInResult.Error("Google 登录异常：${e.localizedMessage ?: e.javaClass.simpleName}")
    }
  }

  suspend fun signOut(context: Context) {
    try {
      CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
      DiagnosticLogger.info(LogTag.AUTH, "已退出 Google 账号并清除本地凭证状态")
    } catch (e: Exception) {
      DiagnosticLogger.warn(LogTag.AUTH, "清除 CredentialManager 凭证状态时发生非致命异常", throwable = e)
    }
  }
}
