package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.os.Build
import android.net.Uri
import android.util.Base64
import com.example.data.config.AppConfig
import com.example.data.config.UrlValidator
import com.example.data.logging.DiagnosticLogger
import com.example.data.logging.LogTag
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class SavedMedicalImage(
  val localPath: String,
  val width: Int,
  val height: Int,
  val fileSizeBytes: Long,
)

data class OcrVisitResult(
  val hospital: String,
  val department: String,
  val visitDate: String,
  val visitTime: String,
  val diagnosis: String,
  val doctorAdvice: String,
  val followUpTitle: String,
  val followUpDate: String,
  val followUpTime: String,
  val rawSummary: String,
)

enum class ChatMediaType {
  IMAGE, AUDIO, VIDEO;

  fun supportedBy(config: AppConfig) = when (this) {
    IMAGE -> config.aiSupportsImage
    AUDIO -> config.aiSupportsAudio
    VIDEO -> config.aiSupportsVideo
  }
}

const val MEDIA_CAPABILITY_HINT = "当前模型未开启该能力，请前往「我的 -> 高级 -> AI 接口配置」勾选"

data class ChatMediaAttachment(
  val type: ChatMediaType,
  val localPath: String,
  val displayName: String,
  val format: String,
)

internal data class ChatMediaData(val base64: String = "", val jpegFrames: List<String> = emptyList())

data class ChatPayloadMessage(
  val role: String, // "system" | "user" | "assistant"
  val content: String,
  val attachments: List<ChatMediaAttachment> = emptyList(),
)

/**
 * 病历原图压缩与持久化工具：
 * 统一缩放长边 ≤ 1600px、JPEG 85% 压缩并保存至 filesDir/medical_images/（非 cacheDir）。
 */
object MedicalImageProcessor {
  private const val MAX_EDGE_PX = 1600
  private const val JPEG_QUALITY = 85
  private const val SUBDIR = "medical_images"

  fun imagesDir(context: Context): File = File(context.filesDir, SUBDIR).apply { mkdirs() }

  suspend fun compressAndSave(context: Context, uri: Uri): Result<SavedMedicalImage> =
    withContext(Dispatchers.IO) {
      runCatching {
        val resolver = context.contentResolver

        // Pass 1: read image bounds without loading full pixels
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        val srcW = boundsOpts.outWidth.coerceAtLeast(1)
        val srcH = boundsOpts.outHeight.coerceAtLeast(1)
        val sampleSize = computeInSampleSize(srcW, srcH, MAX_EDGE_PX)

        // Pass 2: decode downsampled bitmap
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val rawBitmap =
          resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?: throw IllegalStateException("无法读取所选图片")

        // Apply EXIF orientation if available
        val rotationDeg = readExifRotation(context, uri)
        val oriented =
          if (rotationDeg != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDeg) }
            val rotated = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
            if (rotated != rawBitmap) rawBitmap.recycle()
            rotated
          } else rawBitmap

        // Final exact scale so longest edge <= 1600px
        val maxSide = maxOf(oriented.width, oriented.height)
        val finalBitmap =
          if (maxSide > MAX_EDGE_PX) {
            val scale = MAX_EDGE_PX.toFloat() / maxSide.toFloat()
            val targetW = (oriented.width * scale).toInt().coerceAtLeast(1)
            val targetH = (oriented.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
            if (scaled != oriented) oriented.recycle()
            scaled
          } else oriented

        val outFile = File(imagesDir(context), "visit_${UUID.randomUUID()}.jpg")
        FileOutputStream(outFile).use { fos ->
          finalBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos)
        }
        val width = finalBitmap.width
        val height = finalBitmap.height
        finalBitmap.recycle()

