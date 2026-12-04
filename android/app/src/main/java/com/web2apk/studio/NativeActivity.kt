package com.web2apk.studio

import android.content.Intent
import android.app.Activity
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private val AppBlue = Color(0xFF1684ED)
private val AppBlueDark = Color(0xFF277BB9)
private val AppGray = Color(0xFFEEF0F4)
private val AppMuted = Color(0xFF777E89)
private val AppRed = Color(0xFFE33337)
private val AppGreen = Color(0xFF0BA86C)

class NativeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setContent { Web2ApkNativeApp() }
    }
}

@Composable private fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = if (dark) darkColorScheme(primary = Color(0xFF75B9FF), background = Color(0xFF15171A), surface = Color(0xFF25282D))
    else lightColorScheme(primary = AppBlue, background = Color.White, surface = Color.White)
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable private fun Web2ApkNativeApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("web2apk_native", 0) }
    val scope = rememberCoroutineScope()
    var projects by remember { mutableStateOf(NativeRepository.loadProjects(context)) }
    var builds by remember { mutableStateOf(NativeRepository.loadBuilds(context)) }
    var tab by remember { mutableStateOf("home") }
    var projectId by remember { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var showPublish by remember { mutableStateOf(false) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark", false)) }
    var splash by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf("") }
    var createFiles by remember { mutableStateOf(emptyList<SiteFile>()) }
    var createMode by remember { mutableStateOf(false) }
    var pendingBuild by remember { mutableStateOf<AppBuild?>(null) }
    var token by remember { mutableStateOf(GitHubTokenStore.read(context)) }
    var tokenDialog by remember { mutableStateOf(false) }
    var tokenDraft by remember { mutableStateOf("") }
    var building by remember { mutableStateOf(false) }
    var buildStage by remember { mutableStateOf("") }
    var downloads by remember { mutableStateOf(emptyList<BuiltArtifact>()) }
    var activeDownload by remember { mutableStateOf<BuiltArtifact?>(null) }
    val project = projects.firstOrNull { it.id == projectId }
    fun runBuild(b: AppBuild) {
        builds = listOf(b) + builds
        NativeRepository.saveBuilds(context, builds)
        pendingBuild = b
        if (token.isBlank()) { tokenDraft = ""; tokenDialog = true; showPublish = false; tab = "builds" }
        else {
            showPublish = false; tab = "builds"
            startRemoteBuild(context, token, b, scope,
                onStage = { building = true; buildStage = it },
                onSuccess = { output -> building = false; downloads = output; if (output.isEmpty()) message = "اكتمل البناء لكن لم يعثر على ملفات APK/AAB." },
                onFailure = { error -> building = false; message = error })
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val files = uris.map { uri ->
                runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                SiteFile(NativeRepository.displayName(context, uri), uri.toString())
            }
            if (createMode) createFiles = (createFiles + files).distinctBy { it.uri }
            else if (projectId != null) {
                projects = projects.map { if (it.id == projectId) it.copy(files = (it.files + files).distinctBy { f -> f.uri }, offline = true) else it }
                NativeRepository.saveProjects(context, projects)
                message = "تمت إضافة ${files.size} ملفاً"
            }
        }
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val build = pendingBuild
        if (uri != null && build != null) scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { val bytes = createProjectZip(context, build); context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("تعذر فتح الملف") } }
            message = if (result.isSuccess) "تم حفظ المشروع ZIP. ارفعه إلى GitHub لبناء APK وAAB." else "تعذر إنشاء ZIP: ${result.exceptionOrNull()?.message ?: "خطأ"}"
        }
    }
    val downloadPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val artifact = activeDownload
        if (uri != null && artifact != null) scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(artifact.bytes) } ?: error("تعذر فتح الملف") } }
            result
                .onSuccess { message = "تم حفظ ${artifact.name}" }
                .onFailure { message = "تعذر حفظ الملف: ${it.message ?: "خطأ"}" }
            downloads = downloads.drop(1); activeDownload = null
        } else if (artifact != null) { downloads = downloads.drop(1); activeDownload = null }
    }
    val inspectorPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { message = withContext(Dispatchers.IO) { inspectPackage(context, uri) } }
    }

    LaunchedEffect(Unit) { delay(1300); splash = false }
    LaunchedEffect(downloads, activeDownload) { if (activeDownload == null && downloads.isNotEmpty()) { activeDownload = downloads.first(); downloadPicker.launch(downloads.first().name) } }
    BackHandler(enabled = showCreate || showPublish || projectId != null || tab != "home") {
        when { showCreate -> showCreate = false; showPublish -> showPublish = false; projectId != null -> projectId = null; else -> tab = "home" }
    }

    AppTheme(dark) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            if (splash) StudioSplash() else Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = { if (!showCreate && !showPublish && projectId == null) StudioBottomBar(tab, builds.size) { tab = it } }
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    when {
                        showCreate -> CreateProjectDialog(
                            files = createFiles,
                            onDismiss = { showCreate = false; createMode = false; createFiles = emptyList() },
                            onPick = { createMode = true; filePicker.launch(arrayOf("text/html", "text/css", "text/javascript", "application/zip", "image/*", "font/*", "application/json")) },
                            onCreate = { name, template ->
                                val fresh = WebProject(UUID.randomUUID().toString(), name.ifBlank { "موقعي" }, "", true, createFiles.ifEmpty { listOf(SiteFile("__template:$template", "")) }, System.currentTimeMillis())
                                projects = listOf(fresh) + projects; NativeRepository.saveProjects(context, projects); projectId = fresh.id; showCreate = false; createMode = false; createFiles = emptyList()
                            }
                        )
                        showPublish && project != null -> PublishScreen(project!!, onBack = { showPublish = false }, onBuild = { runBuild(it) }, onExportZip = { pendingBuild = it; exportPicker.launch("${it.name.replace(Regex("[^A-Za-z0-9_-]"), "_")}-android-project.zip") })
                        project != null -> ProjectScreen(project!!,
                            onBack = { projectId = null },
                            onAddFiles = { createMode = false; filePicker.launch(arrayOf("text/html", "text/css", "text/javascript", "application/zip", "image/*", "font/*", "application/json")) },
                            onBuild = { showPublish = true },
                            onDelete = { projects = projects.filterNot { it.id == projectId }; NativeRepository.saveProjects(context, projects); projectId = null }
                        )
                        tab == "home" -> HomeScreen(projects,
                            onNew = { createFiles = emptyList(); createMode = true; showCreate = true },
                            onCreateUrl = { raw, offline ->
                                val url = raw.trim()
                                if (!(url.startsWith("https://") || url.startsWith("http://"))) message = "أدخل رابطاً يبدأ بـ https:// أو http://"
                                else { val name = Uri.parse(url).host?.removePrefix("www.") ?: "موقعي"; val p = WebProject(UUID.randomUUID().toString(), name, url, offline, emptyList(), System.currentTimeMillis()); projects = listOf(p) + projects; NativeRepository.saveProjects(context, projects); projectId = p.id }
                            },
                            onOpen = { projectId = it.id },
                            onSettings = { tab = "settings" },
                            onInfo = { message = "Web2APK Studio · أنشئ تطبيق Android لموقعك أو ملفات HTML." },
                            onCheck = { message = if (it.startsWith("http")) "صيغة الرابط صحيحة" else "الرابط غير صالح" },
                            onPreview = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } }
                        )
                        tab == "builds" -> BuildsScreen(builds,
                            onExport = { b -> pendingBuild = b; exportPicker.launch("${b.name.replace(Regex("[^A-Za-z0-9_-]"), "_")}-android-project.zip") },
                            onBuild = { runBuild(it) },
                            onDelete = { b -> builds = builds.filterNot { it.id == b.id }; NativeRepository.saveBuilds(context, builds) }
                        )
                        tab == "inspect" -> InspectorScreen(
                            onPick = { inspectorPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "application/zip")) },
                            onSigningInfo = { message = "أنشئ مفتاح إصدار خاصاً في إعدادات GitHub قبل النشر التجاري." }
                        )
                        else -> SettingsScreen(dark,
                            onDark = { dark = !dark; prefs.edit().putBoolean("dark", dark).apply() },
                            onGitHub = { tokenDraft = ""; tokenDialog = true },
                            onClear = { projects = emptyList(); builds = emptyList(); NativeRepository.saveProjects(context, projects); NativeRepository.saveBuilds(context, builds); message = "تم مسح البيانات المحلية" },
                            onInspector = { tab = "inspect" }
                        )
                    }
                }
            }
            if (splash) Unit else if (message.isNotBlank()) {
                LaunchedEffect(message) { delay(3200); message = "" }
                Surface(Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp, start = 16.dp, end = 16.dp), shape = RoundedCornerShape(18.dp), color = Color(0xFF292D33), shadowElevation = 7.dp) { Text(message, color = Color.White, modifier = Modifier.padding(horizontal = 18.dp, vertical = 13.dp), fontSize = 13.sp) }
            }
            if (tokenDialog) GitHubTokenDialog(tokenDraft, { tokenDraft = it }, onDismiss = { tokenDialog = false }, onSave = {
                token = tokenDraft.trim(); GitHubTokenStore.write(context, token); tokenDialog = false
                pendingBuild?.let { b -> startRemoteBuild(context, token, b, scope,
                    onStage = { building = true; buildStage = it },
                    onSuccess = { output -> building = false; downloads = output; if (output.isEmpty()) message = "اكتمل البناء لكن لم يعثر على ملفات APK/AAB." },
                    onFailure = { error -> building = false; message = error }) }
            })
            if (building) AlertDialog(onDismissRequest = { }, confirmButton = { }, title = { Text("جارٍ بناء التطبيق") }, text = { Column { LinearProgressIndicator(Modifier.fillMaxWidth()); Spacer(Modifier.height(14.dp)); Text(buildStage.ifBlank { "بدء البناء…" }) } })
        }
    }
}

