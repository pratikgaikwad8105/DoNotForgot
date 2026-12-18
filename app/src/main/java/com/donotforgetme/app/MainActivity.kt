package com.donotforgetme.app

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class MedicineItem(
    val id: Int,
    val name: String,
    val dosage: String,
    val hour: Int,
    val minute: Int,
    val note: String,
    val colorHex: Long,
    val takenToday: Boolean = false
) {
    val formattedTime: String
        get() {
            val amPm = if (hour >= 12) "PM" else "AM"
            val h12 = when {
                hour == 0 -> 12
                hour > 12 -> hour - 12
                else -> hour
            }
            return String.format(Locale.getDefault(), "%02d:%02d %s", h12, minute, amPm)
        }
}

private const val PREFS_NAME = "do_not_forget_me_prefs"
private const val KEY_MEDS = "medicines_json"
private const val KEY_SIMPLE_MODE = "simple_mode"

fun saveMedicines(context: Context, list: List<MedicineItem>) {
    val arr = JSONArray()
    list.forEach { m ->
        val obj = JSONObject().apply {
            put("id", m.id)
            put("name", m.name)
            put("dosage", m.dosage)
            put("hour", m.hour)
            put("minute", m.minute)
            put("note", m.note)
            put("colorHex", m.colorHex)
            put("takenToday", m.takenToday)
        }
        arr.put(obj)
    }
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_MEDS, arr.toString())
        .apply()
}