        SavedMedicalImage(
          localPath = outFile.absolutePath,
          width = width,
          height = height,
          fileSizeBytes = outFile.length(),
        )
      }
    }

  suspend fun encodeToDataUrl(localPath: String): String =
    withContext(Dispatchers.IO) {
      val bytes = File(localPath).readBytes()
      val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
      "data:image/jpeg;base64,$base64"
    }

  private fun computeInSampleSize(width: Int, height: Int, maxEdge: Int): Int {
    var sample = 1
    var w = width
    var h = height
    while (maxOf(w, h) > maxEdge * 2) {
      sample *= 2
      w /= 2
      h /= 2
    }
    return sample
  }

  private fun readExifRotation(context: Context, uri: Uri): Float {
    return try {
      context.contentResolver.openInputStream(uri)?.use { stream ->
        val exif = ExifInterface(stream)
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
          ExifInterface.ORIENTATION_ROTATE_90 -> 90f
          ExifInterface.ORIENTATION_ROTATE_180 -> 180f
          ExifInterface.ORIENTATION_ROTATE_270 -> 270f
          else -> 0f
        }
      } ?: 0f
    } catch (_: Exception) {
      0f
    }
  }
}

private val aiLongClient: OkHttpClient by lazy {
  MedTraceHttpClient.apiClient
    .newBuilder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(90, TimeUnit.SECONDS)
    .writeTimeout(60, TimeUnit.SECONDS)
    .build()
}

private fun resolveChatEndpoint(baseUrl: String): String {
  val clean = UrlValidator.normalizeBaseUrl(baseUrl)
  return when {
    clean.endsWith("/chat/completions", ignoreCase = true) -> clean
    clean.endsWith("/v1", ignoreCase = true) -> "$clean/chat/completions"
    clean.endsWith("/openai", ignoreCase = true) -> "$clean/chat/completions"
    else -> "$clean/v1/chat/completions"
  }
}

private fun resolveTranscriptionEndpoint(baseUrl: String): String {
  val clean = UrlValidator.normalizeBaseUrl(baseUrl)
  return when {
    clean.endsWith("/audio/transcriptions", ignoreCase = true) -> clean
    clean.endsWith("/v1", ignoreCase = true) -> "$clean/audio/transcriptions"
    clean.endsWith("/openai", ignoreCase = true) -> "$clean/audio/transcriptions"
    else -> "$clean/v1/audio/transcriptions"
  }
}

/**
 * 自建图床上传客户端：将本地压缩图存档至用户自建图片服务器。
 */
object ImageUploadClient {
  suspend fun uploadImage(config: AppConfig, localPath: String): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val cleanBase = UrlValidator.normalizeBaseUrl(config.imageBaseUrl)
        if (!UrlValidator.isValidHttpUrl(cleanBase)) {
          throw IllegalArgumentException("未配置合法的自建图床地址")
        }
        val file = File(localPath)
        if (!file.exists()) {
          throw IllegalStateException("本地图片文件不存在")
        }
        val fieldName = config.imageUploadField.ifBlank { "file" }
        val multipart =
          MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
              fieldName,
              file.name,
              file.asRequestBody("image/jpeg".toMediaType()),
            )
            .build()

        val uploadUrl =
          if (cleanBase.contains("/upload", ignoreCase = true)) cleanBase else "$cleanBase/upload"
        val reqBuilder = Request.Builder().url(uploadUrl).post(multipart)
        if (config.imageBearerToken.isNotBlank()) {
          reqBuilder.addHeader("Authorization", "Bearer ${config.imageBearerToken.trim()}")
        }

        val startMs = System.currentTimeMillis()
        try {
          aiLongClient.newCall(reqBuilder.build()).execute().use { response ->
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val bodyText = response.body?.string().orEmpty().trim()
            if (!response.isSuccessful) {
              val errMsg = "图床上传失败（HTTP ${response.code}）：${bodyText.take(240)}"
              DiagnosticLogger.error(LogTag.OCR, "图床上传失败: url=$uploadUrl, field=$fieldName, file=${file.name}, size=${file.length()}, elapsed=${elapsed}ms, code=${response.code}, body=$bodyText")
              throw IllegalStateException(errMsg)
            }
            val remoteUrl =
              extractRemoteUrl(bodyText)
                ?: throw IllegalStateException("图床已返回成功，但未解析到图片 URL")
            DiagnosticLogger.info(LogTag.OCR, "图床上传成功: url=$uploadUrl, size=${file.length()}, elapsed=${elapsed}ms")
            remoteUrl
          }
        } catch (e: Exception) {
          val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
          DiagnosticLogger.error(LogTag.OCR, "图床上传异常: url=$uploadUrl, elapsed=${elapsed}ms", throwable = e)
          throw e
        }
      }
    }

  private fun extractRemoteUrl(bodyText: String): String? {
    if (bodyText.startsWith("http://") || bodyText.startsWith("https://")) {
      return bodyText.lineSequence().firstOrNull()?.trim()
    }
    return try {
      val json = JSONObject(bodyText)
      json.optString("url").takeIf { it.isNotBlank() }
        ?: json.optString("link").takeIf { it.isNotBlank() }
        ?: json.optString("path").takeIf { it.isNotBlank() }
        ?: json.optJSONObject("data")?.let { data ->
          data.optString("url").takeIf { it.isNotBlank() }
            ?: data.optString("link").takeIf { it.isNotBlank() }
            ?: data.optString("path").takeIf { it.isNotBlank() }
        }
    } catch (_: Exception) {
      null
    }
  }
}