@Composable private fun StudioSplash() {
    val transition = rememberInfiniteTransition(label = "brand-pulse")
    val pulse by transition.animateFloat(0.96f, 1.04f, infiniteRepeatable(tween(850, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    Column(Modifier.fillMaxSize().background(Color(0xFFF8FAFD)), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        AppLogo(Modifier.size(84.dp).scale(pulse)); Spacer(Modifier.height(22.dp)); Text("Web2APK", fontSize = 32.sp, color = AppBlueDark, fontWeight = FontWeight.Medium); Spacer(Modifier.height(8.dp)); Text("حوّل موقعك إلى تطبيق Android", color = AppMuted); Spacer(Modifier.height(30.dp)); LinearProgressIndicator(Modifier.width(96.dp), color = AppBlue, trackColor = Color(0xFFDCEEFF))
    }
}

@Composable private fun AppLogo(modifier: Modifier = Modifier, small: Boolean = false) {
    Box(modifier) {
        Box(Modifier.fillMaxSize().padding(end = if (small) 7.dp else 10.dp, bottom = if (small) 5.dp else 7.dp).background(AppRed, RoundedCornerShape(if (small) 11.dp else 18.dp)), contentAlignment = Alignment.Center) {
            if (!small) Icon(Icons.Default.Description, null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
        Box(Modifier.align(Alignment.BottomEnd).size(if (small) 20.dp else 30.dp).background(AppGreen, CircleShape))
    }
}

@Composable private fun StudioBottomBar(tab: String, count: Int, onSelect: (String) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
        listOf(Triple("home", "الرئيسية", Icons.Default.Home), Triple("builds", "البناءات", Icons.Default.Inventory2), Triple("inspect", "الفاحص", Icons.Default.Security)).forEach { (id, label, icon) ->
            NavigationBarItem(selected = tab == id, onClick = { onSelect(id) }, icon = { BadgedBox(badge = { if (id == "builds" && count > 0) Badge { Text(count.toString()) } }) { Icon(icon, null) } }, label = { Text(label) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = AppBlue, indicatorColor = Color(0xFFE9F4FF), selectedTextColor = AppBlueDark))
        }
    }
}

@Composable private fun TopActions(onInfo: () -> Unit, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp), horizontalArrangement = Arrangement.End) {
        IconButton(onClick = onInfo) { Icon(Icons.Default.Info, "معلومات", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f)) }
        IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "الإعدادات", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f)) }
    }
}

