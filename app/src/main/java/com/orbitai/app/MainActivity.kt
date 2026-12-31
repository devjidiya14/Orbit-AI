package com.orbitai.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ProfileAction(
    val id: String = UUID.randomUUID().toString(),
    val type: String,
    val x: Int = 0,
    val y: Int = 0,
    val endX: Int = 0,
    val endY: Int = 0,
    val durationMs: Long = 120L
)

data class AutomationProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val packageName: String,
    val notes: String = "",
    val actions: List<ProfileAction> = emptyList()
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
                    val actionArray = item.optJSONArray("actions") ?: JSONArray()
                    val actions = buildList {
                        for (j in 0 until actionArray.length()) {
                            val a = actionArray.getJSONObject(j)
                            add(
                                ProfileAction(
                                    id = a.optString("id", UUID.randomUUID().toString()),
                                    type = a.optString("type", "Tap"),
                                    x = a.optInt("x", 0),
                                    y = a.optInt("y", 0),
                                    endX = a.optInt("endX", 0),
                                    endY = a.optInt("endY", 0),
                                    durationMs = a.optLong("durationMs", 120L)
                                )
                            )
                        }
                    }
                    add(
                        AutomationProfile(
                            id = item.optString("id", UUID.randomUUID().toString()),
                            name = item.optString("name", "App profile"),
                            packageName = item.optString("packageName", ""),
                            notes = item.optString("notes", ""),
                            actions = actions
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
        profiles.forEach { p ->
            val actionArray = JSONArray()
            p.actions.forEach { a ->
                actionArray.put(
                    JSONObject()
                        .put("id", a.id)
                        .put("type", a.type)
                        .put("x", a.x)
                        .put("y", a.y)
                        .put("endX", a.endX)
                        .put("endY", a.endY)
                        .put("durationMs", a.durationMs)
                )
            }
            array.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("packageName", p.packageName)
                    .put("notes", p.notes)
                    .put("actions", actionArray)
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

    fun ocrText(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("last_ocr_text", "") ?: ""
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { OrbitApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OrbitApp() {
    val context = LocalContext.current
    val profiles = remember {
        mutableStateListOf<AutomationProfile>().apply { addAll(ProfileStore.load(context)) }
    }
    var selectedId by remember { mutableStateOf(ProfileStore.selected(context)) }
    var activeId by remember { mutableStateOf(ProfileStore.active(context)) }
    var tab by remember { mutableStateOf("HOME") }
    var showActionBuilder by remember { mutableStateOf(false) }
    var darkTheme by remember { mutableStateOf(context.getSharedPreferences("orbit_ui", Context.MODE_PRIVATE).getBoolean("dark_theme", false)) }
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AutomationProfile?>(null) }
    var accessibilityEnabled by remember { mutableStateOf(isOrbitAccessibilityEnabled(context)) }
    var foregroundPackage by remember { mutableStateOf(ProfileStore.lastPackage(context)) }
    var latestOcr by remember { mutableStateOf(ProfileStore.ocrText(context)) }

    val captureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val serviceIntent = Intent(context, ScreenCaptureService::class.java)
                .putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                .putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
            toast(context, "Screen capture approved. OCR is processing locally.")
        } else {
            toast(context, "Screen capture permission was not granted.")
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        toast(context, if (granted) "Notifications enabled" else "Notification permission not granted")
    }

    fun requestScreenCapture() {
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        captureLauncher.launch(manager.createScreenCaptureIntent())
    }

    fun startSelectedProfile(profile: AutomationProfile?) {
        if (profile == null) {
            toast(context, "पहले एक profile चुनें")
            return
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(profile.packageName)
        if (profile.packageName.isBlank() || launchIntent == null) {
            toast(context, "App नहीं मिला। Package name और installation जाँचें।")
            return
        }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        activeId = profile.id
        ProfileStore.setActive(context, profile.id)
        toast(context, profile.name + " opened")
    }

    fun runSelectedActions(profile: AutomationProfile?) {
        if (profile == null || profile.actions.isEmpty()) {
            toast(context, "इस profile में पहले actions जोड़ें")
            return
        }
        val service = OrbitAccessibilityService.instance
        if (service == null) {
            toast(context, "Me tab से Orbit AI Accessibility enable करें")
            return
        }
        AutomationForegroundService.start(context)
        if (service.runActions(profile.actions)) {
            activeId = profile.id
            ProfileStore.setActive(context, profile.id)
            toast(context, "Action sequence started")
        } else {
            AutomationForegroundService.stop(context)
            toast(context, "Action sequence शुरू नहीं हुई")
        }
    }

    val selectedProfile = profiles.firstOrNull { it.id == selectedId }
    val activeProfile = profiles.firstOrNull { it.id == activeId }

    val colors = if (darkTheme) {
        darkColorScheme(
            primary = Color(0xFFF45A0B),
            onPrimary = Color.White,
            secondary = Color(0xFFFFB38C),
            background = Color(0xFF1D1A16),
            surface = Color(0xFF24201B),
            onSurface = Color(0xFFF1E9DF),
            onSurfaceVariant = Color(0xFFAA9F93),
            onBackground = Color(0xFFF1E9DF),
            outline = Color(0xFF3D362E)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFFF45A0B),
            onPrimary = Color.White,
            secondary = Color(0xFFFFD6C2),
            background = Color(0xFFF6F1E7),
            surface = Color(0xFFFFFDF8),
            onSurface = Color(0xFF241A12),
            onSurfaceVariant = Color(0xFF7D7165),
            onBackground = Color(0xFF241A12),
            outline = Color(0xFFE9E0D0)
        )
    }

    MaterialTheme(colorScheme = colors) {
        Scaffold(
            containerColor = colors.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colors.surface,
                        titleContentColor = colors.onSurface
                    ),
                    title = {
                        Column {
                            Text("Orbit AI", fontWeight = FontWeight.Bold)
                            Text("Automation workspace", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                    },
                    actions = {
                        TextButton(onClick = {
                            darkTheme = !darkTheme
                            context.getSharedPreferences("orbit_ui", Context.MODE_PRIVATE)
                                .edit().putBoolean("dark_theme", darkTheme).apply()
                        }) {
                            Text(if (darkTheme) "Light" else "Theme")
                        }
                        TextButton(onClick = {
                            ProfileStore.save(context, profiles)
                            toast(context, "Orbit AI settings saved")
                        }) { Text("Save") }
                    }
                )
            },
            bottomBar = {
                NavigationBar(
                    containerColor = colors.surface,
                    contentColor = colors.onSurface,
                    tonalElevation = 8.dp
                ) {
                    listOf("HOME", "Automation", "Start", "Profile", "Mobile Pair").forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = {
                                tab = item
                                if (item != "Automation") showActionBuilder = false
                            },
                            icon = {
                                Text(
                                    when (item) {
                                        "HOME" -> "⌂"
                                        "Automation" -> "▦"
                                        "Start" -> "▶"
                                        "Profile" -> "●"
                                        else -> "↔"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (tab == item) colors.primary else colors.onSurfaceVariant
                                )
                            },
                            label = {
                                Text(
                                    if (item == "Mobile Pair") "Mobile Pair" else item,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.primary,
                                selectedTextColor = colors.primary,
                                indicatorColor = colors.primary.copy(alpha = 0.12f),
                                unselectedIconColor = colors.onSurfaceVariant,
                                unselectedTextColor = colors.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        ) { padding ->
            when (tab) {
                "HOME" -> HomeScreen(
                    modifier = Modifier.padding(padding),
                    selected = selectedProfile,
                    active = activeProfile,
                    profileCount = profiles.size,
                    accessibilityEnabled = accessibilityEnabled,
                    onApps = {
                        tab = "Automation"
                        showActionBuilder = false
                    },
                    onStartApp = { startSelectedProfile(selectedProfile) },
                    onRunActions = { runSelectedActions(selectedProfile) },
                    onStop = {
                        OrbitAccessibilityService.instance?.stopActions()
                        AutomationForegroundService.stop(context)
                        activeId = ""
                        ProfileStore.setActive(context, "")
                        toast(context, "Automation stopped")
                    },
                    onCapture = { requestScreenCapture() }
                )

                "Automation" -> {
                    if (showActionBuilder) {
                        ActionBuilderScreen(
                            modifier = Modifier.padding(padding),
                            profile = selectedProfile,
                            onSelectProfile = { showActionBuilder = false },
                            onSaveActions = { updated ->
                                val index = profiles.indexOfFirst { it.id == updated.id }
                                if (index >= 0) {
                                    profiles[index] = updated
                                    ProfileStore.save(context, profiles)
                                }
                            },
                            onRun = { runSelectedActions(selectedProfile) },
                            onStop = {
                                OrbitAccessibilityService.instance?.stopActions()
                                AutomationForegroundService.stop(context)
                                activeId = ""
                                ProfileStore.setActive(context, "")
                                toast(context, "Automation stopped")
                            }
                        )
                    } else {
                        ProfilesScreen(
                            modifier = Modifier.padding(padding),
                            profiles = profiles,
                            selectedId = selectedId,
                            activeId = activeId,
                            onAdd = { editing = null; editorOpen = true },
                            onSelect = { p ->
                                selectedId = p.id
                                ProfileStore.setSelected(context, p.id)
                            },
                            onEdit = { p -> editing = p; editorOpen = true },
                            onDelete = { p ->
                                profiles.remove(p)
                                ProfileStore.save(context, profiles)
                                if (selectedId == p.id) {
                                    selectedId = ""
                                    ProfileStore.setSelected(context, "")
                                }
                                if (activeId == p.id) {
                                    activeId = ""
                                    ProfileStore.setActive(context, "")
                                }
                            },
                            onConfigureActions = { p ->
                                selectedId = p.id
                                ProfileStore.setSelected(context, p.id)
                                showActionBuilder = true
                            }
                        )
                    }
                }

                "Start" -> StartControlScreen(
                    modifier = Modifier.padding(padding),
                    profile = selectedProfile,
                    active = selectedProfile?.id == activeId,
                    onOpenApp = { startSelectedProfile(selectedProfile) },
                    onRun = { runSelectedActions(selectedProfile) },
                    onStop = {
                        OrbitAccessibilityService.instance?.stopActions()
                        AutomationForegroundService.stop(context)
                        activeId = ""
                        ProfileStore.setActive(context, "")
                        toast(context, "Automation stopped")
                    }
                )

                "Profile" -> SettingsScreen(
                    modifier = Modifier.padding(padding),
                    accessibilityEnabled = accessibilityEnabled,
                    foregroundPackage = foregroundPackage,
                    latestOcr = latestOcr,
                    onOpenAccessibility = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onRefresh = {
                        accessibilityEnabled = isOrbitAccessibilityEnabled(context)
                        foregroundPackage = ProfileStore.lastPackage(context)
                        latestOcr = ProfileStore.ocrText(context)
                    },
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            toast(context, "Notification runtime permission is not needed on this Android version")
                        }
                    },
                    onCapture = { requestScreenCapture() }
                )

                "Mobile Pair" -> MobilePairScreen(
                    modifier = Modifier.padding(padding)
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
                        profiles.add(AutomationProfile(name = name, packageName = packageName, notes = notes))
                    } else {
                        val index = profiles.indexOfFirst { it.id == old.id }
                        if (index >= 0) {
                            profiles[index] = old.copy(name = name, packageName = packageName, notes = notes)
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

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}

@Composable
private fun HomeScreen(
    modifier: Modifier,
    selected: AutomationProfile?,
    active: AutomationProfile?,
    profileCount: Int,
    accessibilityEnabled: Boolean,
    onApps: () -> Unit,
    onStartApp: () -> Unit,
    onRunActions: () -> Unit,
    onStop: () -> Unit,
    onCapture: () -> Unit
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
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFF45A0B))) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ORBIT AI STUDIO", color = Color(0xFFFFD6C2), style = MaterialTheme.typography.labelMedium)
                    Text("Build a flow for every app", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                    Text("Choose an app, add actions, preview permissions and run your sequence.", color = Color.White)
                    Button(
                        onClick = onApps,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD6C2))
                    ) { Text("Manage app profiles", color = Color(0xFFF45A0B)) }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Selected app profile", style = MaterialTheme.typography.titleMedium)
                    Text(selected?.name ?: "No profile selected", style = MaterialTheme.typography.headlineSmall)
                    Text(selected?.packageName ?: "Create an app profile to get started.")
                    Text("$profileCount profiles saved locally")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onStartApp, modifier = Modifier.weight(1f)) { Text("Open app") }
                        OutlinedButton(onClick = onApps, modifier = Modifier.weight(1f)) { Text("Select app") }
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Automation controller", style = MaterialTheme.typography.titleMedium)
                    Text(if (active != null) "Active profile: " + active.name else "Status: Stopped")
                    Text("Actions: " + (selected?.actions?.size ?: 0))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onRunActions, modifier = Modifier.weight(1f)) { Text("Run actions") }
                        OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) { Text("Stop") }
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Screen capture & OCR", style = MaterialTheme.typography.titleMedium)
                    Text("Android asks for screen-sharing approval every time you capture.")
                    OutlinedButton(onClick = onCapture, modifier = Modifier.fillMaxWidth()) {
                        Text("Capture screen and read text")
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp)) {
                    Text("Phone setup", style = MaterialTheme.typography.titleMedium)
                    Text(if (accessibilityEnabled) "Accessibility: Enabled" else "Accessibility: Setup needed")
                    Text("Wallet and payment features are not included.")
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
    onDelete: (AutomationProfile) -> Unit,
    onConfigureActions: (AutomationProfile) -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("App profiles", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Each app has its own action sequence.")
                }
                Button(onClick = onAdd) { Text("+ Add") }
            }
        }
        if (profiles.isEmpty()) {
            item {
                Card {
                    Column(Modifier.padding(20.dp)) {
                        Text("No profiles yet", style = MaterialTheme.typography.titleLarge)
                        Text("Add an app profile with its Android package name.")
                    }
                }
            }
        }
        itemsIndexed(profiles, key = { _, p -> p.id }) { _, profile ->
            Card(
                border = if (profile.id == selectedId) BorderStroke(2.dp, Color(0xFFF45A0B)) else null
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
                            color = Color(0xFFF45A0B),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Text(profile.packageName)
                    Text(profile.actions.size.toString() + " actions saved")
                    if (profile.notes.isNotBlank()) Text(profile.notes)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { onSelect(profile) }, modifier = Modifier.weight(1f)) {
                            Text(if (profile.id == selectedId) "Selected" else "Select")
                        }
                        OutlinedButton(onClick = { onConfigureActions(profile) }) { Text("Actions") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { onEdit(profile) }, modifier = Modifier.weight(1f)) { Text("Edit") }
                        TextButton(onClick = { onDelete(profile) }) { Text("Delete") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionBuilderScreen(
    modifier: Modifier,
    profile: AutomationProfile?,
    onSelectProfile: () -> Unit,
    onSaveActions: (AutomationProfile) -> Unit,
    onRun: () -> Unit,
    onStop: () -> Unit
) {
    var actionType by remember(profile?.id) { mutableStateOf("Tap") }
    var menuExpanded by remember { mutableStateOf(false) }
    var x by remember(profile?.id) { mutableStateOf("540") }
    var y by remember(profile?.id) { mutableStateOf("1100") }
    var endX by remember(profile?.id) { mutableStateOf("540") }
    var endY by remember(profile?.id) { mutableStateOf("500") }
    var duration by remember(profile?.id) { mutableStateOf("250") }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Action builder", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(profile?.name ?: "Select an app profile first")
        }
        if (profile == null) {
            item {
                Button(onClick = onSelectProfile) { Text("Choose app profile") }
            }
        } else {
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Add an action", style = MaterialTheme.typography.titleLarge)
                        Box {
                            OutlinedButton(onClick = { menuExpanded = true }) {
                                Text("Action type: $actionType")
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                listOf("Tap", "Swipe", "Wait", "Back", "Home").forEach { type ->
                                    DropdownMenuItem(
                                        text = { Text(type) },
                                        onClick = { actionType = type; menuExpanded = false }
                                    )
                                }
                            }
                        }
                        if (actionType == "Tap" || actionType == "Swipe") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumberField("X", x, { x = it }, Modifier.weight(1f))
                                NumberField("Y", y, { y = it }, Modifier.weight(1f))
                            }
                        }
                        if (actionType == "Swipe") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumberField("End X", endX, { endX = it }, Modifier.weight(1f))
                                NumberField("End Y", endY, { endY = it }, Modifier.weight(1f))
                            }
                        }
                        if (actionType == "Tap" || actionType == "Swipe" || actionType == "Wait") {
                            NumberField("Duration (ms)", duration, { duration = it }, Modifier.fillMaxWidth())
                        }
                        Text(
                            when (actionType) {
                                "Tap" -> "Tap uses screen coordinates in pixels."
                                "Swipe" -> "Swipe moves from X/Y to End X/End Y."
                                "Wait" -> "Wait pauses the sequence for the chosen duration."
                                "Back" -> "Performs Android system Back."
                                else -> "Performs Android system Home."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(
                            onClick = {
                                val action = ProfileAction(
                                    type = actionType,
                                    x = x.toIntOrNull() ?: 0,
                                    y = y.toIntOrNull() ?: 0,
                                    endX = endX.toIntOrNull() ?: 0,
                                    endY = endY.toIntOrNull() ?: 0,
                                    durationMs = (duration.toLongOrNull() ?: 250L).coerceIn(80L, 10000L)
                                )
                                onSaveActions(profile.copy(actions = profile.actions + action))
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Add to sequence") }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Action sequence", style = MaterialTheme.typography.titleLarge)
                    Text(profile.actions.size.toString() + " steps")
                }
            }
            if (profile.actions.isEmpty()) {
                item {
                    Card {
                        Text("No actions yet. Add Tap, Swipe, Wait, Back or Home.", Modifier.padding(16.dp))
                    }
                }
            }
            itemsIndexed(profile.actions, key = { _, a -> a.id }) { index, action ->
                Card {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text((index + 1).toString() + ". " + action.type, fontWeight = FontWeight.Bold)
                        Text(actionDescription(action), style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(
                                enabled = index > 0,
                                onClick = {
                                    val list = profile.actions.toMutableList()
                                    val item = list.removeAt(index)
                                    list.add(index - 1, item)
                                    onSaveActions(profile.copy(actions = list))
                                }
                            ) { Text("Up") }
                            TextButton(
                                enabled = index < profile.actions.lastIndex,
                                onClick = {
                                    val list = profile.actions.toMutableList()
                                    val item = list.removeAt(index)
                                    list.add(index + 1, item)
                                    onSaveActions(profile.copy(actions = list))
                                }
                            ) { Text("Down") }
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = {
                                    onSaveActions(profile.copy(actions = profile.actions.filterNot { it.id == action.id }))
                                }
                            ) { Text("Remove") }
                        }
                    }
                }
            }
            item {
                Button(onClick = onRun, enabled = profile.actions.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                    Text("Run selected sequence")
                }
                OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) {
                    Text("Stop sequence")
                }
            }
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.filter(Char::isDigit).take(6)) },
        label = { Text(label) },
        modifier = modifier,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    )
}