fun loadMedicines(context: Context): List<MedicineItem> {
    val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_MEDS, null) ?: return emptyList()
    return try {
        val arr = JSONArray(raw)
        val out = mutableListOf<MedicineItem>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                MedicineItem(
                    id = o.getInt("id"),
                    name = o.getString("name"),
                    dosage = o.optString("dosage", "1 dose"),
                    hour = o.optInt("hour", 8),
                    minute = o.optInt("minute", 0),
                    note = o.optString("note", "As prescribed"),
                    colorHex = o.optLong("colorHex", 0xFF0D9488),
                    takenToday = o.optBoolean("takenToday", false)
                )
            )
        }
        out
    } catch (_: Exception) {
        emptyList()
    }
}

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ensureChannel(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val initialAlarmMedId = intent?.getIntExtra("alarm_med_id", -1)?.takeIf { it != -1 }

        setContent {
            MaterialTheme {
                DoNotForgetMeApp(initialAlarmMedId = initialAlarmMedId)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoNotForgetMeApp(initialAlarmMedId: Int?) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale.getDefault()
                ttsReady = true
            }
        }
        engine
    }

    DisposableEffect(tts) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    fun speakReminder(text: String) {
        if (ttsReady) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dose_reminder")
        }
    }

    val medicines = remember {
        mutableStateListOf<MedicineItem>().apply {
            addAll(loadMedicines(context))
        }
    }

    fun persist() {
        saveMedicines(context, medicines)
    }

    var simpleMode by rememberSaveable {
        mutableStateOf(prefs.getBoolean(KEY_SIMPLE_MODE, false))
    }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var activeAlarmMedId by rememberSaveable { mutableStateOf(initialAlarmMedId) }
    var selectedMedId by rememberSaveable { mutableStateOf(medicines.firstOrNull()?.id) }

    val takenCount = medicines.count { it.takenToday }
    val activeAlarmMed = medicines.find { it.id == activeAlarmMedId }
    val selectedMed = medicines.find { it.id == selectedMedId } ?: medicines.firstOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Do Not Forget Me",
                            fontWeight = FontWeight.Bold,
                            fontSize = if (simpleMode) 22.sp else 19.sp
                        )
                        Text(
                            text = if (medicines.isEmpty()) "No alarms added yet" else "Taken $takenCount/${medicines.size} today",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Text("Simple", fontSize = 13.sp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Switch(
                            checked = simpleMode,
                            onCheckedChange = {
                                simpleMode = it
                                prefs.edit().putBoolean(KEY_SIMPLE_MODE, it).apply()
                            }
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Text("+", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
        }
    ) { innerPadding ->
        if (medicines.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "No medicines yet",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Tap the + button below to add your first daily reminder.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val isWide = maxWidth >= 600.dp

                val listContent: @Composable (Modifier) -> Unit = { mod ->
                    MedicineListPane(
                        medicines = medicines,
                        simpleMode = simpleMode,
                        onSelect = { selectedMedId = it.id },
                        onTriggerAlarm = {
                            activeAlarmMedId = it.id
                            speakReminder("Reminder: Take ${it.dosage} of ${it.name}. ${it.note}")
                        },
                        onToggleTaken = { id ->
                            val idx = medicines.indexOfFirst { it.id == id }
                            if (idx >= 0) {
                                medicines[idx] = medicines[idx].copy(takenToday = !medicines[idx].takenToday)
                                persist()
                            }
                        },
                        onDelete = { med ->
                            cancelDailyAlarm(context, med.id)
                            medicines.removeAll { it.id == med.id }
                            if (selectedMedId == med.id) selectedMedId = medicines.firstOrNull()?.id
                            persist()
                        },
                        modifier = mod
                    )
                }

                if (isWide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        listContent(Modifier.weight(0.55f).fillMaxHeight())
                        DetailPane(
                            medicine = selectedMed,
                            simpleMode = simpleMode,
                            onSpeak = { med ->
                                speakReminder("Time to take ${med.dosage} of ${med.name}. ${med.note}")
                            },
                            onRingNow = { med ->
                                activeAlarmMedId = med.id
                                speakReminder("Smart alarm: Take ${med.dosage} of ${med.name}")
                            },
                            onDelete = { med ->
                                cancelDailyAlarm(context, med.id)
                                medicines.removeAll { it.id == med.id }
                                selectedMedId = medicines.firstOrNull()?.id
                                persist()
                            },
                            modifier = Modifier
                                .weight(0.45f)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                        )
                    }
                } else {
                    listContent(Modifier.fillMaxSize())
                }
            }
        }
    }

    if (showAddDialog) {
        AddMedicineDialog(
            onDismiss = { showAddDialog = false },
            onSave = { name, dosage, hour, minute, note ->
                val palette = listOf(0xFF0D9488, 0xFF2563EB, 0xFF16A34A, 0xFFD97706, 0xFFE11D48)
                val nextId = (medicines.maxOfOrNull { it.id } ?: 0) + 1
                val newItem = MedicineItem(
                    id = nextId,
                    name = name.trim(),
                    dosage = dosage.trim().ifEmpty { "1 dose" },
                    hour = hour,
                    minute = minute,
                    note = note.trim().ifEmpty { "As prescribed" },
                    colorHex = palette[nextId % palette.size]
                )
                medicines.add(newItem)
                selectedMedId = newItem.id
                persist()
                scheduleDailyAlarm(
                    context,
                    newItem.id,
                    newItem.name,
                    newItem.dosage,
                    newItem.note,
                    newItem.hour,
                    newItem.minute
                )
                showAddDialog = false
            }
        )
    }

    if (activeAlarmMed != null) {
        AlertDialog(
            onDismissRequest = { },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .background(Color(activeAlarmMed.colorHex), CircleShape)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Smart Dose Alarm", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${activeAlarmMed.name} (${activeAlarmMed.dosage})",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("Scheduled: ${activeAlarmMed.formattedTime}")
                    Text("Instruction: ${activeAlarmMed.note}")
                }
            },
            confirmButton = {
                Button(onClick = {
                    val idx = medicines.indexOfFirst { it.id == activeAlarmMed.id }
                    if (idx >= 0) {
                        medicines[idx] = medicines[idx].copy(takenToday = true)
                        persist()
                    }
                    tts.stop()
                    activeAlarmMedId = null
                }) {
                    Text("Taken")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    tts.stop()
                    activeAlarmMedId = null
                }) {
                    Text("Dismiss")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MedicineListPane(
    medicines: List<MedicineItem>,
    simpleMode: Boolean,
    onSelect: (MedicineItem) -> Unit,
    onTriggerAlarm: (MedicineItem) -> Unit,
    onToggleTaken: (Int) -> Unit,
    onDelete: (MedicineItem) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(medicines, key = { it.id }) { med ->
            val dismissState = rememberSwipeToDismissBoxState(
                confirmValueChange = { value ->
                    if (value == SwipeToDismissBoxValue.EndToStart) {
                        onDelete(med)
                        true
                    } else {
                        false
                    }
                }
            )
            SwipeToDismissBox(
                state = dismissState,
                enableDismissFromStartToEnd = false,
                backgroundContent = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFFDC2626), RoundedCornerShape(16.dp))
                            .padding(end = 20.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            ) {
                Card(
                    onClick = { onSelect(med) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (med.takenToday) Color(0xFFDCFCE7) else MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .background(Color(med.colorHex), CircleShape)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = med.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (simpleMode) 22.sp else 18.sp
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = med.formattedTime,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${med.dosage} edColor = Color(0xFF0D9488)
                )
                medicines.add(newItem)
                selectedMedId = newItem.id
                showAddDialog = false
            }
        )
    }

    if (activeAlarmMed != null) {
        AlertDialog(
            onDismissRequest = { },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .background(activeAlarmMed.ledColor, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Smart Dose Alarm", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${activeAlarmMed.name} (${activeAlarmMed.dosage})",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("Scheduled: ${activeAlarmMed.time}")
                    Text("Instruction: ${activeAlarmMed.note}")
                }
            },
            confirmButton = {
                Button(onClick = {
                    val idx = medicines.indexOfFirst { it.id == activeAlarmMed.id }
                    if (idx >= 0) {
                        medicines[idx] = medicines[idx].copy(takenToday = true)
                    }
                    tts.stop()
                    activeAlarmMedId = null
                }) {
                    Text("Taken")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        missedDoseAlerts += 1
                        tts.stop()
                        activeAlarmMedId = null
                    }) {
                        Text("Missed Alert")
                    }
                    OutlinedButton(onClick = {
                        speakReminder("Snoozed. Please take ${activeAlarmMed.name} soon.")
                        activeAlarmMedId = null
                    }) {
                        Text("Snooze")
                    }
                }
            }
        )
    }
}

