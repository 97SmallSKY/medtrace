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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalPharmacy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DrugCatalogEntity
import com.example.data.local.DrugSpecCodec
import com.example.data.local.HospitalHistoryEntity
import com.example.data.local.MedicalDepartments
import com.example.data.local.MedicationEnums
import com.example.ui.theme.MedBlue
import com.example.ui.theme.MedBlueSoft
import com.example.ui.theme.MedDivider
import com.example.ui.theme.MedGreenDark
import com.example.ui.theme.MedGreenSoft
import com.example.ui.theme.MedRed
import com.example.ui.theme.MedRedSoft
import com.example.ui.theme.MedSurface
import com.example.ui.theme.MedSurfaceMuted
import com.example.ui.theme.MedTextPrimary
import com.example.ui.theme.MedTextSecondary
import kotlinx.coroutines.launch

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

/**
 * 紧凑型 Material 3 等宽下拉枚举框（ExposedDropdownMenuBox），支持锁定态与最大高度滚动防溢出。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompactDropdownField(
  label: String,
  selectedLabel: String,
  options: List<String>,
  onSelect: (Int, String) -> Unit,
  modifier: Modifier = Modifier,
  locked: Boolean = false,
) {
  var expanded by remember { mutableStateOf(false) }

  if (locked || options.size <= 1) {
    OutlinedTextField(
      value = selectedLabel,
      onValueChange = {},
      readOnly = true,
      enabled = true,
      label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
      trailingIcon = {
        if (locked || options.size == 1) {
          Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = "已自动锁定",
            tint = MedTextSecondary,
            modifier = Modifier.size(16.dp),
          )
        }
      },
      singleLine = true,
      modifier = modifier.fillMaxWidth(),
    )
    return
  }

  ExposedDropdownMenuBox(
    expanded = expanded,
    onExpandedChange = { expanded = !expanded },
    modifier = modifier.fillMaxWidth(),
  ) {
    OutlinedTextField(
      value = selectedLabel,
      onValueChange = {},
      readOnly = true,
      label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
      trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
      singleLine = true,
      modifier =
        Modifier.fillMaxWidth()
          .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
    )
    ExposedDropdownMenu(
      expanded = expanded,
      onDismissRequest = { expanded = false },
      modifier = Modifier.exposedDropdownSize().heightIn(max = 220.dp),
    ) {
      options.forEachIndexed { index, option ->
        val isSel = option == selectedLabel
        DropdownMenuItem(
          text = {
            Text(
              text = option,
              fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
              color = if (isSel) MedRed else MedTextPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
          onClick = {
            onSelect(index, option)
            expanded = false
          },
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
        modifier = Modifier.matchParentSize().clickable { expanded = true }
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
                it.searchKeywords.contains(q, ignoreCase = true) ||
                it.category.contains(q, ignoreCase = true)
            }
            .sortedByDescending { it.genericName.startsWith(q, ignoreCase = true) }
            .take(8)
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
      label = { Text("药品名称（支持拼音首字母 / 商品名搜索）") },
      placeholder = { Text("如：优甲乐 / 甲巯咪唑 / 999 / blf") },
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
        Column(modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
          matches.forEachIndexed { idx, item ->
            val specs = remember(item.specsSpecPackList, item.specification, item.packSize) {
              DrugSpecCodec.parse(item.specsSpecPackList, item.specification, item.packSize)
            }
            val formLabel = MedicationEnums.labelFor(item.formType)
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
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = item.genericName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MedTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                  )
                  Surface(shape = RoundedCornerShape(6.dp), color = MedSurfaceMuted) {
                    Text(
                      text = formLabel,
                      style = MaterialTheme.typography.labelSmall,
                      color = MedTextSecondary,
                      modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                  }
                }
                val specHint =
                  if (specs.size > 1) "${specs.size}种规格可选 · 默认 ${item.specification}"
                  else "${item.specification} · ${item.packSize}${item.unit}/盒"
                val catPrefix = if (item.category.isNotBlank()) "${item.category} · " else ""
                Text(
                  text = "$catPrefix$specHint",
                  style = MaterialTheme.typography.labelSmall,
                  color = MedTextSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Spacer(modifier = Modifier.width(6.dp))
              if (item.isUserCustom) {
                Surface(shape = RoundedCornerShape(6.dp), color = MedBlueSoft) {
                  Text(
                    "自定义",
                    style = MaterialTheme.typography.labelSmall,
                    color = MedBlue,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              } else if (specs.size > 1) {
                Surface(shape = RoundedCornerShape(6.dp), color = MedGreenSoft) {
                  Text(
                    "多规格",
                    style = MaterialTheme.typography.labelSmall,
                    color = MedGreenDark,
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

/**
 * 标准下拉样式的日期选择触发框（与 ExposedDropdownMenuBox 视觉一致，点击弹出 DatePickerDialog）。
 */
