package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.config.AppConfig
import com.example.data.local.CheckupEnums
import com.example.data.local.CheckupRecordEntity
import com.example.data.local.CheckupStatus
import com.example.data.local.DateUtils
import com.example.data.local.HospitalHistoryEntity
import com.example.data.local.ImageUploadStatus
import com.example.data.local.MedicalDepartments
import com.example.data.local.MedicalImageEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.remote.AiOcrClient
import com.example.data.remote.ImageUploadClient
import com.example.data.remote.MedicalImageProcessor
import com.example.ui.components.DepartmentPickerField
import com.example.ui.components.EnumChipRow
import com.example.ui.components.HospitalAutocompleteField
import com.example.ui.theme.MedAmber
import com.example.ui.theme.MedAmberSoft
import com.example.ui.theme.MedBg
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedGreen
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import java.io.File
import java.util.UUID
import kotlinx.coroutines.launch

private data class DraftMedicalImage(
  val localPath: String,
  val width: Int,
  val height: Int,
  val fileSizeBytes: Long,
  val remoteUrl: String? = null,
  val uploadStatus: String = ImageUploadStatus.LOCAL_ONLY,
)

@Composable
fun VisitOcrReviewScreen(
  config: AppConfig,
  hospitalHistory: List<HospitalHistoryEntity>,
  onBack: () -> Unit,
  onOpenSettings: () -> Unit,
  onSaveArchive: (
    visit: MedicalVisitEntity,
    images: List<MedicalImageEntity>,
    linkedCheckup: CheckupRecordEntity?,
  ) -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler { onBack() }

  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  val draftImages = remember { mutableStateListOf<DraftMedicalImage>() }
  var selectedPreviewIndex by remember { mutableIntStateOf(0) }
  var fullscreenImagePath by remember { mutableStateOf<String?>(null) }
  var pendingCameraFile by remember { mutableStateOf<File?>(null) }

  var isRecognizing by remember { mutableStateOf(false) }
  var isUploading by remember { mutableStateOf(false) }
  var aiExtracted by remember { mutableStateOf(false) }
  var aiRawSummary by remember { mutableStateOf("") }
  var ocrErrorMessage by remember { mutableStateOf<String?>(null) }
  var showUnconfiguredDialog by remember { mutableStateOf(false) }

  // Editable form state
  var visitDate by remember { mutableStateOf(DateUtils.todayIso()) }
  var visitTime by remember { mutableStateOf("09:30") }
  var hospital by remember { mutableStateOf("") }
  var selectedDept by remember { mutableStateOf(MedicalDepartments.ALL.first()) }
  var customDept by remember { mutableStateOf("") }
  var diagnosis by remember { mutableStateOf("") }
  var doctorAdvice by remember { mutableStateOf("") }

  // Optional linked follow-up checkup
  var linkCheckup by remember { mutableStateOf(false) }
  var followUpTitle by remember { mutableStateOf("复查血常规") }
  var followUpDate by remember { mutableStateOf(DateUtils.offsetDaysIso(7)) }
  var followUpTime by remember { mutableStateOf("08:30") }

  val resolvedDept =
    if (selectedDept == MedicalDepartments.CUSTOM) customDept.trim().ifBlank { "其他" }
    else selectedDept

  fun ingestUris(uris: List<Uri>) {
    if (uris.isEmpty()) return
    scope.launch {
      var added = 0
      uris.forEach { uri ->
        if (draftImages.size >= 6) return@forEach
        MedicalImageProcessor.compressAndSave(context, uri)
          .onSuccess { saved ->
            draftImages.add(
              DraftMedicalImage(
                localPath = saved.localPath,
                width = saved.width,
                height = saved.height,
                fileSizeBytes = saved.fileSizeBytes,
              )
            )
            added++
          }
          .onFailure {
            onShowMessage("部分图片读取失败，请重试")
          }
      }
      if (added > 0) {
        selectedPreviewIndex = (draftImages.size - 1).coerceAtLeast(0)
        onShowMessage("已压缩保存 $added 张病历图片至本地")
      }
    }
  }

  val galleryLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { uris ->
      ingestUris(uris)
    }

  val cameraLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
      val file = pendingCameraFile
      pendingCameraFile = null
      if (success && file != null && file.exists()) {
        val uri = Uri.fromFile(file)
        scope.launch {
          MedicalImageProcessor.compressAndSave(context, uri)
            .onSuccess { saved ->
              draftImages.add(
                DraftMedicalImage(
                  localPath = saved.localPath,
                  width = saved.width,
                  height = saved.height,
                  fileSizeBytes = saved.fileSizeBytes,
                )
              )
              selectedPreviewIndex = (draftImages.size - 1).coerceAtLeast(0)
            }
            .onFailure {
              onShowMessage("拍照图片处理失败：${it.message}")
            }
          runCatching { file.delete() }
        }
      } else {
        runCatching { file?.delete() }
      }
    }

  fun launchCamera() {
    val tmpDir = File(context.cacheDir, "camera_tmp").apply { mkdirs() }
    val outFile = File(tmpDir, "cap_${UUID.randomUUID()}.jpg")
    pendingCameraFile = outFile
    val uri =
      FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        outFile,
      )
    cameraLauncher.launch(uri)
  }

  val cameraPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) launchCamera()
      else onShowMessage("未授予相机权限，可从相册选择病历图片")
    }

  fun requestCameraCapture() {
    if (draftImages.size >= 6) {
      onShowMessage("单次就诊最多支持 6 张病历图片")
      return
    }
    val granted =
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    if (granted) launchCamera()
    else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
  }

  fun startUploadAndRecognize() {
    if (draftImages.isEmpty()) {
      onShowMessage("请先拍摄或选择至少一张病历图片")
      return
    }
    if (!config.isAiConfigured) {
      showUnconfiguredDialog = true
      return
    }
    ocrErrorMessage = null
    isRecognizing = true
    scope.launch {
      try {
        // 1. Archive to self-hosted image server if configured
        if (config.isImageServerConfigured) {
          isUploading = true
          draftImages.indices.forEach { idx ->
            val current = draftImages[idx]
            if (current.uploadStatus == ImageUploadStatus.UPLOADED) return@forEach
            draftImages[idx] = current.copy(uploadStatus = ImageUploadStatus.UPLOADING)
            ImageUploadClient.uploadImage(config, current.localPath)
              .onSuccess { url ->
                draftImages[idx] =
                  current.copy(remoteUrl = url, uploadStatus = ImageUploadStatus.UPLOADED)
              }
              .onFailure {
                draftImages[idx] = current.copy(uploadStatus = ImageUploadStatus.FAILED)
              }
          }
          isUploading = false
        }

        // 2. Call OpenAI-compatible multimodal API using local Base64 data URLs
        val localPaths = draftImages.map { it.localPath }
        AiOcrClient.recognizeMedicalImages(config, localPaths)
          .onSuccess { result ->
            aiExtracted = true
            if (result.hospital.isNotBlank()) hospital = result.hospital
            if (result.department.isNotBlank()) {
              if (result.department in MedicalDepartments.ALL) {
                selectedDept = result.department
                customDept = ""
              } else {
                selectedDept = MedicalDepartments.CUSTOM
                customDept = result.department
              }
            }
            if (result.visitDate.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) {
              visitDate = result.visitDate
            }
            if (result.visitTime.matches(Regex("^\\d{2}:\\d{2}$"))) {
              visitTime = result.visitTime
            }
            if (result.diagnosis.isNotBlank()) diagnosis = result.diagnosis
            if (result.doctorAdvice.isNotBlank()) doctorAdvice = result.doctorAdvice
            if (result.rawSummary.isNotBlank()) aiRawSummary = result.rawSummary
            if (result.followUpTitle.isNotBlank()) {
              linkCheckup = true
              followUpTitle = result.followUpTitle
              if (result.followUpDate.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) {
                followUpDate = result.followUpDate
              }
              if (result.followUpTime.matches(Regex("^\\d{2}:\\d{2}$"))) {
                followUpTime = result.followUpTime
              }
            }
            onShowMessage("AI 识别完成，请核对后归档到时间线")
          }
          .onFailure { err ->
            ocrErrorMessage = err.message ?: "AI 识别失败，请检查网络或接口配置"
          }
      } finally {
        isUploading = false
        isRecognizing = false
      }
    }
  }

  val anyUploaded = draftImages.any { it.uploadStatus == ImageUploadStatus.UPLOADED }
  val anyFailed = draftImages.any { it.uploadStatus == ImageUploadStatus.FAILED }
  val allUploaded =
    draftImages.isNotEmpty() && draftImages.all { it.uploadStatus == ImageUploadStatus.UPLOADED }

  Box(modifier = modifier.fillMaxSize().background(MedBg)) {
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
      // Top navigation bar matching Screenshot 05
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("ocr_back_button")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = MedTextPrimary)
        }
        Text(
          text = "核对病历信息",
          style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
          color = MedTextPrimary,
        )
      }

      // Scrollable body
      Column(
        modifier =
          Modifier.weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Image card (matches Screenshot 05 top white card)
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = MedSurface,
          shadowElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            if (draftImages.isEmpty()) {
              Surface(
                shape = RoundedCornerShape(18.dp),
                color = MedSurfaceMuted,
                border = BorderStroke(1.dp, MedDivider),
                modifier = Modifier.fillMaxWidth().height(190.dp),
              ) {
                Column(
                  modifier = Modifier.fillMaxSize().padding(16.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.Center,
                ) {
                  Icon(
                    Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = MedTextSecondary,
                    modifier = Modifier.size(36.dp),
                  )
                  Spacer(modifier = Modifier.height(8.dp))
                  Text(
                    "拍摄或选择门诊病历 / 处方 / 检查单",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MedTextPrimary,
                  )
                  Text(
                    "最多 6 张，自动压缩至长边 ≤1600px 存入本地",
                    style = MaterialTheme.typography.labelSmall,
                    color = MedTextSecondary,
                  )
                  Spacer(modifier = Modifier.height(14.dp))
                  Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                      onClick = ::requestCameraCapture,
                      colors = ButtonDefaults.buttonColors(containerColor = MedRed),
                      shape = RoundedCornerShape(14.dp),
                      modifier = Modifier.height(48.dp).testTag("ocr_capture_button"),
                    ) {
                      Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                      Spacer(modifier = Modifier.width(6.dp))
                      Text("拍照")
                    }
                    OutlinedButton(
                      onClick = {
                        galleryLauncher.launch(
                          PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                      },
                      shape = RoundedCornerShape(14.dp),
                      border = BorderStroke(1.dp, MedDivider),
                      modifier = Modifier.height(48.dp).testTag("ocr_pick_gallery_button"),
                    ) {
                      Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = MedTextPrimary, modifier = Modifier.size(18.dp))
                      Spacer(modifier = Modifier.width(6.dp))
                      Text("从相册选", color = MedTextPrimary)
                    }
                  }
                }
              }
            } else {
              val safeIdx = selectedPreviewIndex.coerceIn(0, draftImages.lastIndex)
              val activeImg = draftImages[safeIdx]
              Box(
                modifier =
                  Modifier.fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MedSurfaceMuted)
                    .clickable { fullscreenImagePath = activeImg.localPath },
              ) {
                AsyncImage(
                  model = File(activeImg.localPath),
                  contentDescription = "病历原图预览（点击放大）",
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize(),
                )
                Surface(
                  shape = CircleShape,
                  color = Color.Black.copy(alpha = 0.5f),
                  modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                ) {
                  Text(
                    "${safeIdx + 1}/${draftImages.size} · 点击放大",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                  )
                }
              }

              // Multi-image thumbnail strip
              LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(draftImages) { idx, img ->
                  val isSelected = idx == safeIdx
                  Box(
                    modifier =
                      Modifier.size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { selectedPreviewIndex = idx },
                  ) {
                    AsyncImage(
                      model = File(img.localPath),
                      contentDescription = "病历缩略图 ${idx + 1}",
                      contentScale = ContentScale.Crop,
                      modifier = Modifier.fillMaxSize(),
                    )
                    if (isSelected) {
                      Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(2.dp, MedRed),
                        modifier = Modifier.fillMaxSize(),
                      ) {}
                    }
                    Box(
                      modifier =
                        Modifier.align(Alignment.TopEnd)
                          .padding(2.dp)
                          .size(20.dp)
                          .clip(CircleShape)
                          .background(Color.Black.copy(alpha = 0.65f))
                          .clickable {
                            draftImages.removeAt(idx)
                            if (selectedPreviewIndex >= draftImages.size) {
                              selectedPreviewIndex = (draftImages.size - 1).coerceAtLeast(0)
                            }
                          },
                      contentAlignment = Alignment.Center,
                    ) {
                      Icon(Icons.Rounded.Close, contentDescription = "移除图片", tint = Color.White, modifier = Modifier.size(12.dp))
                    }
                  }
                }
                if (draftImages.size < 6) {
                  item {
                    Surface(
                      onClick = {
                        galleryLauncher.launch(
                          PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                      },
                      shape = RoundedCornerShape(12.dp),
                      color = MedSurfaceMuted,
                      border = BorderStroke(1.dp, MedDivider),
                      modifier = Modifier.size(64.dp),
                    ) {
                      Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                      ) {
                        Icon(Icons.Rounded.Add, contentDescription = "添加图片", tint = MedTextSecondary, modifier = Modifier.size(20.dp))
                        Text("加图", style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
                      }
                    }
                  }
                }
              }

              // Status row + recapture button matching Screenshot 05
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                val (statusIcon, statusColor, statusText) =
                  when {
                    isUploading -> Triple(Icons.Rounded.CloudUpload, MedBlue, "正在上传原图至自建图床…")
                    allUploaded -> Triple(Icons.Rounded.CloudDone, MedGreenDark, "原图已保存至自建服务器")
                    anyFailed -> Triple(Icons.Rounded.ErrorOutline, MedAmber, "部分上传失败，已本地存档")
                    !config.isImageServerConfigured -> Triple(Icons.Rounded.CloudOff, MedTextSecondary, "未配置图床，仅本地存档")
                    anyUploaded -> Triple(Icons.Rounded.CloudDone, MedGreenDark, "部分已上传图床")
                    else -> Triple(Icons.Rounded.CloudUpload, MedTextSecondary, "待上传 / 本地已保存")
                  }
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(statusIcon, contentDescription = null, tint = statusColor, modifier = Modifier.size(16.dp))
                  Text(
                    statusText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = statusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                TextButton(
                  onClick = ::requestCameraCapture,
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                  Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = MedRed, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("继续拍照", style = MaterialTheme.typography.labelMedium, color = MedRed)
                }
              }

              // Primary AI OCR trigger button
              Button(
                enabled = !isRecognizing,
                onClick = ::startUploadAndRecognize,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MedBlue, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ocr_recognize_button"),
              ) {
                if (isRecognizing) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Color.White,
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(if (isUploading) "上传原图中…" else "AI 正在识别病历…")
                } else {
                  Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(if (aiExtracted) "重新上传并 AI 识别" else "上传并 AI 识别")
                }
              }
            }

            if (ocrErrorMessage != null) {
              Surface(shape = RoundedCornerShape(12.dp), color = MedRedSoft, modifier = Modifier.fillMaxWidth()) {
                Text(
                  text = ocrErrorMessage.orEmpty(),
                  style = MaterialTheme.typography.bodySmall,
                  color = MedRed,
                  modifier = Modifier.padding(10.dp),
                )
              }
            }
          }
        }

        // Section Header matching Screenshot 05
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MedBlue, modifier = Modifier.size(18.dp))
            Text(
              "AI 识别结果",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = MedTextPrimary,
            )
            if (aiExtracted) {
              Surface(shape = RoundedCornerShape(8.dp), color = MedBlueSoft) {
                Text(
                  "已提取",
                  style = MaterialTheme.typography.labelSmall,
                  color = MedBlue,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }
          Text("请核对后归档", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
        }

        // Structured editable form card
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = MedSurface,
          shadowElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = visitDate,
                onValueChange = { visitDate = it },
                label = { Text("就诊日期") },
                placeholder = { Text("yyyy-MM-dd") },
                singleLine = true,
                modifier = Modifier.weight(1.2f),
              )
              OutlinedTextField(
                value = visitTime,
                onValueChange = { visitTime = it },
                label = { Text("时间") },
                placeholder = { Text("HH:mm") },
                singleLine = true,
                modifier = Modifier.weight(0.8f),
              )
            }
            HospitalAutocompleteField(
              value = hospital,
              onValueChange = { hospital = it },
              hospitals = hospitalHistory,
            )
            DepartmentPickerField(
              selectedDepartment = selectedDept,
              customDepartment = customDept,
              onSelectDepartment = { selectedDept = it },
              onCustomDepartmentChange = { customDept = it },
            )
            OutlinedTextField(
              value = diagnosis,
              onValueChange = { diagnosis = it },
              label = { Text("诊断结果") },
              placeholder = { Text("例如：原发性高血压、2 型糖尿病") },
              minLines = 2,
              modifier = Modifier.fillMaxWidth().testTag("ocr_diagnosis_input"),
            )
            OutlinedTextField(
              value = doctorAdvice,
              onValueChange = { doctorAdvice = it },
              label = { Text("医嘱与用药建议") },
              placeholder = { Text("例如：继续服用氨氯地平 5 mg，每日 1 次…") },
              minLines = 3,
              modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider(color = MedDivider)

            // Linked follow-up checkup switch
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  "关联复查提醒",
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = MedTextPrimary,
                )
                Text(
                  if (linkCheckup) "$followUpDate $followUpTime · $followUpTitle"
                  else "开启后自动写入今日提醒与时间线",
                  style = MaterialTheme.typography.bodySmall,
                  color = MedTextSecondary,
                )
              }
              Switch(
                checked = linkCheckup,
                onCheckedChange = { linkCheckup = it },
                colors =
                  SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = MedGreen,
                  ),
              )
            }

            if (linkCheckup) {
              OutlinedTextField(
                value = followUpTitle,
                onValueChange = { followUpTitle = it },
                label = { Text("复查项目") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                  value = followUpDate,
                  onValueChange = { followUpDate = it },
                  label = { Text("复查日期") },
                  singleLine = true,
                  modifier = Modifier.weight(1.2f),
                )
                OutlinedTextField(
                  value = followUpTime,
                  onValueChange = { followUpTime = it },
                  label = { Text("时间") },
                  singleLine = true,
                  modifier = Modifier.weight(0.8f),
                )
              }
              EnumChipRow(
                options = CheckupEnums.TIME_PRESETS,
                selected = followUpTime,
                onSelect = { followUpTime = it },
              )
            }
          }
        }
      }
    }

    // Bottom fixed red archive button matching Screenshot 05
    Surface(
      color = MedBg.copy(alpha = 0.96f),
      shadowElevation = 6.dp,
      modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
    ) {
      Box(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
      ) {
        Button(
          enabled = diagnosis.isNotBlank() && !isRecognizing,
          onClick = {
            val visitTs = DateUtils.epochForIsoAndTime(visitDate.trim().ifBlank { DateUtils.todayIso() }, visitTime.trim().ifBlank { "09:30" })
            val visitEntity =
              MedicalVisitEntity(
                visitTime = visitTs,
                hospital = hospital.trim().ifBlank { "门诊就诊" },
                department = resolvedDept,
                diagnosis = diagnosis.trim(),
                doctorAdvice = doctorAdvice.trim(),
                aiRawSummary = aiRawSummary,
                isAiExtracted = aiExtracted,
              )
            val imageEntities =
              draftImages.mapIndexed { idx, img ->
                MedicalImageEntity(
                  visitId = 0L,
                  localPath = img.localPath,
                  remoteUrl = img.remoteUrl,
                  width = img.width,
                  height = img.height,
                  fileSizeBytes = img.fileSizeBytes,
                  uploadStatus = img.uploadStatus,
                  sortOrder = idx,
                )
              }
            val checkupEntity =
              if (linkCheckup && followUpTitle.isNotBlank()) {
                val safeDate = followUpDate.trim().ifBlank { DateUtils.offsetDaysIso(7) }
                val safeTime = followUpTime.trim().ifBlank { "08:30" }
                CheckupRecordEntity(
                  title = followUpTitle.trim(),
                  hospital = hospital.trim().ifBlank { "市人民医院" },
                  location = resolvedDept,
                  scheduledDate = safeDate,
                  scheduledTime = safeTime,
                  scheduledAt = DateUtils.epochForIsoAndTime(safeDate, safeTime),
                  status = CheckupStatus.UPCOMING,
                  reminderEnabled = true,
                )
              } else null
            onSaveArchive(visitEntity, imageEntities, checkupEntity)
          },
          shape = RoundedCornerShape(20.dp),
          colors = ButtonDefaults.buttonColors(containerColor = MedRed, contentColor = Color.White),
          modifier = Modifier.fillMaxWidth().height(52.dp).testTag("ocr_archive_button"),
        ) {
          Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            "确认归档到时间线",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
        }
      }
    }
  }

  if (showUnconfiguredDialog) {
    AlertDialog(
      onDismissRequest = { showUnconfiguredDialog = false },
      containerColor = MedSurface,
      shape = RoundedCornerShape(24.dp),
      title = { Text("尚未配置 AI 服务器接口", style = MaterialTheme.typography.titleMedium) },
      text = {
        Text(
          "病历拍照多模态识别需要调用你的 OpenAI 兼容服务器接口（本地 Base64 传图，无需公网访问图片）。请先前往「我的 -> 配置 AI 接口」填写地址、Token 与模型名称。",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showUnconfiguredDialog = false
            onOpenSettings()
          },
          colors = ButtonDefaults.buttonColors(containerColor = MedRed),
        ) {
          Text("去设置")
        }
      },
      dismissButton = {
        TextButton(onClick = { showUnconfiguredDialog = false }) {
          Text("暂不识别，先手动填写", color = MedTextSecondary)
        }
      },
    )
  }

  fullscreenImagePath?.let { path ->
    OcrFullscreenZoomDialog(path = path, onDismiss = { fullscreenImagePath = null })
  }
}