@Composable private fun HomeScreen(projects: List<WebProject>, onNew: () -> Unit, onCreateUrl: (String, Boolean) -> Unit, onOpen: (WebProject) -> Unit, onSettings: () -> Unit, onInfo: () -> Unit, onCheck: (String) -> Unit, onPreview: (String) -> Unit) {
    var url by remember { mutableStateOf("") }
    var offline by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopActions(onInfo, onSettings)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { AppLogo(Modifier.size(57.dp)); Spacer(Modifier.width(16.dp)); Text("Web2APK", fontSize = 34.sp, color = AppBlueDark, fontWeight = FontWeight.Medium) }
            Spacer(Modifier.height(23.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onNew, shape = RoundedCornerShape(32.dp), contentPadding = PaddingValues(horizontal = 21.dp, vertical = 12.dp)) { Icon(Icons.Default.AddCircle, null); Spacer(Modifier.width(9.dp)); Text("إنشاء مشروع", fontSize = 17.sp) }
                Spacer(Modifier.width(13.dp)); OutlinedButton(onClick = { }, shape = CircleShape, contentPadding = PaddingValues(15.dp)) { Icon(Icons.Default.Language, "اللغة") }
            }
            Spacer(Modifier.height(27.dp))
            NativeCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("رابط الموقع", fontSize = 19.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onCheck(url) }) { Icon(Icons.Default.Search, null); Spacer(Modifier.width(3.dp)); Text("فحص") }
                    IconButton(onClick = { if (url.isNotBlank()) onPreview(url) }) { Icon(Icons.Default.PlayArrow, "معاينة", tint = AppBlue) }
                }
                Spacer(Modifier.height(7.dp)); Text("الرابط", color = AppBlueDark, fontSize = 14.sp)
                OutlinedTextField(url, { url = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("https://example.com") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), shape = RoundedCornerShape(14.dp))
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("نسخة محلية بدون إنترنت"); Switch(offline, { offline = it }) }
                Button(onClick = { onCreateUrl(url, offline) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(32.dp), contentPadding = PaddingValues(14.dp)) { Icon(Icons.Default.Language, null); Spacer(Modifier.width(8.dp)); Text("إنشاء مشروع من الرابط", fontSize = 16.sp) }
                Text(if (offline) "بعد إنشاء المشروع، أضف ملفات الموقع ليعمل دون إنترنت." else "أنشئ تطبيق Android ثم نزّل مشروعه لبناء APK وAAB عبر GitHub Actions.", color = AppMuted, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 10.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 19.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) { Text("مشاريعي", fontSize = 19.sp, modifier = Modifier.weight(1f)); Icon(Icons.Default.ChevronRight, null, tint = AppMuted) }
            if (projects.isEmpty()) Text("لا توجد مشاريع بعد. ابدأ من رابط موقع أو أنشئ مشروعاً جديداً.", color = AppMuted, modifier = Modifier.fillMaxWidth().padding(22.dp), lineHeight = 22.sp)
            else projects.take(8).chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { NativeProjectTile(it, Modifier.weight(1f), onOpen) }; if (row.size == 1) Spacer(Modifier.weight(1f)) }
                Spacer(Modifier.height(9.dp))
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable private fun NativeCard(content: @Composable ColumnScope.() -> Unit) {
    val container = if (MaterialTheme.colorScheme.background == Color.White) AppGray else MaterialTheme.colorScheme.surface
    Card(shape = RoundedCornerShape(27.dp), colors = CardDefaults.cardColors(containerColor = container), modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(21.dp), content = content) }
}

