package com.nyxie.companion.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxie.companion.model.NyxieThemeSpec
import com.nyxie.companion.model.TodoItem
import com.nyxie.companion.network.NyxieClient
import com.nyxie.companion.ui.components.CinemaCard
import com.nyxie.companion.ui.components.CircularRingGauge
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val TODO_ICONS: List<Pair<String, ImageVector>> = listOf(
    "task" to Icons.Default.CheckCircle,
    "code" to Icons.Default.Code,
    "work" to Icons.Default.Work,
    "fitness" to Icons.Default.FitnessCenter,
    "study" to Icons.Default.MenuBook,
    "shopping" to Icons.Default.ShoppingCart,
    "call" to Icons.Default.Call,
    "star" to Icons.Default.Star,
    "rocket" to Icons.Default.RocketLaunch,
    "bolt" to Icons.Default.Bolt,
)

private val TODO_THEMES: List<Triple<String, String, Color>> = listOf(
    Triple("violet", "Royal", Color(0xFFA78BFA)),
    Triple("teal", "Mint", Color(0xFF2DD4BF)),
    Triple("amber", "Sunset", Color(0xFFF59E0B)),
    Triple("coral", "Coral", Color(0xFFF97316)),
    Triple("emerald", "Emerald", Color(0xFF22C55E)),
    Triple("rose", "Crimson", Color(0xFFF43F5E)),
)

private fun todoIconById(id: String): ImageVector =
    TODO_ICONS.firstOrNull { it.first == id }?.second ?: Icons.Default.CheckCircle

private fun todoColorById(id: String): Color =
    TODO_THEMES.firstOrNull { it.first == id }?.third ?: Color(0xFFA78BFA)