@Composable
private fun OcrFullscreenZoomDialog(
  path: String,
  onDismiss: () -> Unit,
) {
  var scale by remember { mutableFloatStateOf(1f) }
  var offsetX by remember { mutableFloatStateOf(0f) }
  var offsetY by remember { mutableFloatStateOf(0f) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(Color.Black.copy(alpha = 0.94f))
          .pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
              val nextScale = (scale * zoom).coerceIn(1f, 4f)
              scale = nextScale
              if (nextScale > 1f) {
                offsetX += pan.x
                offsetY += pan.y
              } else {
                offsetX = 0f
                offsetY = 0f
              }
            }
          },
      contentAlignment = Alignment.Center,
    ) {
      AsyncImage(
        model = File(path),
        contentDescription = "病历原图全屏预览",
        contentScale = ContentScale.Fit,
        modifier =
          Modifier.fillMaxSize()
            .graphicsLayer(
              scaleX = scale,
              scaleY = scale,
              translationX = offsetX,
              translationY = offsetY,
            ),
      )
      IconButton(
        onClick = onDismiss,
        modifier =
          Modifier.align(Alignment.TopEnd)
            .padding(20.dp)
            .size(48.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.5f)),
      ) {
        Icon(Icons.Rounded.Close, contentDescription = "关闭全屏图片", tint = Color.White)
      }
    }
  }
}
