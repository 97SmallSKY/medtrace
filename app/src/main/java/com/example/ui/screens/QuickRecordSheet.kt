package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AssignmentTurnedIn
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.MedAmber
import com.example.ui.theme.MedAmberSoft
import com.example.ui.theme.MedBg
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedOutline
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary

enum class QuickRecordOption(
  val title: String,
  val subtitle: String,
  val icon: ImageVector,
  val iconBg: Color,
  val iconTint: Color,
) {
  OCR_VISIT(
    title = "拍照识别病历",
    subtitle = "拍摄门诊病历或处方，自动提取信息",
    icon = Icons.Rounded.CameraAlt,
    iconBg = MedRedSoft,
    iconTint = MedRed,
  ),
  MANUAL_VISIT(
    title = "手动补录就诊 / 服药",
    subtitle = "补记就诊经过、科室与诊断结果",
    icon = Icons.Rounded.EditNote,
    iconBg = MedAmberSoft,
    iconTint = MedAmber,
  ),
  DOCTOR_ORDER(
    title = "医嘱与问诊记录",
    subtitle = "记录医生治疗决策、问诊大意与本地录音",
    icon = Icons.Rounded.AssignmentTurnedIn,
    iconBg = MedGreenSoft,
    iconTint = MedGreenDark,
  ),
  CHECKUP_PLAN(
    title = "新建检查 / 体检计划",
    subtitle = "安排复查时间、地点和检查项目",
    icon = Icons.Rounded.Science,
    iconBg = MedBlueSoft,
    iconTint = MedBlue,
  ),
  ADD_MEDICATION(
    title = "新增药品与库存",
    subtitle = "搜索常见药品词库，设置小数剂量与阈值",
    icon = Icons.Rounded.Medication,
    iconBg = MedRedSoft,
    iconTint = MedRed,
  ),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickRecordBottomSheet(
  onDismiss: () -> Unit,
  onSelectOption: (QuickRecordOption) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MedBg,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    dragHandle = {
      Box(
        modifier =
          Modifier.padding(top = 12.dp, bottom = 6.dp)
            .width(42.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(MedOutline.copy(alpha = 0.8f))
      )
    },
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 16.dp)
          .padding(bottom = 20.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.title_quick_record),
          style = MaterialTheme.typography.headlineMedium,
          color = MedTextPrimary,
        )
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("quick_record_cancel_button"),
        ) {
          Text(
            text = stringResource(R.string.action_cancel),
            style = MaterialTheme.typography.bodyLarge,
            color = MedTextSecondary,
          )
        }
      }

      // 一步直达：去掉单选圆圈与底部确认按钮，右侧轻量 '>' 箭头，点击直接关闭并进入对应录入页
      QuickRecordOption.entries.forEach { option ->
        Surface(
          onClick = { onSelectOption(option) },
          shape = RoundedCornerShape(20.dp),
          color = MedSurface,
          shadowElevation = 1.dp,
          modifier = Modifier.fillMaxWidth().testTag("quick_option_${option.name.lowercase()}"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier =
                Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).background(option.iconBg),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = option.icon,
                contentDescription = null,
                tint = option.iconTint,
                modifier = Modifier.size(26.dp),
              )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Text(
                text = option.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MedTextPrimary,
              )
              Text(
                text = option.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MedTextSecondary,
              )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
              imageVector = Icons.Rounded.ChevronRight,
              contentDescription = "进入",
              tint = MedTextSecondary,
              modifier = Modifier.size(22.dp),
            )
          }
        }
      }
    }
  }
}
