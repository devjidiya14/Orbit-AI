package com.orbitai.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class AutomationProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val packageName: String,
    val notes: String = ""
)

private object ProfileStore {
    private const val PREFS = "orbit_ai_profiles"
    private const val PROFILES = "profiles"
    private const val SELECTED = "selected_profile"
    private const val ACTIVE = "active_profile"

    fun load(context: Context): List<AutomationProfile> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(PROFILES, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    add(
                        AutomationProfile(
                            id = item.optString("id", UUID.randomUUID().toString()),
                            name = item.optString("name", "App profile"),
                            packageName = item.optString("packageName", ""),
                            notes = item.optString("notes", "")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(context: Context, profiles: List<AutomationProfile>) {
        val array = JSONArray()
        profiles.forEach { profile ->
            array.put(
                JSONObject()
                    .put("id", profile.id)
                    .put("name", profile.name)
                    .put("packageName", profile.packageName)
                    .put("notes", profile.notes)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(PROFILES, array.toString()).apply()
    }

    fun selected(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(SELECTED, "") ?: ""

    fun setSelected(context: Context, id: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(SELECTED, id).apply()
    }

    fun active(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(ACTIVE, "") ?: ""

    fun setActive(context: Context, id: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(ACTIVE, id).apply()
    }

    fun lastPackage(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("last_foreground_package", "") ?: ""
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { OrbitProfilesApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OrbitProfilesApp() {
    val context = LocalContext.current
    val profiles = remember {
        mutableStateListOf<AutomationProfile>().apply {
            addAll(ProfileStore.load(context))
        }
    }
    var selectedId by remember { mutableStateOf(ProfileStore.selected(context)) }
    var activeId by remember { mutableStateOf(ProfileStore.active(context)) }
    var tab by remember { mutableStateOf("Home") }
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AutomationProfile?>(null) }
    var accessibilityEnabled by remember { mutableStateOf(isOrbitAccessibilityEnabled(context)) }
    var foregroundPackage by remember { mutableStateOf(ProfileStore.lastPackage(context)) }

    val selectedProfile = profiles.firstOrNull { it.id == selectedId }
    val activeProfile = profiles.firstOrNull { it.id == activeId }

    val colors = lightColorScheme(
        primary = Color(0xFF102D23),
        onPrimary = Color.White,
        secondary = Color(0xFFC8E94B),
        onSecondary = Color(0xFF102D23),
        background = Color(0xFFF4F5ED),
        surface = Color.White,
        onSurface = Color(0xFF14271F),
        onBackground = Color(0xFF14271F)
    )

    MaterialTheme(colorScheme = colors) {
        Scaffold(
            containerColor = colors.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Orbit AI", fontWeight = FontWeight.Bold)
                            Text("App automation profiles", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF102D23)) {
                    listOf("Home", "Automations", "Start", "Me").forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = {
                                Text(
                                    item.take(1),
                                    color = if (tab == item) Color(0xFFC8E94B) else Color.White
                                )
                            },
                            label = { Text(item, color = Color.White) }
                        )
                    }
                }
            }
        ) { padding ->
            when (tab) {
                "Home" -> HomeScreen(
                    modifier = Modifier.padding(padding),
                    selected = selectedProfile,
                    active = activeProfile,
                    totalProfiles = profiles.size,
                    accessibilityEnabled = accessibilityEnabled,
                    onProfiles = { tab = "Automations" },
                    onStart = {
                        val profile = selectedProfile
                        if (profile == null) {
                            toast(context, "पहले एक profile चुनें")
                        } else {
                            launchProfile(context, profile) {
                                activeId = profile.id
                                ProfileStore.setActive(context, profile.id)
                            }
                        }
                    },
                    onStop = {
                        activeId = ""
                        ProfileStore.setActive(context, "")
                        toast(context, "Profile stopped")
                    }
                )

                "Automations" -> ProfilesScreen(
                    modifier = Modifier.padding(padding),
                    profiles = profiles,
                    selectedId = selectedId,
                    activeId = activeId,
                    onAdd = { editing = null; editorOpen = true },
                    onSelect = { profile ->
                        selectedId = profile.id
                        ProfileStore.setSelected(context, profile.id)
                    },
                    onEdit = { profile -> editing = profile; editorOpen = true },
                    onDelete = { profile ->
                        profiles.remove(profile)
                        ProfileStore.save(context, profiles)
                        if (selectedId == profile.id) {
                            selectedId = ""
                            ProfileStore.setSelected(context, "")
                        }
                        if (activeId == profile.id) {
                            activeId = ""
                            ProfileStore.setActive(context, "")
                        }
                    }
                )

                "Start" -> StartScreen(
                    modifier = Modifier.padding(padding),
                    profile = selectedProfile,
                    active = selectedProfile?.id == activeId,
                    onStart = {
                        selectedProfile?.let { profile ->
                            launchProfile(context, profile) {
                                activeId = profile.id
                                ProfileStore.setActive(context, profile.id)
                            }
                        } ?: toast(context, "पहले एक profile चुनें")
                    },
                    onStop = {
                        activeId = ""
                        ProfileStore.setActive(context, "")
                        toast(context, "Profile stopped")
                    }
                )

                else -> SettingsScreen(
                    modifier = Modifier.padding(padding),
                    enabled = accessibilityEnabled,
                    lastPackage = foregroundPackage,
                    onOpenSettings = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onRefresh = {
                        accessibilityEnabled = isOrbitAccessibilityEnabled(context)
                        foregroundPackage = ProfileStore.lastPackage(context)
                    }
                )
            }
        }

        if (editorOpen) {
            ProfileEditorDialog(
                existing = editing,
                onDismiss = { editorOpen = false },
                onSave = { name, packageName, notes ->
                    val old = editing
                    if (old == null) {
                        profiles.add(
                            AutomationProfile(name = name, packageName = packageName, notes = notes)
                        )
                    } else {
                        val index = profiles.indexOfFirst { it.id == old.id }
                        if (index >= 0) {
                            profiles[index] = old.copy(
                                name = name,
                                packageName = packageName,
                                notes = notes
                            )
                        }
                    }
                    ProfileStore.save(context, profiles)
                    if (selectedId.isBlank() && profiles.isNotEmpty()) {
                        selectedId = profiles.first().id
                        ProfileStore.setSelected(context, selectedId)
                    }
                    editorOpen = false
                }
            )
        }
    }
}

private fun launchProfile(
    context: Context,
    profile: AutomationProfile,
    onLaunched: () -> Unit
) {
    if (profile.packageName.isBlank()) {
        toast(context, "Profile में Android package name जोड़ें")
        return
    }
    val launchIntent = context.packageManager.getLaunchIntentForPackage(profile.packageName)
    if (launchIntent == null) {
        toast(context, "App नहीं मिला। Package name और installation जाँचें।")
        return
    }
    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(launchIntent)
    onLaunched()
    toast(context, profile.name + " opened")
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}

@Composable
private fun HomeScreen(
    modifier: Modifier,
    selected: AutomationProfile?,
    active: AutomationProfile?,
    totalProfiles: Int,
    accessibilityEnabled: Boolean,
    onProfiles: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Namaste, Dev", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Your personal automation workspace")
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF174A35))) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ORBIT AI", color = Color(0xFFC8E94B), style = MaterialTheme.typography.labelMedium)
                    Text("Automate apps with separate profiles", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                    Text("Keep settings independent for every app.", color = Color.White)
                    Button(
                        onClick = onProfiles,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC8E94B))
                    ) { Text("Manage profiles", color = Color(0xFF102D23)) }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Selected automation", style = MaterialTheme.typography.titleMedium)
                    Text(selected?.name ?: "No profile selected", style = MaterialTheme.typography.headlineSmall)
                    Text(selected?.packageName ?: "Create a profile and enter its Android package name.")
                    Text(totalProfiles.toString() + " profiles saved on this device")
                    OutlinedButton(onClick = onProfiles, modifier = Modifier.fillMaxWidth()) {
                        Text("View profiles")
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Controller", style = MaterialTheme.typography.titleMedium)
                    Text(if (active != null) "Active profile: " + active.name else "Status: Stopped")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onStart, modifier = Modifier.weight(1f)) { Text("Start") }
                        OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) { Text("Stop") }
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp)) {
                    Text("Phone setup", style = MaterialTheme.typography.titleMedium)
                    Text(if (accessibilityEnabled) "Accessibility: Enabled" else "Accessibility: Setup needed")
                    Text("Wallet and payment features are not part of Orbit AI.")
                }
            }
        }
    }
}

