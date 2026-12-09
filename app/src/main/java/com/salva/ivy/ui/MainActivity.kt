package com.salva.ivy.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings as SettingsIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import com.salva.ivy.ui.settings.HealthScreen
import com.salva.ivy.ui.shifts.ShiftDetailScreen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.salva.ivy.IvyApplication
import com.salva.ivy.fomo.MessagesListener
import com.salva.ivy.ui.home.HomeScreen
import com.salva.ivy.ui.main.MainViewModel
import com.salva.ivy.ui.main.MainViewModelFactory
import com.salva.ivy.ui.people.PeopleScreen
import com.salva.ivy.ui.settings.SettingsScreen
import com.salva.ivy.ui.settings.SettingsViewModel
import com.salva.ivy.ui.settings.SettingsViewModelFactory
import com.salva.ivy.ui.shifts.ShiftsScreen
import com.salva.ivy.ui.theme.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class Tab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    HOME("Home", androidx.compose.material.icons.Icons.Default.Home), SHIFTS("Shifts", androidx.compose.material.icons.Icons.Default.DateRange),
    PEOPLE("People", androidx.compose.material.icons.Icons.Default.Person), SETTINGS("Settings", androidx.compose.material.icons.Icons.Default.SettingsIcon)
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as IvyApplication

        setContent {
            IvyTheme {
                val vm: MainViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = MainViewModelFactory(app))
                val settingsVm: SettingsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = SettingsViewModelFactory(app.settingsRepository))
                var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
                var askListener by remember { mutableStateOf(false) }
                var showHealth by rememberSaveable { mutableStateOf(false) }
                var openShift by rememberSaveable { mutableStateOf(intent.getLongExtra(EXTRA_OPEN_ALERT_ID, -1L).takeIf { it >= 0 }) }

                // First launch: straight into the app; Android's own permission prompts appear on top, then one
                // explanation for chat access (a system setting, so it can't be a prompt).
                val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    if (!MessagesListener.isEnabled(this@MainActivity)) askListener = true
                }
                LaunchedEffect(Unit) {
                    val s = app.settingsRepository.settingsFlow.first()
                    if (!s.onboardingComplete) {
                        app.settingsRepository.setOnboardingComplete(true)
                        val want = buildList {
                            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                            add(Manifest.permission.RECEIVE_SMS); add(Manifest.permission.READ_SMS)
                            add(Manifest.permission.READ_CONTACTS)
                            add(Manifest.permission.READ_CALENDAR); add(Manifest.permission.WRITE_CALENDAR)
                        }.filter { ContextCompat.checkSelfPermission(this@MainActivity, it) != PackageManager.PERMISSION_GRANTED }
                        if (want.isNotEmpty()) perms.launch(want.toTypedArray()) else if (!MessagesListener.isEnabled(this@MainActivity)) askListener = true
                    }
                }

                Scaffold(
                    containerColor = FomoBg,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        if (!showHealth && openShift == null) Row(
                            Modifier.fillMaxWidth().background(FomoBg).navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(26.dp)).background(FomoCard)
                                .border(1.dp, FomoLine, androidx.compose.foundation.shape.RoundedCornerShape(26.dp)).padding(6.dp)
                        ) {
                            Tab.entries.forEach { t ->
                                val sel = tab == t
                                Column(
                                    Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)).background(if (sel) FomoYellow else FomoCard)
                                        .clickable { tab = t }.padding(vertical = 9.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(t.icon, t.label, tint = if (sel) OnYellow else IvyPaper, modifier = Modifier.size(24.dp))
                                    Text(t.label, fontSize = 13.sp, fontWeight = if (sel) FontWeight.Black else FontWeight.Medium, color = if (sel) OnYellow else IvyPaper)
                                }
                            }
                        }
                    }
                ) { pad ->
                    Box(Modifier.padding(pad)) {
                        val shiftId = openShift
                        when {
                            showHealth -> { BackHandler { showHealth = false }; HealthScreen(vm) { showHealth = false } }
                            shiftId != null -> { BackHandler { openShift = null }; ShiftDetailScreen(vm, shiftId) { openShift = null } }
                            else -> when (tab) {
                                Tab.HOME -> HomeScreen(vm, onOpenShifts = { tab = Tab.SHIFTS }, onOpenPeople = { tab = Tab.PEOPLE }, onOpenHealth = { showHealth = true }, onOpenShift = { openShift = it })
                                Tab.SHIFTS -> ShiftsScreen(vm) { openShift = it }
                                Tab.PEOPLE -> PeopleScreen(vm)
                                Tab.SETTINGS -> SettingsScreen(settingsVm, vm) { showHealth = true }
                            }
                        }
                    }
                }

                if (askListener) AlertDialog(
                    onDismissRequest = { askListener = false }, containerColor = FomoCardHi,
                    title = { Text("One more: chat access", fontWeight = FontWeight.Black) },
                    text = { Text("Shawn's texts are RCS chats. FoMo\\ reads them from Messages' notifications and answers inside the same chat. On the next screen, switch FoMo\\ on.\n\nIf Android says it's restricted: Settings → Apps → FoMo\\ → ⋮ → Allow restricted settings, then try again.") },
                    confirmButton = { TextButton(onClick = {
                        askListener = false
                        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }) { Text("Open", color = FomoYellow, fontWeight = FontWeight.Black) } },
                    dismissButton = { TextButton(onClick = { askListener = false }) { Text("Later") } }
                )
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_ALERT_ID = "extra_open_alert_id"
    }
}