@Composable private fun NativeProjectTile(project: WebProject, modifier: Modifier = Modifier, onOpen: (WebProject) -> Unit) {
    Card(modifier.clickable { onOpen(project) }, shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = AppGray)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            AppLogo(Modifier.size(38.dp), true); Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) { Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp); Text(if (project.url.isBlank()) "ملفات محلية" else project.url.removePrefix("https://").take(17), maxLines = 1, color = AppMuted, fontSize = 11.sp) }
        }
    }
}

@Composable private fun CreateProjectDialog(files: List<SiteFile>, onDismiss: () -> Unit, onPick: () -> Unit, onCreate: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var template by remember { mutableStateOf("base") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(29.dp),
        containerColor = if (MaterialTheme.colorScheme.background == Color.White) Color(0xFFEAF4FF) else MaterialTheme.colorScheme.surface,
        title = { Row(verticalAlignment = Alignment.CenterVertically) { Text("إنشاء مشروع", modifier = Modifier.weight(1f), fontSize = 23.sp); IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "إغلاق") } } },
        text = { Column(Modifier.fillMaxWidth().heightIn(max = 490.dp).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) { AppLogo(Modifier.size(73.dp)) }
            Text("اسم المشروع", color = AppBlueDark, modifier = Modifier.padding(top = 10.dp))
            OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("موقعي") }, singleLine = true, shape = RoundedCornerShape(14.dp))
            Text("قالب المشروع", color = AppBlueDark, modifier = Modifier.padding(top = 13.dp, bottom = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = template == "base", onClick = { template = "base" }, label = { Text("قالب موقع") }, leadingIcon = { Icon(Icons.Default.Code, null) })
                FilterChip(selected = template == "gallery", onClick = { template = "gallery" }, label = { Text("معرض صور") }, leadingIcon = { Icon(Icons.Default.PhotoLibrary, null) })
            }
            TextButton(onClick = onPick, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.UploadFile, null); Spacer(Modifier.width(6.dp)); Text("استيراد ملفات HTML / ZIP") }
            Text(if (files.isEmpty()) "HTML وCSS وJavaScript والصور. يمكنك اختيار ملفات متعددة." else "تم اختيار ${files.size} ملفاً: ${files.take(3).joinToString { it.name }}", color = AppMuted, fontSize = 12.sp, lineHeight = 18.sp)
        } },
        confirmButton = { Button(onClick = { onCreate(name, template) }, shape = RoundedCornerShape(26.dp)) { Text("إنشاء") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable private fun ProjectScreen(project: WebProject, onBack: () -> Unit, onAddFiles: () -> Unit, onBuild: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "رجوع") }; Column(Modifier.weight(1f)) { Text(project.name, fontSize = 22.sp); Text("مشروع محفوظ على هذا الجهاز", color = AppMuted, fontSize = 12.sp) }; Icon(Icons.Default.MoreVert, null) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            NativeCard {
                Row(verticalAlignment = Alignment.CenterVertically) { Text("ملفات ومصادر", fontSize = 19.sp, modifier = Modifier.weight(1f)); TextButton(onClick = onAddFiles) { Icon(Icons.Default.Add, null); Text("إضافة ملفات") } }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 12.dp)) { Icon(Icons.Default.Language, null, tint = AppBlueDark); Spacer(Modifier.width(12.dp)); Column { Text(project.url.ifBlank { "ملفات HTML محلية" }, maxLines = 2); Text(if (project.offline) "جاهز للعمل دون اتصال عند إضافة ملفات الموقع" else "يتطلب اتصالاً بالإنترنت", color = AppMuted, fontSize = 12.sp) } }
                project.files.forEach { f -> Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Code, null, tint = AppBlueDark); Text(f.name.removePrefix("__template:"), Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis); Icon(Icons.Default.CheckCircle, null, tint = AppGreen) } }
                Spacer(Modifier.height(16.dp)); Button(onClick = onBuild, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) { Icon(Icons.Default.Publish, null); Spacer(Modifier.width(7.dp)); Text("إعداد التطبيق والبناء") }
                Text("تُنشأ ملفات Android على جهازك. ارفع ZIP إلى GitHub للحصول على APK وAAB.", color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 9.dp))
            }
            OutlinedButton(onClick = onDelete, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) { Icon(Icons.Default.DeleteOutline, null); Spacer(Modifier.width(5.dp)); Text("حذف المشروع") }
        }
    }
}

