package com.donotforgetme.app

import android.Manifest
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import java.util.Locale

data class MedicineItem(
    val id: Int,
    val name: String,
    val dosage: String,
    val time: String,
    val note: String,
    val ledColor: Color,
    val takenToday: Boolean = false
)

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            MaterialTheme {
                DoNotForgetMeApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoNotForgetMeApp() {
    val context = LocalContext.current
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
        mutableStateListOf(
            MedicineItem(1, "Metformin", "500 mg", "08:00 AM", "After breakfast", Color(0xFF16A34A)),
            MedicineItem(2, "Amlodipine", "5 mg", "01:30 PM", "After lunch", Color(0xFF2563EB)),
            MedicineItem(3, "Atorvastatin", "10 mg", "09:00 PM", "Before sleep", Color(0xFFD97706))
        )
    }

    var simpleMode by rememberSaveable { mutableStateOf(false) }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var activeAlarmMedId by rememberSaveable { mutableStateOf<Int?>(null) }
    var selectedMedId by rememberSaveable { mutableStateOf<Int?>(1) }
    var missedDoseAlerts by rememberSaveable { mutableStateOf(0) }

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
                            text = "Taken $takenCount/${medicines.size} today • Alerts: $missedDoseAlerts",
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
                            onCheckedChange = { simpleMode = it }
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
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isTabletOrWide = maxWidth >= 600.dp

            if (isTabletOrWide) {
                Row(modifier = Modifier.fillMaxSize()) {
                    MedicineListPane(
                        medicines = medicines,
                        simpleMode = simpleMode,
                        onSelect = { selectedMedId = it.id },
                        onTriggerAlarm = {
                            activeAlarmMedId = it.id
                            speakReminder("Reminder: Take ${it.dosage} of ${it.name}, ${it.note}")
                        },
                        onToggleTaken = { id ->
                            val idx = medicines.indexOfFirst { it.id == id }
                            if (idx >= 0) {
                                medicines[idx] = medicines[idx].copy(takenToday = !medicines[idx].takenToday)
                            }
                        },
                        modifier = Modifier
                            .weight(0.55f)
                            .fillMaxHeight()
                    )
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
                        modifier = Modifier
                            .weight(0.45f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    )
                }
            } else {
                MedicineListPane(
                    medicines = medicines,
                    simpleMode = simpleMode,
                    onSelect = { selectedMedId = it.id },
                    onTriggerAlarm = {
                        activeAlarmMedId = it.id
                        speakReminder("Reminder: Take ${it.dosage} of ${it.name}, ${it.note}")
                    },
                    onToggleTaken = { id ->
                        val idx = medicines.indexOfFirst { it.id == id }
                        if (idx >= 0) {
                            medicines[idx] = medicines[idx].copy(takenToday = !medicines[idx].takenToday)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    if (showAddDialog) {
        AddMedicineDialog(
            onDismiss = { showAddDialog = false },
            onSave = { name, dosage, time, note ->
                val nextId = (medicines.maxOfOrNull { it.id } ?: 0) + 1
                val newItem = MedicineItem(
                    id = nextId,
                    name = name.trim(),
                    dosage = dosage.trim().ifEmpty { "1 dose" },
                    time = time.trim().ifEmpty { "08:00 AM" },
                    note = note.trim().ifEmpty { "As prescribed" },
                    ledColor = Color(0xFF0D9488)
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
