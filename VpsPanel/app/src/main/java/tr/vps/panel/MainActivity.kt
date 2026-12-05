package tr.vps.panel

import android.Manifest
import android.os.*
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.compose.*
import androidx.work.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

val mint = Color(0xff66dfb8)
val ink = Color(0xff0b1420)
val slate = Color(0xff182638)
val muted = Color(0xffa2b5c7)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val vault = Vault(this)
        val job =
            PeriodicWorkRequestBuilder<HealthWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    androidx.work.Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
        WorkManager.getInstance(this)
            .enqueueUniquePeriodicWork("health", ExistingPeriodicWorkPolicy.KEEP, job)
        setContent {
            MaterialTheme(
                colorScheme =
                    darkColorScheme(
                        primary = mint,
                        background = ink,
                        surface = ink,
                        surfaceVariant = slate,
                        onBackground = Color.White,
                        onSurface = Color.White,
                        onPrimary = ink,
                    )
            ) {
                Panel(vault)
            }
        }
    }
}

@Composable
fun Field(
    label: String,
    value: String,
    secret: Boolean = false,
    multi: Boolean = false,
    update: (String) -> Unit,
) {
    OutlinedTextField(
        value,
        update,
        Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = !multi,
        maxLines = if (multi) 6 else 1,
        visualTransformation =
            if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text),
    )
}

@Composable
fun Heading(s: String) {
    Text(s, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
}

@Composable
fun Note(s: String) {
    Text(s, color = muted, fontSize = 13.sp)
}

@Composable
fun Mono(s: String) {
    Text(s, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = mint)
}

@Composable
fun Scroll(body: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = body,
    )
}

@Composable
fun BoxCard(body: @Composable ColumnScope.() -> Unit) {
    Surface(color = slate, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = body,
        )
    }
}

@Composable
fun Panel(v: Vault) {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    var hosts by remember { mutableStateOf(v.hosts()) }
    Scaffold(
        bottomBar = {
            if (route in listOf("home", "settings"))
                NavigationBar(containerColor = slate) {
                    listOf(Triple("home", "▦", "Sunucular"), Triple("settings", "⚙", "Ayarlar"))
                        .forEach { (r, i, t) ->
                            NavigationBarItem(
                                selected = route == r,
                                onClick = {
                                    nav.navigate(r) {
                                        popUpTo("home")
                                        launchSingleTop = true
                                    }
                                },
                                icon = { Text(i) },
                                label = { Text(t) },
                            )
                        }
                }
        }
    ) { pad ->
        NavHost(nav, "home", Modifier.padding(pad)) {
            composable("home") {
                Dashboard(v, hosts, { nav.navigate("form") }, { nav.navigate("host/" + it.id) })
            }
            composable("settings") { Settings(v) }
            composable("form") {
                Form({ nav.popBackStack() }) { h ->
                    v.save(h)
                    hosts = v.hosts()
                    nav.popBackStack()
                }
            }
            composable("edit/{id}") { entry ->
                hosts
                    .find { it.id == entry.arguments?.getString("id") }
                    ?.let { existing ->
                        Form({ nav.popBackStack() }, existing) { updated ->
                            v.save(updated)
                            hosts = v.hosts()
                            nav.popBackStack()
                        }
                    }
            }
            composable("host/{id}") { entry ->
                hosts
                    .find { it.id == entry.arguments?.getString("id") }
                    ?.let { h ->
                        Detail(
                            v,
                            h,
                            { nav.popBackStack() },
                            { nav.navigate("edit/" + h.id) },
                            { updated ->
                                v.save(updated)
                                hosts = v.hosts()
                            },
                        )
                    }
            }
        }
    }
}

@Composable
fun Dashboard(v: Vault, hosts: List<Host>, add: () -> Unit, open: (Host) -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var dataVersion by remember { mutableIntStateOf(0) }
    DisposableEffect(v) {
        val listener =
            android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key?.startsWith("metrics/") == true || key?.startsWith("alert/") == true)
                    dataVersion++
            }
        v.prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { v.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(hosts, tick, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                busy = true
                hosts.chunked(4).forEach { batch ->
                    coroutineScope { batch.map { async { collect(v, it) } }.awaitAll() }
                }
            } finally {
                busy = false
            }
        }
    }
    Scroll {
        Mono("VPS PANEL")
        Heading("Sunucular")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = add) { Text("+ Sunucu ekle") }
            if (hosts.isNotEmpty())
                OutlinedButton(onClick = { tick++ }, enabled = !busy) {
                    Text(if (busy) "Ölçülüyor…" else "Yenile")
                }
        }
        if (hosts.isEmpty())
            BoxCard {
                Text("İlk sunucunuzu bağlayın", fontWeight = FontWeight.Bold)
                Note("Başlamak için SSH adresini ve sunucunun anahtar parmak izini ekleyin.")
            }
        hosts.forEach { h ->
            val a = remember(h, dataVersion) { v.history(h) }
            val last = a.optJSONObject(a.length() - 1)
            Surface(onClick = { open(h) }, color = slate, shape = RoundedCornerShape(16.dp)) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(h.name, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Note(h.user + "@" + h.address)
                    val ok = last?.optBoolean("ok") == true
                    Text(
                        if (last == null) "Henüz ölçülmedi"
                        else if (ok) "● Çevrim içi" else "● Erişilemiyor",
                        color =
                            if (last == null) muted
                            else if (ok) mint else MaterialTheme.colorScheme.error,
                    )
                    if (ok) Mono("CPU %${last?.optInt("CPU")}    RAM %${last?.optInt("RAM")}")
                    v.prefs
                        .getString("alert/" + h.id, "")
                        ?.takeIf { it.isNotBlank() }
                        ?.let { Note(it) }
                }
            }
        }
    }
}

