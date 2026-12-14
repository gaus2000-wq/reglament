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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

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
    var data by remember { mutableStateOf(ReglamentStorage.load(context)) }
    var showAddTask by remember { mutableStateOf(false) }
    var showAddVehicleItem by remember { mutableStateOf(false) }
    var showMileageDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var snoozeTarget by remember { mutableStateOf<ReglamentTask?>(null) }
    var pendingVoice by remember { mutableStateOf<((String) -> Unit)?>(null) }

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