/**
 * 病历多模态 OCR 识别客户端：
 * 直接传递本地压缩图 data:image/jpeg;base64,... 给 OpenAI 兼容 /v1/chat/completions 接口，
 * 并自动剥离返回结果中可能存在的 ```json 代码块包裹。
 */
object AiOcrClient {
  suspend fun recognizeMedicalImages(
    config: AppConfig,
    localPaths: List<String>,
  ): Result<OcrVisitResult> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!config.isAiConfigured) {
          throw IllegalStateException("尚未配置 AI 服务器接口")
        }
        if (localPaths.isEmpty()) {
          throw IllegalArgumentException("请先拍摄或选择至少一张病历图片")
        }

        val contentArray = JSONArray()
        contentArray.put(
          JSONObject()
            .put("type", "text")
            .put(
              "text",
              """
              你是一位严谨的医疗病历 OCR 结构化提取助手。请阅读附带的门诊病历、处方单或检查单图片，提取以下字段并严格只返回一段 JSON（不要附加任何多余解释文字）：
              {
                "hospital": "医院名称（未识别到则为空字符串）",
                "department": "科室名称（如心血管内科、内分泌科等）",
                "visitDate": "就诊日期 yyyy-MM-dd（未识别到则留空）",
                "visitTime": "就诊时间 HH:mm（未识别到则留空）",
                "diagnosis": "主要诊断结果",
                "doctorAdvice": "医嘱、处方用药与生活建议",
                "followUpTitle": "建议复查项目名称（如复查血常规，没有则留空）",
                "followUpDate": "建议复查日期 yyyy-MM-dd（没有则留空）",
                "followUpTime": "建议复查时间 HH:mm（没有则留空）",
                "rawSummary": "一句简短病历关键摘要（如生命体征与核心结论）"
              }
              """.trimIndent(),
            )
        )

        localPaths.forEach { path ->
          val dataUrl = MedicalImageProcessor.encodeToDataUrl(path)
          contentArray.put(
            JSONObject()
              .put("type", "image_url")
              .put("image_url", JSONObject().put("url", dataUrl))
          )
        }

        val messages =
          JSONArray().put(
            JSONObject()
              .put("role", "user")
              .put("content", contentArray)
          )

        val payload =
          JSONObject()
            .put("model", config.aiModel.trim())
            .put("temperature", 0.1)
            .put("messages", messages)
            .toString()

        val endpoint = resolveChatEndpoint(config.aiBaseUrl)
        val startMs = System.currentTimeMillis()
        val request =
          Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer ${config.aiBearerToken.trim()}")
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        try {
          aiLongClient.newCall(request).execute().use { response ->
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
              DiagnosticLogger.error(
                LogTag.OCR,
                "病历 OCR 识别失败: endpoint=$endpoint, model=${config.aiModel}, imageCount=${localPaths.size}, elapsed=${elapsed}ms, code=${response.code}, body=$body",
              )
              throw IllegalStateException("AI 识别失败（HTTP ${response.code}）：${body.take(150)}")
            }
            val root = JSONObject(body)
            val textContent =
              root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
            if (textContent.isBlank()) {
              DiagnosticLogger.warn(LogTag.OCR, "病历 OCR 返回空内容: endpoint=$endpoint, model=${config.aiModel}, elapsed=${elapsed}ms")
              throw IllegalStateException("AI 接口未返回有效内容")
            }
            DiagnosticLogger.info(
              LogTag.OCR,
              "病历 OCR 识别完成: endpoint=$endpoint, model=${config.aiModel}, imageCount=${localPaths.size}, elapsed=${elapsed}ms, chars=${textContent.length}",
            )
            parseOcrJson(textContent)
          }
        } catch (e: Exception) {
          val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
          DiagnosticLogger.error(
            LogTag.OCR,
            "病历 OCR 识别异常: endpoint=$endpoint, model=${config.aiModel}, imageCount=${localPaths.size}, elapsed=${elapsed}ms",
            throwable = e,
          )
          throw e
        }
      }
    }

  internal fun stripCodeFences(raw: String): String {
    val trimmed = raw.trim()
    val fenceRegex = Regex("^```(?:json|JSON)?\\s*\\n?(.*?)\\n?```$", RegexOption.DOT_MATCHES_ALL)
    val match = fenceRegex.find(trimmed)
    val unwrapped = match?.groupValues?.getOrNull(1)?.trim() ?: trimmed
    val firstBrace = unwrapped.indexOf('{')
    val lastBrace = unwrapped.lastIndexOf('}')
    return if (firstBrace >= 0 && lastBrace > firstBrace) {
      unwrapped.substring(firstBrace, lastBrace + 1)
    } else unwrapped
  }

  private fun parseOcrJson(rawText: String): OcrVisitResult {
    val cleaned = stripCodeFences(rawText)
    return try {
      val json = JSONObject(cleaned)
      OcrVisitResult(
        hospital = json.optString("hospital").trim(),
        department = json.optString("department").trim(),
        visitDate = json.optString("visitDate").trim(),
        visitTime = json.optString("visitTime").trim(),
        diagnosis = json.optString("diagnosis").trim(),
        doctorAdvice = json.optString("doctorAdvice").trim(),
        followUpTitle = json.optString("followUpTitle").trim(),
        followUpDate = json.optString("followUpDate").trim(),
        followUpTime = json.optString("followUpTime").trim(),
        rawSummary = json.optString("rawSummary").trim(),
      )
    } catch (_: Exception) {
      // Fallback: keep raw text as doctorAdvice so the user never loses OCR output
      OcrVisitResult(
        hospital = "",
        department = "",
        visitDate = "",
        visitTime = "",
        diagnosis = "请核对 AI 识别文本",
        doctorAdvice = rawText.trim(),
        followUpTitle = "",
        followUpDate = "",
        followUpTime = "",
        rawSummary = rawText.trim().take(120),
      )
    }
  }
}