@Composable
fun TodoTabScreen(
    client: NyxieClient,
    theme: NyxieThemeSpec,
    todos: List<TodoItem>,
) {
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val todayStr = remember { fmt.format(Calendar.getInstance().time) }

    var selectedDate by remember { mutableStateOf(todayStr) }
    var monthOffset by remember { mutableIntStateOf(0) }
    var showCalendarGrid by remember { mutableStateOf(false) }
    var showResetMenu by remember { mutableStateOf(false) }

    var newTitle by remember { mutableStateOf("") }
    var selectedIcon by remember { mutableStateOf("task") }
    var selectedColorTheme by remember { mutableStateOf("violet") }

    val activeAccent = todoColorById(selectedColorTheme)
    val dayTodos = remember(todos, selectedDate) {
        todos.filter { (it.dueDate.ifBlank { todayStr }) == selectedDate }
    }
    val doneCount = dayTodos.count { it.done }

    // Calendar month calculation
    val calMonth = remember(monthOffset) {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, monthOffset)
        }
    }
    val monthTitle = remember(calMonth) {
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(calMonth.time)
    }
    val daysInMonth = calMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
    val firstDayOfWeek = calMonth.get(Calendar.DAY_OF_WEEK) - 1 // 0=Sun

    val datesWithPending = remember(todos) {
        todos.filter { !it.done }.map { it.dueDate.ifBlank { todayStr } }.toSet()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header: Task Progress Ring, Date, Calendar toggle & Reset option
        item {
            val pctDone = if (dayTodos.isEmpty()) 0f else (doneCount.toFloat() / dayTodos.size.toFloat()) * 100f
            CinemaCard(theme = theme, tint = activeAccent) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularRingGauge(
                            percent = pctDone,
                            centerText = "${pctDone.toInt()}",
                            centerUnit = "%",
                            label = "",
                            subtitle = "",
                            accent = activeAccent,
                            gradientEnd = theme.coral,
                            theme = theme,
                            ringSize = 54.dp,
                        )
                        Column {
                            Text(
                                text = if (selectedDate == todayStr) "Today · $selectedDate" else selectedDate,
                                color = theme.text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "$doneCount/${dayTodos.size} tasks done · Undone roll over",
                                color = theme.textMuted,
                                fontSize = 11.sp,
                            )
                        }
                    }
                    Row {
                        IconButton(onClick = { showCalendarGrid = !showCalendarGrid }) {
                            Icon(Icons.Default.CalendarMonth, contentDescription = "Calendar", tint = activeAccent)
                        }
                        Box {
                            IconButton(onClick = { showResetMenu = true }) {
                                Icon(Icons.Default.RestartAlt, contentDescription = "Reset", tint = Color(0xFFEF4444))
                            }
                            DropdownMenu(expanded = showResetMenu, onDismissRequest = { showResetMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Clear Completed") },
                                    onClick = {
                                        client.resetTodos("completed", selectedDate)
                                        showResetMenu = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Uncheck All Today") },
                                    onClick = {
                                        client.resetTodos("uncheck_day", selectedDate)
                                        showResetMenu = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete Selected Day") },
                                    onClick = {
                                        client.resetTodos("day", selectedDate)
                                        showResetMenu = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Reset All Tasks", color = Color(0xFFEF4444)) },
                                    onClick = {
                                        client.resetTodos("all", "")
                                        showResetMenu = false
                                    },
                                )
                            }
                        }
                    }
                }

                // Quick 7-day strip
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    (-2..5).forEach { delta ->
                        val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, delta) }
                        val dStr = fmt.format(c.time)
                        val dayNum = SimpleDateFormat("dd", Locale.US).format(c.time)
                        val dayName = SimpleDateFormat("EEE", Locale.US).format(c.time)
                        val isSel = dStr == selectedDate
                        Surface(
                            onClick = { selectedDate = dStr },
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSel) activeAccent else theme.surfaceElevated,
                            border = BorderStroke(1.dp, if (isSel) activeAccent else theme.cardBorder),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(dayName, fontSize = 9.sp, color = if (isSel) Color.White.copy(alpha = 0.85f) else theme.textMuted)
                                Text(dayNum, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (isSel) Color.White else theme.text)
                                if (datesWithPending.contains(dStr)) {
                                    Box(Modifier.size(5.dp).clip(CircleShape).background(if (isSel) Color.White else activeAccent))
                                }
                            }
                        }
                    }
                }

                // Expandable Full Month Calendar
                if (showCalendarGrid) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { monthOffset-- }) { Icon(Icons.Default.ChevronLeft, null, tint = theme.text) }
                        Text(monthTitle, color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        IconButton(onClick = { monthOffset++ }) { Icon(Icons.Default.ChevronRight, null, tint = theme.text) }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        listOf("S", "M", "T", "W", "T", "F", "S").forEach {
                            Text(it, modifier = Modifier.weight(1f), color = theme.textMuted, fontSize = 10.sp)
                        }
                    }
                    val totalCells = firstDayOfWeek + daysInMonth
                    val rows = (totalCells + 6) / 7
                    for (r in 0 until rows) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            for (col in 0 until 7) {
                                val cellIdx = r * 7 + col
                                val day = cellIdx - firstDayOfWeek + 1
                                if (day in 1..daysInMonth) {
                                    val c = (calMonth.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, day) }
                                    val dStr = fmt.format(c.time)
                                    val isSel = dStr == selectedDate
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSel) activeAccent.copy(alpha = 0.28f) else Color.Transparent)
                                            .clickable { selectedDate = dStr }
                                            .padding(vertical = 6.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("$day", color = if (isSel) activeAccent else theme.text, fontSize = 12.sp)
                                            if (datesWithPending.contains(dStr)) {
                                                Box(Modifier.size(4.dp).clip(CircleShape).background(activeAccent))
                                            }
                                        }
                                    }
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Theme & Icon Selector + Add Task Input
        item {
            CinemaCard(theme = theme) {
                Text("ADD TASK FOR $selectedDate", color = activeAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TODO_THEMES.forEach { (id, label, col) ->
                        FilterChip(
                            selected = selectedColorTheme == id,
                            onClick = { selectedColorTheme = id },
                            leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(col)) },
                            label = { Text(label, fontSize = 10.sp) },
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TODO_ICONS.forEach { (id, ic) ->
                        IconButton(
                            onClick = { selectedIcon = id },
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selectedIcon == id) activeAccent.copy(alpha = 0.25f) else Color.Transparent),
                        ) {
                            Icon(ic, contentDescription = id, tint = if (selectedIcon == id) activeAccent else theme.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        placeholder = { Text("Write a task...", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                    Button(
                        onClick = {
                            if (newTitle.isNotBlank()) {
                                client.addTodo(newTitle.trim(), selectedDate, selectedIcon, selectedColorTheme)
                                newTitle = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = activeAccent, contentColor = Color(0xFF0A080E)),
                    ) { Text("Add", fontWeight = FontWeight.Bold) }
                }
            }
        }

        if (dayTodos.isEmpty()) {
            item {
                CinemaCard(theme = theme) {
                    Text("No tasks scheduled for $selectedDate.", color = theme.textMuted, fontSize = 12.sp)
                }
            }
        }

        // Task Items with Strikethrough (line cutting the word) when done!
        items(dayTodos, key = { it.id }) { item ->
            val itemAccent = todoColorById(item.colorTheme)
            Surface(
                onClick = { client.toggleTodo(item.id) },
                shape = RoundedCornerShape(14.dp),
                color = if (item.done) theme.surface.copy(alpha = 0.55f) else itemAccent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, if (item.done) theme.cardBorder else itemAccent.copy(alpha = 0.45f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Checkbox(
                        checked = item.done,
                        onCheckedChange = { client.toggleTodo(item.id) },
                        colors = CheckboxDefaults.colors(checkedColor = itemAccent, uncheckedColor = itemAccent),
                    )
                    Icon(
                        todoIconById(item.icon),
                        contentDescription = null,
                        tint = if (item.done) theme.textMuted else itemAccent,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            color = if (item.done) theme.textMuted else theme.text,
                            fontSize = 14.sp,
                            fontWeight = if (item.done) FontWeight.Normal else FontWeight.Medium,
                            textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None,
                        )
                        if (item.carriedFrom.isNotBlank() && !item.done) {
                            Text(
                                text = "Piled up from ${item.carriedFrom}",
                                color = Color(0xFFF59E0B),
                                fontSize = 10.sp,
                            )
                        }
                    }
                    IconButton(onClick = { client.deleteTodo(item.id) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Delete", tint = theme.textMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