@Composable private fun PublishScreen(project: WebProject, onBack: () -> Unit, onBuild: (AppBuild) -> Unit, onExportZip: (AppBuild) -> Unit) {
    var name by remember(project.id) { mutableStateOf(project.name.substringBefore('.').replaceFirstChar { it.uppercase() }) }
    var packageName by remember(project.id) { mutableStateOf("com.example." + project.name.substringBefore('.').lowercase().filter { it.isLetterOrDigit() }.ifBlank { "myapp" }) }
    var version by remember { mutableStateOf("1.0.0") }; var code by remember { mutableStateOf("1") }
    var homepage by remember(project.id) { mutableStateOf(project.files.firstOrNull { it.name.startsWith("__template:") }?.name ?: "index.html") }; var format by remember { mutableStateOf("both") }; var orientation by remember { mutableStateOf("unspecified") }
    var fullscreen by remember { mutableStateOf(false) }; var hideTitle by remember { mutableStateOf(false) }; var zoom by remember { mutableStateOf(true) }; var javascript by remember { mutableStateOf(true) }; var external by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "رجوع") }; Column(Modifier.weight(1f)) { Text("إعداد التطبيق", fontSize = 21.sp); Text(project.name, color = AppBlueDark, fontSize = 12.sp) }; Icon(Icons.Default.PlayArrow, null, tint = AppBlue) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 17.dp)) {
            NativeCard {
                NativeField("اسم التطبيق", name, { name = it }); NativeField("اسم الحزمة", packageName, { packageName = it }); NativeField("رقم الإصدار", version, { version = it }); NativeField("رمز الإصدار", code, { code = it }, KeyboardType.Number); NativeField("الصفحة الرئيسية", homepage, { homepage = it })
                Text("اتجاه الشاشة", color = AppBlueDark); Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { listOf("unspecified" to "تلقائي", "portrait" to "عمودي", "landscape" to "أفقي").forEach { (v, label) -> FilterChip(orientation == v, { orientation = v }, label = { Text(label) }) } }
            }
            NativeCard {
                Text("صيغة التصدير", color = AppBlueDark); Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) { listOf("apk" to "APK فقط", "aab" to "AAB فقط", "both" to "APK + AAB").forEach { (v, label) -> FilterChip(format == v, { format = v }, label = { Text(label) }) } }
                Spacer(Modifier.height(15.dp)); Text("خيارات التطبيق", color = AppBlueDark, fontWeight = FontWeight.Medium)
                NativeSwitch("ملء الشاشة", fullscreen) { fullscreen = it }; NativeSwitch("إخفاء شريط العنوان", hideTitle) { hideTitle = it }; NativeSwitch("السماح بالتكبير", zoom) { zoom = it }; NativeSwitch("تفعيل JavaScript", javascript) { javascript = it }; NativeSwitch("فتح الروابط الخارجية بالمتصفح", external) { external = it }
            }
            if (error.isNotEmpty()) Text(error, color = Color(0xFFB8343C), modifier = Modifier.padding(9.dp))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 19.dp, vertical = 9.dp)) {
        Button(onClick = {
            if (!packageName.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+"))) { error = "صيغة اسم الحزمة غير صحيحة، مثال: com.example.myapp"; return@Button }
            if (name.isBlank() || !version.matches(Regex("\\d+(\\.\\d+)*")) || (code.toIntOrNull() ?: 0) < 1) { error = "تحقق من اسم التطبيق ورقم الإصدار"; return@Button }
            error = ""; onBuild(AppBuild(UUID.randomUUID().toString(), project.id, name, packageName, version, code.toInt(), homepage, orientation, format, fullscreen, hideTitle, zoom, javascript, external, System.currentTimeMillis(), project.url, project.files))
        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(30.dp), contentPadding = PaddingValues(14.dp)) { Icon(Icons.Default.Build, null); Spacer(Modifier.width(8.dp)); Text("بناء APK / AAB") }
        TextButton(onClick = { if (packageName.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")) && name.isNotBlank()) onExportZip(AppBuild(UUID.randomUUID().toString(), project.id, name, packageName, version, code.toIntOrNull() ?: 1, homepage, orientation, format, fullscreen, hideTitle, zoom, javascript, external, System.currentTimeMillis(), project.url, project.files)) }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("تصدير مشروع ZIP فقط") }
        }
    }
}

@Composable private fun NativeField(label: String, value: String, onValue: (String) -> Unit, keyboard: KeyboardType = KeyboardType.Text) {
    Column(Modifier.padding(bottom = 9.dp)) { Text(label, color = AppBlueDark, fontSize = 13.sp); OutlinedTextField(value, onValue, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = keyboard), shape = RoundedCornerShape(13.dp)) }
}

@Composable private fun NativeSwitch(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f), fontSize = 14.sp); Switch(value, onChange) }
}