@Composable
private fun ProfilesScreen(
    modifier: Modifier,
    profiles: List<AutomationProfile>,
    selectedId: String,
    activeId: String,
    onAdd: () -> Unit,
    onSelect: (AutomationProfile) -> Unit,
    onEdit: (AutomationProfile) -> Unit,
    onDelete: (AutomationProfile) -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Automations", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Pick a profile. Each app keeps its own settings.")
                }
                Button(onClick = onAdd) { Text("+ Add") }
            }
        }
        if (profiles.isEmpty()) {
            item {
                Card {
                    Column(Modifier.padding(20.dp)) {
                        Text("No profiles yet", style = MaterialTheme.typography.titleLarge)
                        Text("Add a profile for each app you want to manage.")
                    }
                }
            }
        }
        items(profiles, key = { it.id }) { profile ->
            Card(
                border = if (profile.id == selectedId) BorderStroke(2.dp, Color(0xFF174A35)) else null
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(profile.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                profile.id == activeId -> "ACTIVE"
                                profile.id == selectedId -> "SELECTED"
                                else -> "PROFILE"
                            },
                            color = Color(0xFF47752E),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Text(profile.packageName.ifBlank { "Package name not set" })
                    if (profile.notes.isNotBlank()) Text(profile.notes)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { onSelect(profile) }, modifier = Modifier.weight(1f)) {
                            Text(if (profile.id == selectedId) "Selected" else "Select")
                        }
                        OutlinedButton(onClick = { onEdit(profile) }) { Text("Edit") }
                        TextButton(onClick = { onDelete(profile) }) { Text("Delete") }
                    }
                }
            }
        }
    }
}

