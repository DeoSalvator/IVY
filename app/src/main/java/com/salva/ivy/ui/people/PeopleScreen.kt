package com.salva.ivy.ui.people

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.salva.ivy.data.db.WatchedContactEntity
import com.salva.ivy.data.db.WorkAlertEntity.Status
import com.salva.ivy.ui.components.*
import com.salva.ivy.ui.main.MainViewModel
import com.salva.ivy.ui.theme.*
import androidx.compose.ui.unit.sp

private data class Picked(val name: String, val phones: List<String>, val lookupKey: String?)

private fun readContact(ctx: Context, uri: Uri): Picked? {
    val cr = ctx.contentResolver
    var name: String? = null; var id: String? = null; var lookup: String? = null
    cr.query(uri, arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.LOOKUP_KEY), null, null, null)?.use { c ->
        if (c.moveToFirst()) { id = c.getString(0); name = c.getString(1); lookup = c.getString(2) }
    }
    val cid = id ?: return null
    val cname = name ?: return null
    val phones = mutableListOf<String>()
    cr.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
        "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID}=?", arrayOf(cid), null)?.use { c ->
        while (c.moveToNext()) c.getString(0)?.let { phones += it }
    }
    return Picked(cname, phones, lookup)
}

@Composable
fun PeopleScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val contacts by vm.contacts.collectAsState()
    val offers by vm.offers.collectAsState()
    var manual by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<WatchedContactEntity?>(null) }
    var editing by remember { mutableStateOf<WatchedContactEntity?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) {
            val p = try { readContact(ctx, uri) } catch (_: SecurityException) { null }
            if (p == null) Toast.makeText(ctx, "Couldn't read that contact", Toast.LENGTH_SHORT).show()
            else { vm.addContact(p.name, p.phones, p.lookupKey); Toast.makeText(ctx, "Watching ${p.name}", Toast.LENGTH_SHORT).show() }
        }
    }
    val askContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) picker.launch(null) else manual = true
    }
    fun pick() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) picker.launch(null)
        else askContacts.launch(Manifest.permission.READ_CONTACTS)
    }

    LazyColumn(Modifier.fillMaxSize().background(FomoBg), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { WaveHeader("People", "Every text from them rings — even on silent.", glyph = "👥", height = 215.dp) }
        item {
            Column(Modifier.padding(horizontal = 18.dp)) {
                Row {
                    YellowButton("Add from contacts", Modifier.weight(1f), 54.dp) { pick() }
                    Spacer(Modifier.width(10.dp))
                    GhostButton("Type it", Modifier, 54.dp) { manual = true }
                }
                SectionHeader("Watching", "${contacts.size}")
            }
        }
        if (contacts.isEmpty()) item { Box(Modifier.padding(horizontal = 18.dp)) { EmptyState("No one yet", "Add Shawn and anyone else who books you. FoMo\\ matches their name or any of their numbers.", "👋") } }
        items(contacts, key = { it.id }) { c ->
            val mine = offers.filter { it.contactId == c.id }
            val taken = mine.count { it.status == Status.SCHEDULED || it.status == Status.REPLIED_YES }
            val missedN = mine.count { it.isMissed }
            val last = mine.maxOfOrNull { it.timestampMillis }
            Box(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(c.name, 50)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name, fontSize = 19.sp, fontWeight = FontWeight.Black)
                            Text(c.phoneList().joinToString(" · ") { fmtPhone(it) }.ifBlank { "Matched by name" }, color = FomoMuted, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(ruleSummary(c), color = FomoYellow, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    Row {
                        MiniStat("${mine.size}", "offers", Modifier.weight(1f))
                        MiniStat("$taken", "taken", Modifier.weight(1f))
                        MiniStat("$missedN", "missed", Modifier.weight(1f))
                        MiniStat(last?.let { ago(it) } ?: "—", "last", Modifier.weight(1.3f))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row {
                        TextButton(onClick = { editing = c }) { Text("Alert rules", color = FomoYellow, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { removing = c }) { Text("Remove", color = FomoMuted) }
                    }
                }
            }
        }
    }

    editing?.let { c -> RulesDialog(c, onDismiss = { editing = null }) { vm.updateContact(it); editing = null } }

    if (manual) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { manual = false }, containerColor = FomoCardHi,
            title = { Text("Watch someone") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text("Name as it shows in Messages") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(phone, { phone = it }, label = { Text("Phone number (optional)") }, singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(enabled = name.trim().length >= 2, onClick = { vm.addContact(name, listOf(phone), null); manual = false }) { Text("Watch") } },
            dismissButton = { TextButton(onClick = { manual = false }) { Text("Cancel") } }
        )
    }
    removing?.let { c ->
        AlertDialog(
            onDismissRequest = { removing = null }, containerColor = FomoCardHi,
            title = { Text("Stop watching ${c.name}?") },
            text = { Text("Their texts will no longer ring. Past shifts stay in your history.") },
            confirmButton = { TextButton(onClick = { vm.removeContact(c.id); removing = null }) { Text("Stop watching", color = IvyWorkRed) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Keep") } }
        )
    }
}

@Composable
private fun MiniStat(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleLarge)
        Text(label, color = FomoMuted, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun fmtPhone(d: String): String = if (d.length == 10) "(${d.take(3)}) ${d.substring(3, 6)}-${d.takeLast(4)}" else d

private val PRIORITIES = listOf("Urgent" to "Rings until you answer", "Normal" to "Rings a few times", "Quiet" to "One heads-up")
private val SOUNDS = listOf("Alarm", "Ringtone", "Notification", "Voice only")

private fun ruleSummary(c: WatchedContactEntity): String =
    listOf(PRIORITIES[c.priority.coerceIn(0, 2)].first, SOUNDS[c.sound.coerceIn(0, 3)], "${c.volume}% volume", c.rate?.let { "$" + it.toString().removeSuffix(".0") + "/h" }).filterNotNull().joinToString(" · ")

@Composable
private fun RulesDialog(c: WatchedContactEntity, onDismiss: () -> Unit, onSave: (WatchedContactEntity) -> Unit) {
    var priority by remember { mutableIntStateOf(c.priority) }
    var sound by remember { mutableIntStateOf(c.sound) }
    var volume by remember { mutableFloatStateOf(c.volume / 100f) }
    var rate by remember { mutableStateOf(c.rate?.toString()?.removeSuffix(".0") ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = FomoCardHi,
        title = { Text("Alerts for ${c.name.substringBefore(' ')}", fontWeight = FontWeight.Black) },
        text = {
            Column {
                Text("PRIORITY", color = FomoMuted, fontSize = 12.sp, fontWeight = FontWeight.Black)
                PRIORITIES.forEachIndexed { i, (t, sub) ->
                    Row(Modifier.fillMaxWidth().clickable { priority = i }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(priority == i, { priority = i }, colors = RadioButtonDefaults.colors(selectedColor = FomoYellow))
                        Column { Text(t, fontWeight = FontWeight.Bold); Text(sub, color = FomoMuted, fontSize = 12.sp) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("SOUND", color = FomoMuted, fontSize = 12.sp, fontWeight = FontWeight.Black)
                Row(Modifier.fillMaxWidth()) {
                    SOUNDS.forEachIndexed { i, t ->
                        val sel = sound == i
                        Text(t, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sel) OnYellow else IvyPaper, maxLines = 1,
                            modifier = Modifier.padding(end = 6.dp, top = 6.dp).clip(RoundedCornerShape(50)).background(if (sel) FomoYellow else FomoCard).clickable { sound = i }.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("VOLUME ${(volume * 100).toInt()}%", color = FomoMuted, fontSize = 12.sp, fontWeight = FontWeight.Black)
                Slider(volume, { volume = it }, colors = SliderDefaults.colors(thumbColor = FomoYellow, activeTrackColor = FomoYellow))
                OutlinedTextField(rate, { v -> rate = v.filter { it.isDigit() || it == '.' }.take(7) }, label = { Text("Usual hourly rate ($)") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(c.copy(priority = priority, sound = sound, volume = (volume * 100).toInt(), rate = rate.toDoubleOrNull())) }) { Text("Save", color = FomoYellow, fontWeight = FontWeight.Black) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = FomoMuted) } }
    )
}