@Composable
fun DatePickerTriggerField(
  label: String,
  value: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxWidth()) {
    OutlinedTextField(
      value = value,
      onValueChange = {},
      readOnly = true,
      label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
      trailingIcon = {
        Icon(
          imageVector = Icons.Rounded.ArrowDropDown,
          contentDescription = "选择$label",
          tint = MedTextSecondary,
        )
      },
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
    )
    Box(modifier = Modifier.matchParentSize().clickable(onClick = onClick))
  }
}

/**
 * 原生双列「时 / 分」滑动滚轮时间选择器（LazyColumn + rememberSnapFlingBehavior 居中吸附）。
 */
@Composable
fun WheelTimePickerDialog(
  title: String,
  initialTime: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
  minExclusiveTime: String? = null,
) {
  val parsed = com.example.data.local.ScheduleDoseResolver.parseMinutesOfDay(initialTime) ?: (8 * 60)
  var selectedHour by remember(initialTime) { mutableStateOf(parsed / 60) }
  var selectedMinute by remember(initialTime) { mutableStateOf(parsed % 60) }

  val candidate = "%02d:%02d".format(selectedHour, selectedMinute)
  val isValid =
    minExclusiveTime == null ||
      com.example.data.local.ScheduleDoseResolver.isValidCustomOverdueTime(minExclusiveTime, candidate)

  androidx.compose.material3.AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MedSurface,
    shape = RoundedCornerShape(24.dp),
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        Text(
          text = "上下循环滑动选择时与分 · 当前 $candidate",
          style = MaterialTheme.typography.labelSmall,
          color = MedTextSecondary,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text("时", style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
            WheelNumberColumn(
              values = (0..23).toList(),
              selectedValue = selectedHour,
              onValueChange = { selectedHour = it },
              repeatCount = 40,
              modifier = Modifier.fillMaxWidth(),
            )
          }
          Text(
            text = ":",
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = MedRed,
            modifier = Modifier.padding(top = 18.dp, start = 6.dp, end = 6.dp),
          )
          Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text("分", style = MaterialTheme.typography.labelSmall, color = MedTextSecondary)
            WheelNumberColumn(
              values = (0..59).toList(),
              selectedValue = selectedMinute,
              onValueChange = { selectedMinute = it },
              repeatCount = 40,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
        if (!isValid) {
          Text(
            text = "请选择严格晚于 $minExclusiveTime 的时间",
            style = MaterialTheme.typography.labelSmall,
            color = MedRed,
          )
        }
      }
    },
    dismissButton = {
      androidx.compose.material3.TextButton(onClick = onDismiss) {
        Text("取消", color = MedTextSecondary)
      }
    },
    confirmButton = {
      androidx.compose.material3.Button(
        enabled = isValid,
        onClick = { onConfirm(candidate) },
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MedRed),
      ) {
        Text("确定")
      }
    },
  )
}

