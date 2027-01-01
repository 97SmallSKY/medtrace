package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.TodayUiState
import com.example.ui.theme.MedBg
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary

@Composable
fun AiPreviewTab(uiState: TodayUiState, modifier: Modifier = Modifier) {
  Column(
    modifier = modifier.fillMaxSize().background(MedBg).padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Text("AI 助手", style = MaterialTheme.typography.headlineLarge, color = MedTextPrimary)
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(22.dp),
      color = MedSurface,
      shadowElevation = 2.dp,
    ) {
      Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Box(
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(MedBlueSoft),
            contentAlignment = Alignment.Center,
          ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MedBlue)
          }
          Column {
            Text("双模式 AI 助手准备中", style = MaterialTheme.typography.titleMedium, color = MedTextPrimary)
            Text("严格走自建接口，未配置时弹窗引导设置", style = MaterialTheme.typography.bodySmall, color = MedTextSecondary)
          }
        }
        Text(
          "当前已归档 ${uiState.allVisits.size} 条就诊、${uiState.doctorOrders.size} 条医嘱记录、${uiState.allCheckups.size} 项检查与 ${uiState.medications.size} 种在服药品。Milestone 4 将接入 TimelineContextBuilder 正序拼装、自建 OpenAI 兼容对话及网页 AI 快捷复制模式。",
          style = MaterialTheme.typography.bodySmall,
          color = MedTextSecondary,
        )
      }
    }
  }
}
