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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.app.NotificationManagerCompat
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

private object AccountStore {
    private const val PREFS = "orbit_account"
    fun name(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("name", "Guest User") ?: "Guest User"
    fun email(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("email", "") ?: ""
    fun phone(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("phone", "") ?: ""
    fun save(context: Context, name: String, email: String, phone: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("name", name).putString("email", email).putString("phone", phone).apply()
    }
}
private const val MULTI_SPACE_PACKAGE = "com.ludashi.dualspace"
private fun isPackageInstalled(context: Context, packageName: String): Boolean =
    try { context.packageManager.getApplicationInfo(packageName, 0); true } catch (_: Exception) { false }
private fun isNotificationAccessEnabled(context: Context): Boolean =
    Build.VERSION.SDK_INT < 33 || NotificationManagerCompat.from(context).areNotificationsEnabled()
private fun openMultiSpace(context: Context) {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(MULTI_SPACE_PACKAGE)
    if (launchIntent == null) toast(context, "Multi Space installed nahi hai.")
    else context.startActivity(launchIntent)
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
    var darkTheme by remember { mutableStateOf(context.getSharedPreferences("orbit_ui", Context.MODE_PRIVATE).getBoolean("dark_theme", true)) }
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AutomationProfile?>(null) }
    var accessibilityEnabled by remember { mutableStateOf(isOrbitAccessibilityEnabled(context)) }
    var notificationEnabled by remember { mutableStateOf(isNotificationAccessEnabled(context)) }
    var cloneManagerInstalled by remember { mutableStateOf(isPackageInstalled(context, MULTI_SPACE_PACKAGE)) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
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
        notificationEnabled = granted || Build.VERSION.SDK_INT < 33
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
            primary = Color(0xFFFF6B35),
            onPrimary = Color(0xFF17191B),
            secondary = Color(0xFFC7D96A),
            onSecondary = Color(0xFF17191B),
            background = Color(0xFF101214),
            surface = Color(0xFF1B1F22),
            surfaceVariant = Color(0xFF262B2F),
            onSurface = Color(0xFFF1F3F2),
            onSurfaceVariant = Color(0xFFA7B0B3),
            onBackground = Color(0xFFF1F3F2),
            outline = Color(0xFF3B4449),
            error = Color(0xFFFF6B6B)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFFED642F),
            onPrimary = Color.White,
            secondary = Color(0xFF879B35),
            background = Color(0xFFF1F2EF),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE7EAE6),
            onSurface = Color(0xFF171D1F),
            onSurfaceVariant = Color(0xFF687175),
            onBackground = Color(0xFF171D1F),
            outline = Color(0xFFD8DEDA),
            error = Color(0xFFB3261E)
        )
    }

    val orbitShapes = Shapes(
        extraSmall = RoundedCornerShape(9.dp),
        small = RoundedCornerShape(13.dp),
        medium = RoundedCornerShape(18.dp),
        large = RoundedCornerShape(23.dp),
        extraLarge = RoundedCornerShape(28.dp)
    )

    MaterialTheme(colorScheme = colors, shapes = orbitShapes) {
        Scaffold(
            containerColor = colors.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colors.background,
                        titleContentColor = colors.onSurface
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF262C30),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("O", color = Color(0xFFFF6B35), fontWeight = FontWeight.ExtraBold,
                                        style = MaterialTheme.typography.titleLarge)
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text("Orbit AI", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                                Text("SMART AUTOMATION", style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant, letterSpacing = 1.2.sp)
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            darkTheme = !darkTheme
                            context.getSharedPreferences("orbit_ui", Context.MODE_PRIVATE)
                                .edit().putBoolean("dark_theme", darkTheme).apply()
                        }) {
                            Icon(
                                imageVector = if (darkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                contentDescription = if (darkTheme) "Light mode" else "Dark mode",
                                tint = colors.onSurface
                            )
                        }
                    }
                )
            },
            bottomBar = {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                    shape = RoundedCornerShape(25.dp),
                    color = Color(0xFF171C1F),
                    border = BorderStroke(1.dp, Color(0xFF30383C)),
                    shadowElevation = 13.dp
                ) {
                    NavigationBar(
                        containerColor = Color.Transparent,
                        contentColor = Color(0xFFF1F3F2),
                        tonalElevation = 0.dp,
                        windowInsets = NavigationBarDefaults.windowInsets
                    ) {
                        listOf("HOME", "Automation", "Start", "Profile", "Mobile Pair").forEach { item ->
                            val selected = tab == item
                            val navIcon = when (item) {
                                "HOME" -> Icons.Filled.Home
                                "Automation" -> Icons.Filled.Apps
                                "Start" -> Icons.Filled.PlayArrow
                                "Profile" -> Icons.Filled.Person
                                else -> Icons.Filled.PhoneAndroid
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    tab = item
                                    if (item != "Automation") showActionBuilder = false
                                    if (item == "Profile") {
                                        accessibilityEnabled = isOrbitAccessibilityEnabled(context)
                                        notificationEnabled = isNotificationAccessEnabled(context)
                                        cloneManagerInstalled = isPackageInstalled(context, MULTI_SPACE_PACKAGE)
                                    }
                                },
                                icon = {
                                    Icon(
                                        navIcon,
                                        contentDescription = item,
                                        modifier = Modifier.size(if (selected) 25.dp else 23.dp),
                                        tint = if (selected) Color(0xFFFF7A45) else Color(0xFFAAB3B5)
                                    )
                                },
                                label = {
                                    Text(
                                        when (item) {
                                            "HOME" -> "Home"
                                            "Automation" -> "Automations"
                                            "Start" -> "Start"
                                            "Profile" -> "Profile"
                                            else -> "Mobile Pair"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        color = if (selected) Color(0xFFFF8A5B) else Color(0xFFAAB3B5)
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color(0xFFFF7A45),
                                    selectedTextColor = Color(0xFFFF8A5B),
                                    indicatorColor = Color(0xFF3A2923),
                                    unselectedIconColor = Color(0xFFAAB3B5),
                                    unselectedTextColor = Color(0xFFAAB3B5)
                                )
                            )
                        }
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
                    notificationEnabled = notificationEnabled,
                    cloneManagerInstalled = cloneManagerInstalled,
                    onOpenAccessibility = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= 33) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else { notificationEnabled = true; toast(context, "Notification permission not required on this Android version") }
                    },
                    onOpenCloneManager = { openMultiSpace(context) },
                    onRefreshSetup = {
                        accessibilityEnabled = isOrbitAccessibilityEnabled(context)
                        notificationEnabled = isNotificationAccessEnabled(context)
                        cloneManagerInstalled = isPackageInstalled(context, MULTI_SPACE_PACKAGE)
                    },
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
                    canRun = accessibilityEnabled && notificationEnabled,
                    onFinishSetup = { tab = "HOME" },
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

                "Profile" -> ProfileAccountScreen(
                    modifier = Modifier.padding(padding),
                    accessibilityEnabled = accessibilityEnabled,
                    notificationEnabled = notificationEnabled,
                    cloneManagerInstalled = cloneManagerInstalled,
                    foregroundPackage = foregroundPackage,
                    latestOcr = latestOcr,
                    onEditAccount = { showAccountDialog = true },
                    onPhoneSetup = { tab = "HOME" },
                    onOpenAccessibility = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onCapture = { requestScreenCapture() },
                    onRefreshDevice = {
                        accessibilityEnabled = isOrbitAccessibilityEnabled(context)
                        notificationEnabled = isNotificationAccessEnabled(context)
                        foregroundPackage = ProfileStore.lastPackage(context)
                        latestOcr = ProfileStore.ocrText(context)
                    },
                    onCloneIntegration = { openMultiSpace(context) },
                    onNotifications = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            try {
                                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                            } catch (_: Exception) {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.parse("package:" + context.packageName)))
                            }
                        }
                    },
                    onHelp = { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://cliporbit-studio.in/"))) },
                    onHistory = { showHistoryDialog = true },
                    onAbout = { showAboutDialog = true }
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

        if (showAccountDialog) {
            AccountEditDialog(
                initialName = AccountStore.name(context),
                initialEmail = AccountStore.email(context),
                initialPhone = AccountStore.phone(context),
                onDismiss = { showAccountDialog = false },
                onSave = { name, email, phone ->
                    AccountStore.save(context, name, email, phone)
                    showAccountDialog = false
                    toast(context, "Local profile saved")
                }
            )
        }
        if (showHistoryDialog) {
            AlertDialog(
                onDismissRequest = { showHistoryDialog = false },
                title = { Text("Automation history") },
                text = { Text("Abhi koi history entry nahi hai. Detailed action history next update mein add hogi.") },
                confirmButton = { TextButton(onClick = { showHistoryDialog = false }) { Text("OK") } }
            )
        }
        if (showAboutDialog) {
            AlertDialog(
                onDismissRequest = { showAboutDialog = false },
                title = { Text("About Orbit AI") },
                text = { Text("Orbit AI is a local Android automation workspace. Profile details and settings stay on this phone. Login and cloud sync are planned for a later version.") },
                confirmButton = { TextButton(onClick = { showAboutDialog = false }) { Text("OK") } }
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
    notificationEnabled: Boolean,
    cloneManagerInstalled: Boolean,
    onOpenAccessibility: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenCloneManager: () -> Unit,
    onRefreshSetup: () -> Unit,
    onApps: () -> Unit,
    onStartApp: () -> Unit,
    onRunActions: () -> Unit,
    onStop: () -> Unit,
    onCapture: () -> Unit
) {
    val setupComplete = accessibilityEnabled && notificationEnabled
    val setupCount = listOf(accessibilityEnabled, notificationEnabled).count { it }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text("Welcome to Orbit AI", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Your simple mobile automation workspace", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF202629)),
                border = BorderStroke(1.dp, Color(0xFF414A4F))
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("ORBIT AI  /  CONTROL CENTER", color = Color(0xFFFF8554),
                        style = MaterialTheme.typography.labelMedium, letterSpacing = 1.1.sp)
                    Text("Automation, under control.", color = Color(0xFFF1F3F2),
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Manage apps, build action flows and run them from one simple workspace.",
                        color = Color(0xFFB5BEC0))
                    Button(
                        onClick = onApps,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF6B35)),
                        shape = RoundedCornerShape(15.dp)
                    ) {
                        Text("Explore automations", color = Color(0xFF17191B), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Finish Set-up", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("$setupCount / 2", color = if (setupComplete) Color(0xFFC7D96A) else MaterialTheme.colorScheme.primary)
                    }
                    Text(if (setupComplete) "Required permissions are ready." else "Complete required permissions before running actions.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SetupPermissionRow("Accessibility Service", "Tap, swipe, Back, Home and floating Orbit button",
                        accessibilityEnabled, if (accessibilityEnabled) "Enabled" else "Enable", onOpenAccessibility)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    SetupPermissionRow("Notifications", "Show the automation running notification",
                        notificationEnabled, if (notificationEnabled) "Allowed" else "Allow", onRequestNotifications)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    SetupPermissionRow("Screen capture & OCR", "Android asks for approval each time it is used",
                        false, "Set up when used", onCapture, optional = true)
                    OutlinedButton(onClick = onRefreshSetup, modifier = Modifier.fillMaxWidth()) { Text("Refresh setup status") }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Selected automation", style = MaterialTheme.typography.titleMedium)
                    Text(selected?.name ?: "No app selected", style = MaterialTheme.typography.headlineSmall)
                    Text(selected?.packageName ?: "Add an app profile in Automation.")
                    Text("$profileCount app profiles saved on this phone", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onStartApp, modifier = Modifier.weight(1f), enabled = selected != null) { Text("Open app") }
                        OutlinedButton(onClick = onApps, modifier = Modifier.weight(1f)) { Text("Choose app") }
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Automation Status", style = MaterialTheme.typography.titleMedium)
                    Text(if (active != null) "Active: " + active.name else "Not running")
                    Text("Actions in selected profile: " + (selected?.actions?.size ?: 0))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onRunActions, modifier = Modifier.weight(1f),
                            enabled = setupComplete && selected != null && selected.actions.isNotEmpty()) { Text("Start") }
                        OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) { Text("Stop") }
                    }
                    if (!setupComplete) Text("Start karne se pehle Finish Set-up complete karein.", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("Clone App Integration", style = MaterialTheme.typography.titleMedium)
                            Text(if (cloneManagerInstalled) "Multi Space detected" else "No supported clone manager detected",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (cloneManagerInstalled) "Ready" else "Not installed",
                            color = if (cloneManagerInstalled) Color(0xFFC7D96A) else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Open a supported clone manager installed on this phone. Clone creation remains inside that app.")
                    Button(onClick = onOpenCloneManager, modifier = Modifier.fillMaxWidth(), enabled = cloneManagerInstalled) {
                        Text("Open Multi Space")
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupPermissionRow(
    title: String,
    detail: String,
    done: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
    optional: Boolean = false
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (done) "✓" else if (optional) "○" else "!",
            style = MaterialTheme.typography.titleLarge,
            color = if (done) Color(0xFFC7D96A) else MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onClick) { Text(actionLabel, maxLines = 1) }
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
                border = if (profile.id == selectedId) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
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
                            color = Color(0xFFFF6B35),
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
private fun ProfileAccountScreen(
    modifier: Modifier,
    accessibilityEnabled: Boolean,
    notificationEnabled: Boolean,
    cloneManagerInstalled: Boolean,
    foregroundPackage: String,
    latestOcr: String,
    onEditAccount: () -> Unit,
    onPhoneSetup: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onCapture: () -> Unit,
    onRefreshDevice: () -> Unit,
    onCloneIntegration: () -> Unit,
    onNotifications: () -> Unit,
    onHelp: () -> Unit,
    onHistory: () -> Unit,
    onAbout: () -> Unit
) {
    val context = LocalContext.current
    val name = AccountStore.name(context)
    val email = AccountStore.email(context)
    val phone = AccountStore.phone(context)
    val memberSince = remember {
        try {
            val installed = context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
            java.text.SimpleDateFormat("MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(installed))
        } catch (_: Exception) { "Local profile" }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Card {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    Surface(Modifier.size(70.dp), shape = RoundedCornerShape(22.dp), color = Color(0xFF252B2F)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(name.trim().split(" ").take(2).mapNotNull { it.firstOrNull()?.toString() }.joinToString("").ifBlank { "OA" },
                                color = Color(0xFFC7D96A), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        Text(email.ifBlank { "Email not connected" }, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(phone.ifBlank { "Mobile number not linked" }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Local profile • Member since $memberSince", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = onEditAccount) { Text("Edit") }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileShortcut(Icons.Filled.PhoneAndroid, "Device", Modifier.weight(1f), onPhoneSetup)
                ProfileShortcut(Icons.Filled.History, "History", Modifier.weight(1f), onHistory)
                ProfileShortcut(Icons.Filled.ContentCopy, "Clones", Modifier.weight(1f), onCloneIntegration)
                ProfileShortcut(Icons.Filled.HelpOutline, "Help", Modifier.weight(1f), onHelp)
            }
        }
        item {
            Card {
                Column {
                    AccountSettingRow("Phone setup", if (accessibilityEnabled && notificationEnabled) "Ready" else "To do", Icons.Filled.PhoneAndroid, onPhoneSetup)
                    HorizontalDivider()
                    AccountSettingRow("Clone App Integration", if (cloneManagerInstalled) "Multi Space available" else "Not connected", Icons.Filled.ContentCopy, onCloneIntegration)
                    HorizontalDivider()
                    AccountSettingRow("Notifications", if (notificationEnabled) "On" else "Off", Icons.Filled.Notifications, onNotifications)
                    HorizontalDivider()
                    AccountSettingRow("Mobile number", phone.ifBlank { "Add number" }, Icons.Filled.PhoneAndroid, onEditAccount)
                    HorizontalDivider()
                    AccountSettingRow("Login / Sign up", "Coming soon", Icons.Filled.Person, onEditAccount)
                    HorizontalDivider()
                    AccountSettingRow("Contact us", "Website and support", Icons.Filled.MailOutline, onHelp)
                    HorizontalDivider()
                    AccountSettingRow("Send feedback", "Share feedback", Icons.Filled.HelpOutline, onHelp)
                }
            }
        }
        item {
            Text("DEVICE & AUTOMATION", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.1.sp)
            Card {
                Column {
                    AccountSettingRow(
                        "Accessibility service",
                        if (accessibilityEnabled) "Enabled" else "Setup required",
                        Icons.Filled.Settings,
                        onOpenAccessibility
                    )
                    HorizontalDivider()
                    AccountSettingRow(
                        "Screen capture & OCR",
                        if (latestOcr.isBlank()) "Ready when requested" else "Latest result available",
                        Icons.Filled.PhoneAndroid,
                        onCapture
                    )
                    HorizontalDivider()
                    AccountSettingRow(
                        "Foreground app",
                        foregroundPackage.ifBlank { "No app event recorded" },
                        Icons.Filled.Apps,
                        onRefreshDevice
                    )
                    HorizontalDivider()
                    AccountSettingRow(
                        "Refresh device status",
                        "Update permissions and OCR status",
                        Icons.Filled.Settings,
                        onRefreshDevice
                    )
                }
            }
            if (latestOcr.isNotBlank()) {
                Card {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Latest OCR result", fontWeight = FontWeight.SemiBold)
                        Text(latestOcr, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Text("ABOUT", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Card { AccountSettingRow("About Orbit AI", "Version 1.3", Icons.Filled.Info, onAbout) }
        }
        item {
            Text("Login and cloud sync will be added later. Details shown here are stored only on this phone. No wallet or payment section.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProfileShortcut(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Card(modifier = modifier, onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun AccountSettingRow(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(onClick = onClick, color = Color.Transparent) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(23.dp))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = "Open $title", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AccountEditDialog(
    initialName: String,
    initialEmail: String,
    initialPhone: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var email by remember { mutableStateOf(initialEmail) }
    var phone by remember { mutableStateOf(initialPhone) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit local profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email (optional)") }, singleLine = true)
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Mobile number (optional)") }, singleLine = true)
                Text("Login and sign-up will be connected in a later version. These details are local only.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { Button(enabled = name.isNotBlank(), onClick = { onSave(name.trim(), email.trim(), phone.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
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
    canRun: Boolean,
    onFinishSetup: () -> Unit,
    onOpenApp: () -> Unit,
    onRun: () -> Unit,
    onStop: () -> Unit
) {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text("Start", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Review the selected app, then run its saved sequence.")
        }
        item {
            Card {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Selected profile", style = MaterialTheme.typography.titleMedium)
                    Text(profile?.name ?: "No profile selected", style = MaterialTheme.typography.headlineSmall)
                    Text(profile?.packageName ?: "Choose an app profile in Automation.")
                    Text("Saved actions: ${profile?.actions?.size ?: 0}")
                    Text(if (active) "Status: Running" else "Status: Stopped")
                    Button(onClick = onOpenApp, enabled = profile != null, modifier = Modifier.fillMaxWidth()) { Text("Open selected app") }
                    Button(onClick = onRun, enabled = canRun && profile != null && profile.actions.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                        Text("Start action sequence")
                    }
                    OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text("Stop") }
                    if (!canRun) {
                        Text("Finish Set-up mein Accessibility aur Notifications enable karein.", color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = onFinishSetup) { Text("Go to Finish Set-up") }
                    }
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("How it works", style = MaterialTheme.typography.titleMedium)
                    Text("1. Choose an app profile. 2. Open the app. 3. Start its saved actions. 4. Stop whenever required.")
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
