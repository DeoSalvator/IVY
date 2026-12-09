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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

    LazyColumn(Modifier.fillMaxSize().background(FomoBg), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
        item {
            Text("People", style = MaterialTheme.typography.headlineLarge)
            Text("Every text from these people rings, even on silent. Replies go back into their own chat.", color = FomoMuted, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            Row {
                Button(onClick = { pick() }, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = IvyWorkRed)) { Text("ADD FROM CONTACTS", fontWeight = FontWeight.Black) }
                Spacer(Modifier.width(10.dp))
                OutlinedButton(onClick = { manual = true }, modifier = Modifier.height(52.dp), shape = RoundedCornerShape(14.dp)) { Text("Type it", color = IvyPaper) }
            }
            SectionHeader("Watching", "${contacts.size}")
        }
        if (contacts.isEmpty()) item { EmptyState("No one yet", "Add Shawn (and anyone else who books you). FOMO matches their name or any of their numbers.") }
        items(contacts, key = { it.id }) { c ->
            val mine = offers.filter { it.contactId == c.id }
            val taken = mine.count { it.status == Status.SCHEDULED || it.status == Status.REPLIED_YES }
            val last = mine.maxOfOrNull { it.timestampMillis }
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.name, 48)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(c.phoneList().joinToString(" · ") { fmtPhone(it) }.ifBlank { "Matched by name" }, color = FomoMuted, style = MaterialTheme.typography.bodyMedium)
                    }
                    TextButton(onClick = { removing = c }) { Text("Remove", color = FomoMuted) }
                }
                Spacer(Modifier.height(14.dp))
                Row {
                    MiniStat("${mine.size}", "offers", Modifier.weight(1f))
                    MiniStat("$taken", "taken", Modifier.weight(1f))
                    MiniStat(last?.let { ago(it) } ?: "—", "last offer", Modifier.weight(1.4f))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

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