@Composable private fun BuildsScreen(builds: List<AppBuild>, onExport: (AppBuild) -> Unit, onBuild: (AppBuild) -> Unit, onDelete: (AppBuild) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 17.dp)) {
        Text("البناءات", fontSize = 30.sp, modifier = Modifier.padding(vertical = 16.dp))
        if (builds.isEmpty()) Column(Modifier.fillMaxWidth().padding(top = 100.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Default.Inventory2, null, tint = AppBlue, modifier = Modifier.size(50.dp)); Spacer(Modifier.height(13.dp)); Text("لا توجد بناءات بعد", fontSize = 20.sp); Text("أنشئ مشروعاً لتجهيز تطبيق Android", color = AppMuted, modifier = Modifier.padding(9.dp)) }
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(13.dp)) { items(builds, key = { it.id }) { b -> NativeCard {
            Row(verticalAlignment = Alignment.CenterVertically) { AppLogo(Modifier.size(43.dp), true); Spacer(Modifier.width(11.dp)); Column(Modifier.weight(1f)) { Text(b.name, fontSize = 18.sp, maxLines = 1); Text(b.packageName, color = AppBlueDark, fontSize = 12.sp, maxLines = 1); Text("v${b.version} · ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(b.created))}", color = AppMuted, fontSize = 11.sp) }; IconButton(onClick = { onDelete(b) }) { Icon(Icons.Default.DeleteOutline, "حذف", tint = AppMuted) } }
            Spacer(Modifier.height(12.dp)); Button(onClick = { onBuild(b) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) { Icon(Icons.Default.Build, null); Spacer(Modifier.width(7.dp)); Text("إعادة بناء APK / AAB") }
            TextButton(onClick = { onExport(b) }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("تصدير مشروع ZIP فقط") }
        } } }
    }
}

@Composable private fun GitHubTokenDialog(value: String, onValue: (String) -> Unit, onDismiss: () -> Unit, onSave: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(onDismissRequest = onDismiss, shape = RoundedCornerShape(25.dp), title = { Text("ربط GitHub للبناء") },
        text = { Column {
            Text("سيُنشأ مستودع خاص لملفات موقعك، ثم يبني GitHub Actions التطبيق ويرجع APK/AAB.", fontSize = 14.sp, lineHeight = 21.sp)
            Spacer(Modifier.height(11.dp)); OutlinedTextField(value, onValue, modifier = Modifier.fillMaxWidth(), label = { Text("GitHub Personal Access Token") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Text("يلزم رمز بصلاحيتَي repo وworkflow. يُحفظ مشفّراً في Android Keystore.", color = AppMuted, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
            TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/tokens/new?scopes=repo,workflow"))) } }) { Text("إنشاء رمز GitHub") }
        } },
        confirmButton = { Button(onClick = onSave, enabled = value.startsWith("ghp_") || value.startsWith("github_pat_")) { Text("حفظ ومتابعة البناء") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } })
}

@Composable private fun InspectorScreen(onPick: () -> Unit, onSigningInfo: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Text("الفاحص", fontSize = 30.sp, modifier = Modifier.padding(vertical = 14.dp))
        NativeCard { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Key, null, tint = AppBlue, modifier = Modifier.size(28.dp)); Spacer(Modifier.width(11.dp)); Text("التوقيع الرقمي", fontSize = 18.sp) }; Text("يتم البناء على GitHub Actions. أضف مفتاح توقيع إصدار خاصاً قبل النشر التجاري.", color = AppMuted, fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.padding(vertical = 13.dp)); OutlinedButton(onClick = onSigningInfo, modifier = Modifier.align(Alignment.End), shape = RoundedCornerShape(28.dp)) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(5.dp)); Text("معلومات المفتاح") } }
        Button(onClick = onPick, modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp), shape = RoundedCornerShape(28.dp), contentPadding = PaddingValues(15.dp)) { Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(8.dp)); Text("فتح APK أو AAB") }
        NativeCard { Text("حدد حزمة Android لاستعراض بنيتها.", color = AppMuted) }
    }
}

