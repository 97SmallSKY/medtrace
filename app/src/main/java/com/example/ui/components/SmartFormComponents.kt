package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalPharmacy
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.DrugCatalogEntity
import com.example.data.local.HospitalHistoryEntity
import com.example.data.local.MedicalDepartments
import com.example.data.local.QuantityFormatter
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary

private val FRACTION_OPTIONS =
  listOf("1/4" to "0.25", "1/2" to "0.5", "1" to "1", "1.5" to "1.5", "2" to "2")

@Composable
fun FractionQuickChips(
  currentText: String,
  onSelect: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyRow(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    contentPadding = PaddingValues(vertical = 2.dp),
  ) {
    items(items = FRACTION_OPTIONS, key = { it.second }, contentType = { "fraction_chip" }) { (label, raw) ->
      val isSelected =
        currentText.toDoubleOrNull()?.let { kotlin.math.abs(it - raw.toDouble()) < 0.001 } == true
      Surface(
        onClick = { onSelect(raw) },
        shape = RoundedCornerShape(10.dp),
        color = if (isSelected) MedRedSoft else MedSurfaceMuted,
        border = BorderStroke(1.dp, if (isSelected) MedRed else MedDivider),
      ) {
        Text(
          text = label,
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          color = if (isSelected) MedRed else MedTextPrimary,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
      }
    }
  }
}

@Composable
fun HospitalAutocompleteField(
  value: String,
  onValueChange: (String) -> Unit,
  hospitals: List<HospitalHistoryEntity>,
  modifier: Modifier = Modifier,
) {
  var showSuggestions by remember { mutableStateOf(false) }
  val filtered by
    remember(value, hospitals) {
      derivedStateOf {
        val q = value.trim()
        if (q.isEmpty()) hospitals.take(5)
        else hospitals.filter { it.name.contains(q, ignoreCase = true) && it.name != q }.take(5)
      }
    }

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    OutlinedTextField(
      value = value,
      onValueChange = {
        onValueChange(it)
        showSuggestions = true
      },
      label = { Text("医院名称（自由输入，自动记忆）") },
      singleLine = true,
      trailingIcon = {
        if (hospitals.isNotEmpty()) {
          Icon(
            imageVector = Icons.Rounded.History,
            contentDescription = "历史医院",
            tint = MedTextSecondary,
            modifier = Modifier.clickable { showSuggestions = !showSuggestions },
          )
        }
      },
      modifier = Modifier.fillMaxWidth(),
    )

    if (showSuggestions && filtered.isNotEmpty()) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MedSurface,
        border = BorderStroke(1.dp, MedDivider),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.heightIn(max = 160.dp)) {
          filtered.forEachIndexed { idx, item ->
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clickable {
                    onValueChange(item.name)
                    showSuggestions = false
                  }
                  .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.History, contentDescription = null, tint = MedTextSecondary, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(item.name, style = MaterialTheme.typography.bodyMedium, color = MedTextPrimary, modifier = Modifier.weight(1f))
              Text("常用${item.usageCount}次", style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
            }
            if (idx < filtered.lastIndex) {
              HorizontalDivider(color = MedDivider.copy(alpha = 0.6f))
            }
          }
        }
      }
    } else if (hospitals.isNotEmpty()) {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(items = hospitals.take(4), key = { it.name }, contentType = { "hospital_chip" }) { item ->
          Surface(
            onClick = { onValueChange(item.name) },
            shape = RoundedCornerShape(10.dp),
            color = if (value == item.name) MedRedSoft else MedSurfaceMuted,
          ) {
            Text(
              text = item.name,
              style = MaterialTheme.typography.labelSmall,
              color = if (value == item.name) MedRed else MedTextSecondary,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
fun DepartmentPickerField(
  selectedDepartment: String,
  customDepartment: String,
  onSelectDepartment: (String) -> Unit,
  onCustomDepartmentChange: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var expanded by remember { mutableStateOf(false) }

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Box(modifier = Modifier.fillMaxWidth()) {
      OutlinedTextField(
        value = selectedDepartment,
        onValueChange = {},
        readOnly = true,
        label = { Text("科室选择") },
        trailingIcon = {
          Icon(Icons.Rounded.ArrowDropDown, contentDescription = "展开科室列表", tint = MedTextSecondary)
        },
        modifier = Modifier.fillMaxWidth(),
      )
      Box(
        modifier =
          Modifier.matchParentSize().clickable { expanded = true }
      )
      DropdownMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        modifier = Modifier.heightIn(max = 300.dp),
      ) {
        MedicalDepartments.ALL.forEach { dept ->
          DropdownMenuItem(
            text = {
              Text(
                text = dept,
                fontWeight = if (dept == selectedDepartment) FontWeight.Bold else FontWeight.Normal,
                color = if (dept == selectedDepartment) MedRed else MedTextPrimary,
              )
            },
            onClick = {
              onSelectDepartment(dept)
              expanded = false
            },
          )
        }
      }
    }

    if (selectedDepartment == MedicalDepartments.CUSTOM) {
      OutlinedTextField(
        value = customDepartment,
        onValueChange = onCustomDepartmentChange,
        label = { Text("输入自定义科室名称") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

@Composable
fun DrugCatalogSearchField(
  query: String,
  onQueryChange: (String) -> Unit,
  catalog: List<DrugCatalogEntity>,
  onPickDrug: (DrugCatalogEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showDropdown by remember { mutableStateOf(false) }
  val matches by
    remember(query, catalog) {
      derivedStateOf {
        val q = query.trim()
        if (q.isEmpty()) emptyList()
        else {
          catalog
            .filter {
              it.genericName.contains(q, ignoreCase = true) ||
                it.searchKeywords.contains(q, ignoreCase = true)
            }
            .take(6)
        }
      }
    }

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    OutlinedTextField(
      value = query,
      onValueChange = {
        onQueryChange(it)
        showDropdown = true
      },
      label = { Text("药品名称（支持关键词联想）") },
      placeholder = { Text("如：氨氯地平 / 二甲双胍 / 他汀") },
      leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = MedTextSecondary) },
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
    )

    if (showDropdown && matches.isNotEmpty()) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MedSurface,
        border = BorderStroke(1.dp, MedDivider),
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column {
          matches.forEachIndexed { idx, item ->
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clickable {
                    onPickDrug(item)
                    showDropdown = false
                  }
                  .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.LocalPharmacy, contentDescription = null, tint = MedBlue, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "${item.genericName}  ${item.specification}",
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                  color = MedTextPrimary,
                )
                Text(
                  text = "${item.packSize}${item.unit}/盒 · 日用${QuantityFormatter.format(item.defaultDailyDosage)}${item.unit} · ${item.defaultMealNote}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MedTextSecondary,
                )
              }
              if (item.isUserCustom) {
                Surface(shape = RoundedCornerShape(6.dp), color = MedBlueSoft) {
                  Text(
                    "自定义",
                    style = MaterialTheme.typography.labelSmall,
                    color = MedBlue,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
            }
            if (idx < matches.lastIndex) HorizontalDivider(color = MedDivider.copy(alpha = 0.6f))
          }
        }
      }
    }
  }
}

@Composable
fun EnumChipRow(
  options: List<String>,
  selected: String,
  onSelect: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyRow(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    contentPadding = PaddingValues(vertical = 2.dp),
  ) {
    items(items = options, key = { it }, contentType = { "enum_chip" }) { option ->
      val isSelected = selected == option
      Surface(
        onClick = { onSelect(option) },
        shape = RoundedCornerShape(10.dp),
        color = if (isSelected) MedRedSoft else MedSurfaceMuted,
        border = BorderStroke(1.dp, if (isSelected) MedRed else MedDivider),
      ) {
        Text(
          text = option,
          style =
            MaterialTheme.typography.labelSmall.copy(
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
            ),
          color = if (isSelected) MedRed else MedTextPrimary,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
      }
    }
  }
}

@Composable
fun EnumChipsWithInput(
  label: String,
  value: String,
  onValueChange: (String) -> Unit,
  options: List<String>,
  placeholder: String = "",
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    OutlinedTextField(
      value = value,
      onValueChange = onValueChange,
      label = { Text(label) },
      placeholder = if (placeholder.isNotBlank()) ({ Text(placeholder) }) else null,
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
    )
    EnumChipRow(
      options = options,
      selected = value.trim(),
      onSelect = onValueChange,
    )
  }
}