@Composable
private fun StartScreen(
    modifier: Modifier,
    profile: AutomationProfile?,
    active: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    Column(
        modifier = modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Start automation", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Card {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(profile?.name ?: "No profile selected", style = MaterialTheme.typography.titleLarge)
                Text(profile?.packageName ?: "Choose a profile in Automations.")
                Text(if (active) "Status: App launched / profile active" else "Status: Stopped")
                Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("Open selected app") }
                OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text("Stop profile") }
            }
        }
        Text(
            "इस build में Start चुना हुआ app खोलता है। Accessibility event monitoring permission मिलने पर अलग से काम करेगी। Automated tap/swipe sequences अगले module में जोड़े जाएँगे।"
        )
    }
}

@Composable
private fun SettingsScreen(
    modifier: Modifier,
    enabled: Boolean,
    lastPackage: String,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit
) {
    Column(
        modifier = modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Me & Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Accessibility service", style = MaterialTheme.typography.titleMedium)
                Text(if (enabled) "Enabled" else "Not enabled")
                Button(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                    Text("Open Accessibility Settings")
                }
                OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                    Text("Refresh status")
                }
            }
        }
        Card {
            Column(Modifier.padding(16.dp)) {
                Text("Last detected foreground app")
                Text(lastPackage.ifBlank { "No event recorded yet" })
            }
        }
        Text("Orbit AI • Profiles stored on this phone • No wallet • No payment system")
    }
}

@Composable
private fun ProfileEditorDialog(
    existing: AutomationProfile?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by remember(existing) { mutableStateOf(existing?.name ?: "") }
    var packageName by remember(existing) { mutableStateOf(existing?.packageName ?: "") }
    var notes by remember(existing) { mutableStateOf(existing?.notes ?: "") }
    val packageValid = packageName.matches(
        Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Create app profile" else "Edit app profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Profile name") }, singleLine = true)
                OutlinedTextField(
                    value = packageName,
                    onValueChange = { packageName = it.trim() },
                    label = { Text("Android package name") },
                    placeholder = { Text("com.example.app") },
                    singleLine = true
                )
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") })
            }
        },
        confirmButton = {
            Button(enabled = name.isNotBlank() && packageValid, onClick = {
                onSave(name.trim(), packageName.trim(), notes.trim())
            }) { Text("Save profile") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun isOrbitAccessibilityEnabled(context: Context): Boolean {
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val expected = android.content.ComponentName(
        context,
        OrbitAccessibilityService::class.java
    ).flattenToString()
    return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
}