@Composable private fun SettingsScreen(dark: Boolean, onDark: () -> Unit, onGitHub: () -> Unit, onClear: () -> Unit, onInspector: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Icon(Icons.Default.Settings, null, tint = AppBlue, modifier = Modifier.padding(top = 27.dp).size(36.dp)); Text("الإعدادات", fontSize = 30.sp, modifier = Modifier.padding(vertical = 16.dp))
        NativeCard { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("الوضع الداكن", fontSize = 17.sp); Text("تغيير مظهر التطبيق", fontSize = 12.sp, color = AppMuted) }; Switch(dark, { onDark() }) } }
        NativeCard { Row(Modifier.fillMaxWidth().clickable(onClick = onClear), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.DeleteSweep, null); Spacer(Modifier.width(13.dp)); Column { Text("مسح البيانات المحلية", fontSize = 17.sp); Text("حذف المشاريع والبناءات المحفوظة", fontSize = 12.sp, color = AppMuted) } } }
        NativeCard { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("GitHub للبناء", fontSize = 17.sp); Text("${if (GitHubTokenStore.read(LocalContext.current).isBlank()) "غير مربوط" else "رمز وصول محفوظ مشفراً"}", fontSize = 12.sp, color = AppMuted) }; TextButton(onClick = onGitHub) { Text("إدارة") } } }
        NativeCard { Row(Modifier.fillMaxWidth().clickable(onClick = onInspector), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Security, null); Spacer(Modifier.width(13.dp)); Column { Text("فاحص الحزم", fontSize = 17.sp); Text("فحص ملفات APK وAAB", fontSize = 12.sp, color = AppMuted) } } }
        NativeCard { Row(verticalAlignment = Alignment.CenterVertically) { AppLogo(Modifier.size(43.dp), true); Spacer(Modifier.width(12.dp)); Column { Text("Web2APK Studio", fontSize = 17.sp); Text("1.2.0 · تطبيق Android أصلي", fontSize = 12.sp, color = AppMuted) } } }
    }
}

private fun xmlEscape(value: String) = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
private fun javaString(value: String) = org.json.JSONObject.quote(value)