@Composable
private fun MedicineListPane(
    medicines: List<MedicineItem>,
    simpleMode: Boolean,
    onSelect: (MedicineItem) -> Unit,
    onTriggerAlarm: (MedicineItem) -> Unit,
    onToggleTaken: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(medicines, key = { it.id }) { med ->
            Card(
                onClick = { onSelect(med) },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (med.takenToday) {
                        Color(0xFFDCFCE7)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .background(med.ledColor, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = med.name,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (simpleMode) 22.sp else 18.sp
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = med.time,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${med.dosage} • ${med.note}",
                        fontSize = if (simpleMode) 17.sp else 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { onToggleTaken(med.id) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (med.takenToday) "Taken ✓" else "Mark Taken")
                        }
                        OutlinedButton(
                            onClick = { onTriggerAlarm(med) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Voice Alarm")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailPane(
    medicine: MedicineItem?,
    simpleMode: Boolean,
    onSpeak: (MedicineItem) -> Unit,
    onRingNow: (MedicineItem) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Medicine Details", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        if (medicine == null) {
            Text("Select a medicine to inspect instructions.")
            return
        }
        Text(
            text = medicine.name,
            fontSize = if (simpleMode) 28.sp else 24.sp,
            fontWeight = FontWeight.Bold
        )
        Text("Dosage: ${medicine.dosage}", fontSize = 16.sp)
        Text("Time: ${medicine.time}", fontSize = 16.sp)
        Text("Guidance: ${medicine.note}", fontSize = 16.sp)
        Text(
            text = "Status: ${if (medicine.takenToday) "Confirmed Taken" else "Pending Confirmation"}",
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = { onSpeak(medicine) }, modifier = Modifier.fillMaxWidth()) {
            Text("Speak Voice Reminder")
        }
        OutlinedButton(onClick = { onRingNow(medicine) }, modifier = Modifier.fillMaxWidth()) {
            Text("Test Full-Screen Alarm")
        }
    }
}

@Composable
private fun AddMedicineDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var dosage by rememberSaveable { mutableStateOf("") }
    var time by rememberSaveable { mutableStateOf("08:00 AM") }
    var note by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Medicine") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Medicine Name") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = dosage,
                    onValueChange = { dosage = it },
                    label = { Text("Dosage (e.g. 1 tablet)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = time,
                    onValueChange = { time = it },
                    label = { Text("Time (e.g. 08:00 AM)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Instruction") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(name, dosage, time, note)
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