@Composable
private fun WheelNumberColumn(
  values: List<Int>,
  selectedValue: Int,
  onValueChange: (Int) -> Unit,
  repeatCount: Int = 40,
  modifier: Modifier = Modifier,
) {
  if (values.isEmpty()) return
  val itemHeight = 44.dp
  val visibleCount = 5
  val safeRepeat = repeatCount.coerceAtLeast(1)
  val totalCount = values.size * safeRepeat
  val middleCycle = safeRepeat / 2
  val valueIndex = values.indexOf(selectedValue).coerceAtLeast(0)
  val initialIndex = middleCycle * values.size + valueIndex
  val listState =
    androidx.compose.foundation.lazy.rememberLazyListState(
      initialFirstVisibleItemIndex = initialIndex,
    )
  val flingBehavior =
    androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(lazyListState = listState)
  val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()

  // 根据视口中心实时计算居中项（contentPadding 上下各 2 行，因此 item idx 居中时其 offset 接近 0）
  val centeredIndex by
    remember(totalCount) {
      derivedStateOf {
        val layout = listState.layoutInfo
        val viewportCenter = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
        layout.visibleItemsInfo
          .minByOrNull { kotlin.math.abs((it.offset + it.size / 2) - viewportCenter) }
          ?.index
          ?.coerceIn(0, totalCount - 1)
          ?: initialIndex
      }
    }

  androidx.compose.runtime.LaunchedEffect(centeredIndex) {
    val v = values[centeredIndex % values.size]
    if (v != selectedValue) {
      onValueChange(v)
    }
  }

  // 当滚动停止且接近重复列表两端时，无感重置回中间周期，实现真正的无限上下循环滑动
  androidx.compose.runtime.LaunchedEffect(listState.isScrollInProgress) {
    if (!listState.isScrollInProgress && safeRepeat >= 6) {
      val edgeMargin = values.size * 2
      if (centeredIndex < edgeMargin || centeredIndex > totalCount - 1 - edgeMargin) {
        val recentered = middleCycle * values.size + (centeredIndex % values.size)
        listState.scrollToItem(recentered)
      }
    }
  }

  Box(
    modifier = modifier.heightIn(min = itemHeight * visibleCount, max = itemHeight * visibleCount),
    contentAlignment = Alignment.Center,
  ) {
    // 中央高亮选中条
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = MedRedSoft,
      border = BorderStroke(1.dp, MedRed.copy(alpha = 0.35f)),
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = itemHeight, max = itemHeight),
    ) {}

    androidx.compose.foundation.lazy.LazyColumn(
      state = listState,
      flingBehavior = flingBehavior,
      contentPadding = PaddingValues(vertical = itemHeight * 2),
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.fillMaxWidth(),
    ) {
      items(count = totalCount, key = { it }) { idx ->
        val value = values[idx % values.size]
        val distance = kotlin.math.abs(idx - centeredIndex)
        val isCenter = distance == 0
        val alpha =
          when (distance) {
            0 -> 1f
            1 -> 0.55f
            else -> 0.25f
          }
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = itemHeight, max = itemHeight)
              .clickable {
                onValueChange(value)
                coroutineScope.launch { listState.animateScrollToItem(idx) }
              },
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "%02d".format(value),
            style =
              if (isCenter) MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
              else MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal),
            color = if (isCenter) MedRed else MedTextPrimary.copy(alpha = alpha),
          )
        }
      }
    }
  }
}

data class DropdownOption(val label: String, val value: String)

fun List<String>.asOptions() = map { DropdownOption(it, it) }

fun List<Pair<String, String>>.asLabeledOptions() = map { DropdownOption(it.first, it.second) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditableDropdownField(
  label: String,
  value: String,
  options: List<DropdownOption>,
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  suffix: String? = null,
  isError: Boolean = false,
) {
  var expanded by remember { mutableStateOf(false) }
  ExposedDropdownMenuBox(
    expanded = expanded,
    onExpandedChange = { expanded = it },
    modifier = modifier.fillMaxWidth(),
  ) {
    OutlinedTextField(
      value = value,
      onValueChange = { expanded = false; onValueChange(it) },
      label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
      singleLine = true,
      isError = isError,
      suffix = suffix?.let { { Text(it) } },
      trailingIcon = {
        Box(Modifier.menuAnchor(ExposedDropdownMenuAnchorType.SecondaryEditable)) {
          ExposedDropdownMenuDefaults.TrailingIcon(expanded)
        }
      },
      modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
    )
    ExposedDropdownMenu(
      expanded = expanded,
      onDismissRequest = { expanded = false },
      modifier = Modifier.exposedDropdownSize().heightIn(max = 220.dp),
    ) {
      options.forEach { option ->
        DropdownMenuItem(
          text = { Text(option.label) },
          onClick = { onValueChange(option.value); expanded = false },
        )
      }
    }
  }
}