internal suspend fun createProjectZip(context: android.content.Context, b: AppBuild): ByteArray {
    val output = ByteArrayOutputStream()
    ZipOutputStream(BufferedOutputStream(output)).use { zip ->
        fun text(path: String, value: String) { zip.putNextEntry(ZipEntry(path)); zip.write(value.toByteArray(Charsets.UTF_8)); zip.closeEntry() }
        val gradleTasks = when (b.format) { "apk" -> "assembleDebug"; "aab" -> "bundleDebug"; else -> "assembleDebug bundleDebug" }
        text("settings.gradle.kts", "pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }\ndependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }\nrootProject.name = \"converted-site\"\ninclude(\":app\")\n")
        text("build.gradle.kts", "plugins { id(\"com.android.application\") version \"8.10.1\" apply false }\n")
        text("gradle.properties", "org.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8\nandroid.useAndroidX=true\n")
        text("app/build.gradle.kts", "plugins { id(\"com.android.application\") }; android { namespace = \"${b.packageName}\"; compileSdk = 35; defaultConfig { applicationId = \"${b.packageName}\"; minSdk = 23; targetSdk = 35; versionCode = ${b.versionCode}; versionName = \"${b.version}\" } }; dependencies { implementation(\"androidx.webkit:webkit:1.12.1\") }\n")
        text("app/src/main/AndroidManifest.xml", "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\"><uses-permission android:name=\"android.permission.INTERNET\"/><application android:theme=\"@android:style/Theme.Material.Light.NoActionBar\" android:label=\"${xmlEscape(b.name)}\" android:usesCleartextTraffic=\"true\"><activity android:name=\".MainActivity\" android:exported=\"true\" android:screenOrientation=\"${b.orientation}\"><intent-filter><action android:name=\"android.intent.action.MAIN\"/><category android:name=\"android.intent.category.LAUNCHER\"/></intent-filter></activity></application></manifest>")
        val sourceFiles = b.files.filter { it.uri.isNotBlank() && !it.name.startsWith("__template:") }
        val useLocal = b.projectUrl.isBlank() || sourceFiles.isNotEmpty()
        val packagePath = b.packageName.replace('.', '/')
        val mainActivity = """package ${b.packageName};
import android.app.*;import android.os.*;import android.webkit.*;import android.content.*;import android.net.*;import androidx.webkit.WebViewAssetLoader;import androidx.webkit.WebViewClientCompat;
public class MainActivity extends Activity{WebView w;public void onCreate(Bundle b){super.onCreate(b);${if (b.fullscreen) "getWindow().setFlags(1024,1024);" else ""}w=new WebView(this);setContentView(w);WebSettings s=w.getSettings();s.setJavaScriptEnabled(${b.javascript});s.setDomStorageEnabled(true);s.setSupportZoom(${b.allowZoom});s.setBuiltInZoomControls(${b.allowZoom});s.setDisplayZoomControls(false);WebViewAssetLoader l=new WebViewAssetLoader.Builder().addPathHandler("/assets/",new WebViewAssetLoader.AssetsPathHandler(this)).build();w.setWebViewClient(new WebViewClientCompat(){public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){return l.shouldInterceptRequest(r.getUrl());}public WebResourceResponse shouldInterceptRequest(WebView v,String u){return l.shouldInterceptRequest(Uri.parse(u));}public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){String u=r.getUrl().toString();${if (b.externalLinks) "if(!u.startsWith(\"https://appassets.androidplatform.net/assets/\")){startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(u)));return true;}" else ""}return false;}});w.loadUrl(${javaString(if (useLocal) "https://appassets.androidplatform.net/assets/site/${b.homepage.ifBlank { "index.html" }}" else b.projectUrl)});}public void onBackPressed(){if(w.canGoBack())w.goBack();else super.onBackPressed();}}
""".trimIndent()
        text("app/src/main/java/$packagePath/MainActivity.java", mainActivity)

        if (useLocal && sourceFiles.isEmpty()) {
            val gallery = b.files.any { it.name == "__template:gallery" }
            val html = if (gallery) "<!doctype html><html lang=\"ar\" dir=\"rtl\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>${xmlEscape(b.name)}</title><style>body{font:18px system-ui;background:#f1f3f7;color:#20242a;text-align:center;padding:15vh 20px}main{max-width:700px;margin:auto}</style><main><h1>معرض الصور</h1><p>أضف صورك وملفاتك لبدء مشروعك.</p></main></html>" else "<!doctype html><html lang=\"ar\" dir=\"rtl\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>${xmlEscape(b.name)}</title><style>body{font:18px system-ui;background:#f4f7fb;text-align:center;padding:19vh 20px;color:#20242a}main{max-width:620px;margin:auto}button{padding:13px 22px;border:0;border-radius:25px;background:#1684ed;color:white;font:inherit}</style><main><h1>مرحباً بك</h1><p>هذا مشروعك الجديد. أضف ملفات الموقع أو عدّل الصفحة.</p><button>ابدأ الآن</button></main></html>"
            text("app/src/main/assets/site/index.html", html)
        } else if (useLocal) {
            sourceFiles.forEach { file ->
                val input = runCatching { context.contentResolver.openInputStream(Uri.parse(file.uri)) }.getOrNull() ?: return@forEach
                if (file.name.endsWith(".zip", true)) {
                    ZipInputStream(input).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val safe = entry.name.replace('\\', '/').split('/').filter { it.isNotBlank() && it != "." && it != ".." }.joinToString("/")
                            if (!entry.isDirectory && safe.isNotBlank()) { zip.putNextEntry(ZipEntry("app/src/main/assets/site/$safe")); zis.copyTo(zip); zip.closeEntry() }
                            zis.closeEntry(); entry = zis.nextEntry
                        }
                    }
                } else input.use { data ->
                    val safeName = file.name.substringAfterLast('/').replace("..", "_")
                    zip.putNextEntry(ZipEntry("app/src/main/assets/site/$safeName")); data.copyTo(zip); zip.closeEntry()
                }
            }
        } else text("app/src/main/assets/site/README.txt", "This app loads ${b.projectUrl}.\n")

        text("README.md", "# ${b.name}\n\nAndroid WebView project generated by Web2APK Studio.\n\nPush this project to GitHub; Actions builds the selected Android packages.\n\nPackage: `${b.packageName}`\n\nThe CI output is debug-signed for testing.\n")
        text(".github/workflows/build.yml", "name: Android packages\non:\n  push:\n    branches: [main, master]\n  workflow_dispatch:\npermissions:\n  contents: read\njobs:\n  build:\n    runs-on: ubuntu-latest\n    steps:\n      - uses: actions/checkout@v4\n      - uses: actions/setup-java@v4\n        with:\n          distribution: temurin\n          java-version: '17'\n      - uses: gradle/actions/setup-gradle@v4\n      - run: gradle $gradleTasks\n      - uses: actions/upload-artifact@v4\n        with:\n          name: converted-app\n          path: |\n            app/build/outputs/apk/debug/*.apk\n            app/build/outputs/bundle/debug/*.aab\n")
    }
    return output.toByteArray()
}

private fun inspectPackage(context: android.content.Context, uri: Uri): String = runCatching {
    val input = context.contentResolver.openInputStream(uri) ?: return "تعذر فتح الملف"
    var count = 0; var manifest = false; var dex = false
    ZipInputStream(input).use { zip -> var entry = zip.nextEntry; while (entry != null) { count++; if (entry.name == "AndroidManifest.xml" || entry.name == "base/manifest/AndroidManifest.xml") manifest = true; if (entry.name.endsWith(".dex")) dex = true; entry = zip.nextEntry } }
    "تم فتح الحزمة · $count ملفاً · ${if (manifest) "بيان Android موجود" else "لا يوجد بيان Android"}${if (dex) " · تحتوي على DEX" else ""}"
}.getOrElse { "تعذر فحص الملف: ${it.message ?: "تنسيق غير مدعوم"}" }
