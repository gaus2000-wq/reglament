package ru.pavel.reglament

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initial = ReglamentStorage.load(this)
        ReglamentNotifier.refreshAll(this, initial)
        setContent {
            ReglamentApp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReglamentApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var data by remember { mutableStateOf(ReglamentStorage.load(context)) }
    var showAddTask by remember { mutableStateOf(false) }
    var showAddVehicleItem by remember { mutableStateOf(false) }
    var showMileageDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var snoozeTarget by remember { mutableStateOf<ReglamentTask?>(null) }
    var pendingVoice by remember { mutableStateOf<((String) -> Unit)?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                data = ReglamentStorage.load(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val text = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (text.isNotBlank()) pendingVoice?.invoke(text)
        }
        pendingVoice = null
    }

    val startVoice: ((String) -> Unit) -> Unit = { cb ->
        pendingVoice = cb
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            }
            voiceLauncher.launch(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Голосовой ввод недоступен", Toast.LENGTH_SHORT).show()
        }
    }

    val updateData: (ReglamentData) -> Unit = { newData ->
        data = newData
        ReglamentStorage.save(context, newData)
        ReglamentNotifier.refreshAll(context, newData)
    }
	val sortedTasks = remember(data.tasks) {
        data.tasks.sortedBy { ReglamentDate.parseMillis(it.nextDate) ?: Long.MAX_VALUE }
    }
    val colors = if (data.darkTheme) darkColorScheme() else lightColorScheme()

    MaterialTheme(colorScheme = colors) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Регламент", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = { showBackupDialog = true }) {
                            Icon(Icons.Default.ImportExport, contentDescription = "Перенос")
                        }
                        IconButton(onClick = { updateData(data.copy(darkTheme = !data.darkTheme)) }) {
                            Icon(
                                imageVector = if (data.darkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                contentDescription = "Тема"
                            )
                        }
                    }
                )
            },
            floatingActionButton = {
                FloatingActionButton(onClick = { showAddTask = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Новое дело")
                }
            }
        ) { pad ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(pad).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 84.dp)
            ) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Автомобиль • Пробег", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("Текущий: ${data.currentMileage} км", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                }
                                Button(onClick = { showMileageDialog = true }) { Text("Пробег") }
                                IconButton(onClick = { showAddVehicleItem = true }) {
                                    Icon(Icons.Default.AddCircleOutline, contentDescription = "Добавить ТО")
                                }
                            }

                            data.vehicleItems.forEach { item ->
                                val left = item.targetKm - data.currentMileage
                                val isUrgent = left <= 500
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = if (isUrgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.title, fontWeight = FontWeight.SemiBold)
                                            val leftText = if (left > 0) "Осталось: $left км (цель ${item.targetKm})" else "Пора! Перепробег ${-left} км"
                                            Text(
                                                leftText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isUrgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        TextButton(onClick = {
                                            val nextTarget = data.currentMileage + item.intervalKm
                                            val upd = data.vehicleItems.map {
                                                if (it.id == item.id) it.copy(targetKm = nextTarget) else it
                                            }
                                            updateData(data.copy(vehicleItems = upd))
                                        }) { Text("Заменено") }
                                        IconButton(onClick = {
                                            updateData(data.copy(vehicleItems = data.vehicleItems.filterNot { it.id == item.id }))
                                        }) { Icon(Icons.Default.Delete, contentDescription = "Удалить") }
                                    }
                                }
                            }
                        }
                    }
                }

                items(sortedTasks, key = { it.id }) { task ->
                    val days = ReglamentDate.daysFromToday(task.nextDate)
                    val isDue = days <= 0L
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDue) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(task.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    val cycleStr = if (task.periodUnit == PeriodUnit.ONCE) "разово" else "раз в ${task.periodValue} ${task.periodUnit.genitive}"
                                    val statusStr = when {
                                        days < 0 -> "ПРОСРОЧЕНО на ${-days} дн. (${task.nextDate})"
                                        days == 0L -> "СРОК СЕГОДНЯ (${task.nextDate})"
                                        else -> "Через $days дн. • ${task.nextDate} ($cycleStr)"
                                    }
                                    Text(
                                        statusStr,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isDue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    )
                                    if (task.note.isNotBlank()) Text(task.note, style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = {
                                    updateData(data.copy(tasks = data.tasks.filterNot { it.id == task.id }))
                                }) { Icon(Icons.Default.Delete, contentDescription = "Удалить") }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    val upd = data.tasks.mapNotNull { t ->
                                        if (t.id == task.id) {
                                            if (t.periodUnit == PeriodUnit.ONCE) null
                                            else t.copy(nextDate = ReglamentDate.nextCycleDate(t.periodValue, t.periodUnit))
                                        } else t
                                    }
                                    updateData(data.copy(tasks = upd))
                                }) { Text("Сделано") }

                                OutlinedButton(onClick = { snoozeTarget = task }) { Text("Перенести") }
                            }
                        }
                    }
                }
				item {
                Text(
                    text = "Разработчик: просто Паша",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
           }
        }