/**
 * AI 助手通过自建接口发送对话和附件。
 */
object AiChatClient {
  // 8 MiB 原视频编码后约 10.7 MiB。限制整次请求，给 JSON 和 HTTP 请求体留出内存。
  private const val MAX_ENCODED_BYTES = 12 * 1024 * 1024
  private const val MEDIA_SIZE_HINT = "附件编码后总大小超过 12 MiB，请减少附件后重试"

  internal fun buildChatRequestBody(
    model: String,
    messages: List<ChatPayloadMessage>,
    media: Map<ChatMediaAttachment, ChatMediaData> = emptyMap(),
  ): JSONObject {
    val turns = JSONArray()
    for (message in messages) {
      val turn = JSONObject().put("role", message.role)
      turns.put(turn)
      if (message.attachments.isEmpty()) {
        turn.put("content", message.content)
        continue
      }

      val parts = JSONArray().put(JSONObject().put("type", "text").put("text", message.content))
      fun addUrl(type: String, mime: String, data: String) {
        parts.put(JSONObject().put("type", type).put(type, JSONObject().put("url", "data:$mime;base64,$data")))
      }
      for (attachment in message.attachments) {
        val data = media.getValue(attachment)
        when (attachment.type) {
          ChatMediaType.IMAGE -> addUrl("image_url", "image/jpeg", data.base64)
          ChatMediaType.AUDIO -> {
            val audio = JSONObject().put("data", data.base64).put("format", attachment.format)
            parts.put(JSONObject().put("type", "input_audio").put("input_audio", audio))
          }
          ChatMediaType.VIDEO -> if (data.jpegFrames.isNotEmpty()) {
            data.jpegFrames.forEach { addUrl("image_url", "image/jpeg", it) }
          } else {
            addUrl("video_url", "video/${attachment.format}", data.base64)
          }
        }
      }
      turn.put("content", parts)
    }
    return JSONObject().put("model", model.trim()).put("temperature", 0.4).put("messages", turns)
  }