@Composable
fun Form(back: () -> Unit, existing: Host? = null, save: (Host) -> Unit) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var address by remember { mutableStateOf(existing?.address.orEmpty()) }
    var port by remember { mutableStateOf(existing?.port?.toString() ?: "22") }
    var user by remember { mutableStateOf(existing?.user.orEmpty()) }
    var pin by remember { mutableStateOf(existing?.pin.orEmpty()) }
    var pass by remember { mutableStateOf(existing?.password.orEmpty()) }
    var key by remember { mutableStateOf(existing?.key.orEmpty()) }
    var domain by remember { mutableStateOf(existing?.domain.orEmpty()) }
    var services by remember { mutableStateOf(existing?.services.orEmpty()) }
    var error by remember { mutableStateOf("") }
    Scroll {
        TextButton(onClick = back) { Text("‹ Sunucular") }
        Heading(if (existing == null) "Sunucu ekle" else "Bağlantıyı düzenle")
        Field("Sunucu adı", name) { name = it }
        Field("IP veya alan adı", address) { address = it }
        Field("SSH portu", port) { port = it }
        Field("Kullanıcı adı", user) { user = it }
        Field("SSH parmak izi · SHA256:…", pin) { pin = it }
        Note("Parmak izini VPS sağlayıcınızın konsolundan doğrulayın.")
        Field("Parola veya anahtar parolası", pass, true) { pass = it }
        Field("SSH özel anahtarı (isteğe bağlı)", key, true, true) { key = it }
        Field("TLS takibi için alan adı (isteğe bağlı)", domain) { domain = it }
        Field("Acil durumda durdurulacak servisler", services) { services = it }
        Note("Servis adlarını virgülle ayırın. Örneğin nginx, docker.")
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        Button(
            onClick = {
                val p = port.toIntOrNull() ?: 0
                error =
                    when {
                        name.isBlank() || address.isBlank() || user.isBlank() ->
                            "Ad, adres ve kullanıcı gerekli."
                        p !in 1..65535 -> "Geçerli bir port girin."
                        !Regex("SHA256:[A-Za-z0-9+/]{43}").matches(pin.trim()) ->
                            "SHA256 biçiminde bir SSH parmak izi girin."
                        key.isBlank() && pass.isEmpty() -> "Parola veya özel anahtar girin."
                        !serviceNames(services).all(servicePattern::matches) ->
                            "Servis adı geçersiz."
                        else -> ""
                    }
                if (error.isEmpty())
                    save(
                        Host(
                            name.trim(),
                            address.trim(),
                            p,
                            user.trim(),
                            pin.trim(),
                            pass,
                            key.trim(),
                            domain.trim(),
                            services,
                            existing?.id ?: java.util.UUID.randomUUID().toString(),
                        )
                    )
            }
        ) {
            Text("Sunucuyu kaydet")
        }
    }
}

@Composable
fun Settings(v: Vault) {
    var key by remember { mutableStateOf(v.prefs.getString("gemini", "").orEmpty()) }
    var model by remember {
        mutableStateOf(v.prefs.getString("model", "gemini-2.5-flash").orEmpty())
    }
    var status by remember { mutableStateOf("") }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            status = if (it) "Bildirim izni verildi." else "Bildirim izni kapalı."
        }
    Scroll {
        Mono("VPS PANEL")
        Heading("Ayarlar")
        BoxCard {
            Text("AI Doktor", fontWeight = FontWeight.Bold)
            Field("Gemini API anahtarı", key, true) { key = it }
            Field("Gemini modeli", model) { model = it }
            Button(
                onClick = {
                    v.prefs
                        .edit()
                        .putString("gemini", key.trim())
                        .putString("model", model.trim())
                        .apply()
                    status = "Ayarlar kaydedildi."
                }
            ) {
                Text("Kaydet")
            }
        }
        BoxCard {
            Text("Sağlık bildirimleri")
            Note(
                "Android yaklaşık 15 dakikada bir kaynak kullanımını, SSH erişimini ve sertifika süresini kontrol eder."
            )
            if (Build.VERSION.SDK_INT >= 33)
                OutlinedButton(
                    onClick = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                ) {
                    Text("Bildirim izni ver")
                }
        }
        Note(status)
    }
}