if (showMileageDialog) {
            var kmText by remember { mutableStateOf("${data.currentMileage}") }
            AlertDialog(
                onDismissRequest = { showMileageDialog = false },
                title = { Text("Текущий пробег авто") },
                text = {
                    OutlinedTextField(
                        value = kmText,
                        onValueChange = { kmText = it },
                        label = { Text("Пробег на одометре (км)") },
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val km = kmText.trim().toIntOrNull()
                        if (km != null && km > 0) {
                            updateData(data.copy(currentMileage = km))
                            showMileageDialog = false
                        }
                    }) { Text("Сохранить") }
                },
                dismissButton = { TextButton(onClick = { showMileageDialog = false }) { Text("Отмена") } }
            )
        }

        if (showAddVehicleItem) {
            var title by remember { mutableStateOf("") }
            var targetText by remember { mutableStateOf("${data.currentMileage + 7500}") }
            var stepText by remember { mutableStateOf("7500") }
            AlertDialog(
                onDismissRequest = { showAddVehicleItem = false },
                title = { Text("Контроль по пробегу") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Что менять (Масло, ГРМ...)") }, singleLine = true)
                        OutlinedTextField(value = targetText, onValueChange = { targetText = it }, label = { Text("Пробег следующей замены (км)") }, singleLine = true)
                        OutlinedTextField(value = stepText, onValueChange = { stepText = it }, label = { Text("Интервал повтора (км)") }, singleLine = true)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val tKm = targetText.trim().toIntOrNull() ?: 0
                        val sKm = stepText.trim().toIntOrNull() ?: 7500
                        if (title.isNotBlank() && tKm > 0) {
                            val item = VehicleItem(System.currentTimeMillis(), title.trim(), tKm, sKm)
                            updateData(data.copy(vehicleItems = data.vehicleItems + item))
                            showAddVehicleItem = false
                        }
                    }) { Text("Добавить") }
                },
                dismissButton = { TextButton(onClick = { showAddVehicleItem = false }) { Text("Отмена") } }
            )
        }

         snoozeTarget?.let { target ->
            var customDate by remember { mutableStateOf(ReglamentDate.addDays(ReglamentDate.today(), 1)) }
            AlertDialog(
                onDismissRequest = { snoozeTarget = null },
                title = { Text("Перенести: ${target.title}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { customDate = ReglamentDate.addDays(ReglamentDate.today(), 1) }) { Text("+1 дн") }
                            OutlinedButton(onClick = { customDate = ReglamentDate.addDays(ReglamentDate.today(), 3) }) { Text("+3 дн") }
                            OutlinedButton(onClick = { customDate = ReglamentDate.addDays(ReglamentDate.today(), 7) }) { Text("+7 дн") }
                        }
                        OutlinedTextField(value = customDate, onValueChange = { customDate = it }, label = { Text("Новая дата (ДД.ММ.ГГГГ)") }, singleLine = true)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val upd = data.tasks.map { if (it.id == target.id) it.copy(nextDate = customDate.trim()) else it }
                        updateData(data.copy(tasks = upd))
                        snoozeTarget = null
                    }) { Text("Перенести") }
                },
                dismissButton = { TextButton(onClick = { snoozeTarget = null }) { Text("Отмена") } }
            )
        }

        if (showAddTask) {
            var title by remember { mutableStateOf("") }
            var date by remember { mutableStateOf(ReglamentDate.today()) }
            var pValText by remember { mutableStateOf("1") }
            var pUnit by remember { mutableStateOf(PeriodUnit.YEARS) }
            var note by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showAddTask = false },
                title = { Text("Новое дело в регламент") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Название дела") },
                            trailingIcon = {
                                IconButton(onClick = { startVoice { title = it } }) { Icon(Icons.Default.Mic, contentDescription = "Голос") }
                            }
                        )
                        OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Дата напоминания (ДД.ММ.ГГГГ)") }, singleLine = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = pValText, onValueChange = { pValText = it }, modifier = Modifier.weight(1f), label = { Text("Через") }, singleLine = true)
                            OutlinedButton(onClick = {
                                val nextIdx = (pUnit.ordinal + 1) % PeriodUnit.values().size
                                pUnit = PeriodUnit.values()[nextIdx]
                            }) { Text(pUnit.title) }
                        }
                        OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Заметка (необязательно)") })
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (title.isNotBlank()) {
                            val pv = (pValText.trim().toIntOrNull() ?: 1).coerceAtLeast(1)
                            val task = ReglamentTask(System.currentTimeMillis(), title.trim(), date.trim(), pv, pUnit, note.trim())
                            updateData(data.copy(tasks = listOf(task) + data.tasks))
                            showAddTask = false
                        }
                    }) { Text("Сохранить") }
                },
                dismissButton = { TextButton(onClick = { showAddTask = false }) { Text("Отмена") } }
            )
        }

        if (showBackupDialog) {
            var importText by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showBackupDialog = false },
                title = { Text("Перенос на другое устройство") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Reglament", ReglamentStorage.toJson(data)))
                            Toast.makeText(context, "Список скопирован в буфер", Toast.LENGTH_SHORT).show()
                        }) { Text("Скопировать всё в буфер обмена") }
                        OutlinedTextField(value = importText, onValueChange = { importText = it }, modifier = Modifier.fillMaxWidth().height(120.dp), label = { Text("Или вставьте текст с другого телефона") })
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        try {
                            updateData(ReglamentStorage.fromJson(importText))
                            showBackupDialog = false
                            Toast.makeText(context, "Данные загружены", Toast.LENGTH_SHORT).show()
                        } catch (_: Exception) {
                            Toast.makeText(context, "Неверный формат текста", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("Загрузить") }
                },
                dismissButton = { TextButton(onClick = { showBackupDialog = false }) { Text("Закрыть") } }
            )
        }
    }
}