  internal fun readMedia(attachment: ChatMediaAttachment, remainingBytes: Int = MAX_ENCODED_BYTES): ChatMediaData {
    val file = File(attachment.localPath)
    if (attachment.type == ChatMediaType.VIDEO) {
      val frames = mutableListOf<String>()
      val retriever = MediaMetadataRetriever()
      try {
        retriever.setDataSource(file.absolutePath)
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val frameCount = if (durationMs > 0) 4 else 1
        for (index in 0 until frameCount) {
          val timeUs = durationMs * 1000L * index / frameCount
          val option = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
          val frame = if (Build.VERSION.SDK_INT >= 27) {
            retriever.getScaledFrameAtTime(timeUs, option, 768, 768)
          } else {
            val raw = retriever.getFrameAtTime(timeUs, option) ?: continue
            val scale = minOf(1f, 768f / maxOf(raw.width, raw.height))
            Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true)
              .also { if (it !== raw) raw.recycle() }
          } ?: continue
          val bytes = ByteArrayOutputStream()
          if (frame.compress(Bitmap.CompressFormat.JPEG, 80, bytes)) {
            frames.add(Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP))
          }
          frame.recycle()
        }
      } catch (_: RuntimeException) {
        // Android 无法解码时保留已取得的帧，无帧时仅允许小视频直传。
      } finally {
        retriever.release()
      }
      if (frames.isNotEmpty()) {
        val uniqueFrames = frames.distinct()
        require(uniqueFrames.sumOf { it.length } <= remainingBytes) { MEDIA_SIZE_HINT }
        return ChatMediaData(jpegFrames = uniqueFrames)
      }
      require(file.length() <= 8L * 1024 * 1024) { "无法提取视频画面，原视频超过 8 MB，请选择较短的视频" }
    }
    // Base64 每 3 字节生成 4 个字符，先按文件长度检查再读入内存。
    require((file.length() + 2) / 3 * 4 <= remainingBytes) { MEDIA_SIZE_HINT }
    return ChatMediaData(Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
  }

  suspend fun sendChat(
    config: AppConfig,
    messages: List<ChatPayloadMessage>,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!config.isAiConfigured) {
          throw IllegalStateException("尚未配置 AI 服务器接口")
        }
        var remainingBytes = MAX_ENCODED_BYTES
        val media = messages.flatMap { it.attachments }.associateWith { attachment ->
          require(attachment.type.supportedBy(config)) { MEDIA_CAPABILITY_HINT }
          val data = readMedia(attachment, remainingBytes)
          remainingBytes -= data.base64.length + data.jpegFrames.sumOf { it.length }
          data
        }
        val payload = buildChatRequestBody(config.aiModel, messages, media).toString()

        val endpoint = resolveChatEndpoint(config.aiBaseUrl)
        val startMs = System.currentTimeMillis()
        val request =
          Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer ${config.aiBearerToken.trim()}")
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        try {
          aiLongClient.newCall(request).execute().use { response ->
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
              DiagnosticLogger.error(
                LogTag.AI,
                "AI 对话失败: endpoint=$endpoint, model=${config.aiModel}, msgCount=${messages.size}, elapsed=${elapsed}ms, code=${response.code}, body=$body",
              )
              throw IllegalStateException("AI 对话请求失败（HTTP ${response.code}）：${body.take(160)}")
            }
            val root = JSONObject(body)
            val reply =
              root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
                .trim()
            if (reply.isEmpty()) {
              DiagnosticLogger.warn(LogTag.AI, "AI 对话返回空回复: endpoint=$endpoint, model=${config.aiModel}, elapsed=${elapsed}ms")
              throw IllegalStateException("AI 服务器返回了空回复")
            }
            DiagnosticLogger.info(
              LogTag.AI,
              "AI 对话成功: endpoint=$endpoint, model=${config.aiModel}, msgCount=${messages.size}, elapsed=${elapsed}ms, replyChars=${reply.length}",
            )
            reply
          }
        } catch (e: Exception) {
          val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
          DiagnosticLogger.error(
            LogTag.AI,
            "AI 对话请求异常: endpoint=$endpoint, model=${config.aiModel}, elapsed=${elapsed}ms",
            throwable = e,
          )
          throw e
        }
      }
    }
}