private fun actionDescription(action: ProfileAction): String = when (action.type) {
    "Tap" -> "X " + action.x + " • Y " + action.y + " • " + action.durationMs + " ms"
    "Swipe" -> "From " + action.x + "," + action.y + " to " + action.endX + "," + action.endY + " • " + action.durationMs + " ms"
    "Wait" -> "Pause " + action.durationMs + " ms"
    else -> "Android system " + action.type
}

@Composable
private fun SettingsScreen(
    modifier: Modifier,
    accessibilityEnabled: Boolean,
    foregroundPackage: String,
    latestOcr: String,
    onOpenAccessibility: () -> Unit,
    onRefresh: () -> Unit,
    onRequestNotifications: () -> Unit,
    onCapture: () -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Me & permissions", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Accessibility Service", style = MaterialTheme.typography.titleMedium)
                    Text(if (accessibilityEnabled) "Enabled" else "Setup needed")
                    Text("Used for user-configured Tap, Swipe, Back, Home and the floating Orbit button.")
                    Button(onClick = onOpenAccessibility, modifier = Modifier.fillMaxWidth()) {
                        Text("Open Accessibility Settings")
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Screen capture and OCR", style = MaterialTheme.typography.titleMedium)
                    Text("Every capture requires Android's screen-sharing consent. OCR stays on this phone.")
                    Button(onClick = onCapture, modifier = Modifier.fillMaxWidth()) {
                        Text("Request screen capture")
                    }
                    OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                        Text("Refresh latest OCR")
                    }
                    Text(latestOcr.ifBlank { "No OCR result yet" }, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Foreground app monitor", style = MaterialTheme.typography.titleMedium)
                    Text(foregroundPackage.ifBlank { "No app event recorded yet" })
                    OutlinedButton(onClick = onRefresh) { Text("Refresh status") }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Notifications", style = MaterialTheme.typography.titleMedium)
                    Text("Allow the persistent notification used while an automation sequence is running.")
                    OutlinedButton(onClick = onRequestNotifications) { Text("Request notification permission") }
                }
            }
        }
        item {
            Text("Orbit AI • Profiles and OCR results are stored locally • No wallet • No payment system")
        }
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
    val packageValid = packageName.matches(Regex("""[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)+"""))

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

