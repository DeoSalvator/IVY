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
import androidx.compose.foundation.layout.*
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

private enum class Tab(val label: String, val glyph: String) { HOME("Home", "◉"), SHIFTS("Shifts", "▦"), PEOPLE("People", "☺"), SETTINGS("Settings", "⚙") }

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
                    topBar = {
                        if (tab == Tab.HOME) Row(Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp)) {
                            Text("FOMO", fontWeight = FontWeight.Black, fontSize = 30.sp, letterSpacing = (-0.5).sp)
                            Text(".", fontWeight = FontWeight.Black, fontSize = 30.sp, color = IvyWorkRed)
                        } else Spacer(Modifier.statusBarsPadding())
                    },
                    bottomBar = {
                        NavigationBar(containerColor = FomoCard, tonalElevation = 0.dp) {
                            Tab.entries.forEach { t ->
                                NavigationBarItem(
                                    selected = tab == t, onClick = { tab = t },
                                    icon = { Text(t.glyph, fontSize = 20.sp) },
                                    label = { Text(t.label, fontWeight = if (tab == t) FontWeight.Bold else FontWeight.Normal) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = IvyWorkRed, selectedTextColor = IvyPaper, indicatorColor = IvyWorkRed.copy(alpha = 0.16f),
                                        unselectedIconColor = FomoMuted, unselectedTextColor = FomoMuted
                                    )
                                )
                            }
                        }
                    }
                ) { pad ->
                    Box(Modifier.padding(pad)) {
                        when (tab) {
                            Tab.HOME -> HomeScreen(vm, onOpenShifts = { tab = Tab.SHIFTS }, onOpenPeople = { tab = Tab.PEOPLE })
                            Tab.SHIFTS -> ShiftsScreen(vm)
                            Tab.PEOPLE -> PeopleScreen(vm)
                            Tab.SETTINGS -> SettingsScreen(settingsVm, vm)
                        }
                    }
                }

                if (askListener) AlertDialog(
                    onDismissRequest = { askListener = false }, containerColor = FomoCardHi,
                    title = { Text("One more: chat access", fontWeight = FontWeight.Bold) },
                    text = { Text("Shawn's texts are RCS chats. FOMO reads them from Messages' notifications and answers inside the same chat. On the next screen, switch FOMO on.\n\nIf Android says it's restricted: Settings → Apps → FOMO → ⋮ → Allow restricted settings, then try again.") },
                    confirmButton = { TextButton(onClick = {
                        askListener = false
                        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }) { Text("Open", color = IvyWorkRed) } },
                    dismissButton = { TextButton(onClick = { askListener = false }) { Text("Later") } }
                )
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_ALERT_ID = "extra_open_alert_id"
    }
}