/**
 * 医嘱录音转文字客户端（OpenAI 兼容 POST /v1/audio/transcriptions）。
 */
object AudioTranscriptionClient {
  suspend fun transcribeAudio(
    config: AppConfig,
    audioLocalPath: String,
    modelName: String = "whisper-1",
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!config.isAiConfigured) {
          throw IllegalStateException("尚未配置 AI 服务器接口")
        }
        val file = File(audioLocalPath)
        if (!file.exists()) {
          throw IllegalStateException("本地录音文件不存在或已被清理")
        }
        val multipart =
          MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
              "file",
              file.name,
              file.asRequestBody("audio/mp4".toMediaType()),
            )
            .addFormDataPart("model", modelName)
            .addFormDataPart("language", "zh")
            .build()

        val endpoint = resolveTranscriptionEndpoint(config.aiBaseUrl)
        val startMs = System.currentTimeMillis()
        val request =
          Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer ${config.aiBearerToken.trim()}")
            .post(multipart)
            .build()

        try {
          aiLongClient.newCall(request).execute().use { response ->
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val body = response.body?.string().orEmpty().trim()
            if (!response.isSuccessful) {
              DiagnosticLogger.error(
                LogTag.AI,
                "语音转写失败: endpoint=$endpoint, model=$modelName, fileSize=${file.length()}, elapsed=${elapsed}ms, code=${response.code}, body=$body",
              )
              throw IllegalStateException("语音转写失败（HTTP ${response.code}）：${body.take(140)}")
            }
            val transcript =
              try {
                JSONObject(body).optString("text").trim()
              } catch (_: Exception) {
                body
              }
            if (transcript.isBlank()) {
              DiagnosticLogger.warn(LogTag.AI, "语音转写返回空结果: endpoint=$endpoint, elapsed=${elapsed}ms")
              throw IllegalStateException("转写完成但未识别到有效文字")
            }
            DiagnosticLogger.info(
              LogTag.AI,
              "语音转写完成: endpoint=$endpoint, model=$modelName, fileSize=${file.length()}, elapsed=${elapsed}ms, chars=${transcript.length}",
            )
            transcript
          }
        } catch (e: Exception) {
          val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
          DiagnosticLogger.error(
            LogTag.AI,
            "语音转写请求异常: endpoint=$endpoint, model=$modelName, elapsed=${elapsed}ms",
            throwable = e,
          )
          throw e
        }
      }
    }
}