@Composable
private fun StartControlScreen(
    modifier: Modifier,
    profile: AutomationProfile?,
    active: Boolean,
    onOpenApp: () -> Unit,
    onRun: () -> Unit,
    onStop: () -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Start", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Review the selected app, then run its saved action sequence.")
        }
        item {
            Card {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Selected profile", style = MaterialTheme.typography.titleMedium)
                    Text(profile?.name ?: "No profile selected", style = MaterialTheme.typography.headlineSmall)
                    Text(profile?.packageName ?: "Go to Automation and select an app profile.")
                    Text("Saved actions: ${profile?.actions?.size ?: 0}")
                    Text(if (active) "Status: Running" else "Status: Stopped")
                    Button(onClick = onOpenApp, enabled = profile != null, modifier = Modifier.fillMaxWidth()) {
                        Text("Open selected app")
                    }
                    Button(
                        onClick = onRun,
                        enabled = profile != null && profile.actions.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Start action sequence") }
                    OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) {
                        Text("Stop")
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("How it works", style = MaterialTheme.typography.titleMedium)
                    Text("1. Open the selected app. 2. Confirm its screen is ready. 3. Start the saved sequence. 4. Stop any time.")
                }
            }
        }
    }
}

private fun isOrbitAccessibilityEnabled(context: Context): Boolean {
    val enabledServices = android.provider.Settings.Secure.getString(
        context.contentResolver,
        android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val expected = android.content.ComponentName(
        context,
        OrbitAccessibilityService::class.java
    ).flattenToString()
    return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
}
