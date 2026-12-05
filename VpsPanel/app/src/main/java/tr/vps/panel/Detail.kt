package tr.vps.panel

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
fun Detail(v: Vault, h: Host, back: () -> Unit, edit: () -> Unit, save: (Host) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = expanded) { expanded = false }
    Column(Modifier.fillMaxSize()) {
        if (!expanded) Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = back) { Text("‹ Geri") }
            Text(h.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
            TextButton(onClick = edit) { Text("Düzenle") }
        }
        if (!expanded) ScrollableTabRow(selectedTabIndex = tab, edgePadding = 4.dp) {
            listOf("Genel bakış", "Terminal", "AI Doktor", "Yönetim").forEachIndexed { i, t ->
                Tab(tab == i, { tab = i }, text = { Text(t) })
            }
        }
        when (tab) {
            0 -> Overview(v, h)
            1 -> Terminal(h, expanded) { expanded = !expanded }
            2 -> Doctor(v, h)
            3 -> Operations(h, save)
        }
    }
}

@Composable
fun Overview(v: Vault, h: Host) {
    var history by remember { mutableStateOf(v.history(h)) }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(h, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                collect(v, h)
                history = v.history(h)
                delay(10000)
            }
        }
    }
    val last = history.optJSONObject(history.length() - 1)
    val samples =
        (0 until history.length()).map { history.getJSONObject(it) }.filter { it.optBoolean("ok") }
    Scroll {
        Mono(h.user + "@" + h.address)
        Heading("Genel bakış")
        if (last == null) Note("İlk ölçüm bekleniyor…")
        else if (!last.optBoolean("ok")) Note("SSH kontrolü başarısız · " + last.optString("error"))
        listOf("CPU", "RAM", "Disk", "Swap").forEach { metric ->
            BoxCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(metric)
                    Mono(if (last?.optBoolean("ok") == true) "%" + last.getInt(metric) else "—")
                }
                Canvas(Modifier.fillMaxWidth().height(48.dp)) {
                    fun point(i: Int) =
                        Offset(
                            if (samples.size == 1) size.width / 2
                            else size.width * i / (samples.size - 1),
                            size.height * (1 - samples[i].getInt(metric).coerceIn(0, 100) / 100f),
                        )
                    drawLine(
                        muted.copy(alpha = .2f),
                        Offset(0f, size.height / 2),
                        Offset(size.width, size.height / 2),
                    )
                    for (i in 1 until samples.size) drawLine(mint, point(i - 1), point(i), 3f)
                    if (samples.isNotEmpty()) drawCircle(mint, 3f, point(samples.lastIndex))
                }
            }
        }
    }
}

@Composable
fun Confirm(title: String, detail: String, cancel: () -> Unit, accept: () -> Unit) {
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(title) },
        text = { Text(detail) },
        confirmButton = { Button(onClick = accept) { Text("Onayla ve çalıştır") } },
        dismissButton = { TextButton(onClick = cancel) { Text("Vazgeç") } },
    )
}

val logSources =
    linkedMapOf(
        "Sistem" to "journalctl -n 50 --no-pager -o short-iso",
        "Nginx" to "tail -n 50 /var/log/nginx/error.log",
        "Syslog" to "tail -n 50 /var/log/syslog",
    )

@Composable
fun Doctor(v: Vault, h: Host) {
    var logs by remember { mutableStateOf("") }
    var advice by remember { mutableStateOf<Advice?>(null) }
    var result by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val historyKey = "advice/" + h.id
    var history by
        remember(h.id) { mutableStateOf(org.json.JSONArray(v.prefs.getString(historyKey, "[]"))) }
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun launch(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        result = ""
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                result = e.localizedMessage.orEmpty()
            } finally {
                busy = false
            }
        }
    }
    Scroll {
        Heading("AI Doktor")
        Note("Bir günlük seçin. Gemini’ye göndermeden önce içeriği inceleyip düzenleyebilirsiniz.")
        Row {
            logSources.forEach { (name, cmd) ->
                TextButton(
                    enabled = !busy,
                    onClick = {
                        launch {
                            advice = null
                            logs = ""
                            logs = runRemote(h, cmd).takeLast(16000)
                        }
                    },
                ) {
                    Text(name)
                }
            }
        }
        Field("Gönderilecek günlük", logs, multi = true) {
            logs = it
            advice = null
        }
        Button(
            enabled = !busy && logs.isNotBlank(),
            onClick = {
                val input = logs
                launch {
                    advice = null
                    advice =
                        diagnose(
                            v.prefs.getString("gemini", "").orEmpty(),
                            v.prefs.getString("model", "gemini-2.5-flash").orEmpty(),
                            input,
                        )
                    val past = org.json.JSONArray(history.toString())
                    if (past.length() >= 20) past.remove(0)
                    past.put(
                        JSONObject()
                            .put("summary", advice!!.summary)
                            .put("time", System.currentTimeMillis())
                    )
                    v.prefs.edit().putString(historyKey, past.toString()).apply()
                    history = past
                }
            },
        ) {
            Text("Gemini’ye gönder ve analiz et")
        }
        advice?.let { a ->
            BoxCard {
                Text("Kök neden", fontWeight = FontWeight.Bold)
                Text(a.summary)
                a.command?.let { cmd ->
                    Mono(cmd)
                    OutlinedButton(enabled = !busy, onClick = { confirm = true }) {
                        Text("Düzeltmeyi incele")
                    }
                }
            }
        }
        if (busy) LinearProgressIndicator()
        Note(result)
        if (history.length() > 0) Text("Analiz geçmişi", fontWeight = FontWeight.Bold)
        for (i in history.length() - 1 downTo 0) {
            val item = history.getJSONObject(i)
            BoxCard {
                Note(
                    java.text.DateFormat.getDateTimeInstance()
                        .format(java.util.Date(item.getLong("time")))
                )
                Text(item.getString("summary"))
            }
        }
    }
    if (confirm)
        advice?.command?.let { cmd ->
            Confirm("Düzeltme uygulansın mı?", h.name + "\n" + cmd, { confirm = false }) {
                confirm = false
                launch { result = runRemote(h, cmd).ifBlank { "Komut tamamlandı." } }
            }
        }
}

val inspections =
    linkedMapOf(
        "Docker" to "docker ps -a --format '{{.ID}}  {{.Names}}  {{.Status}}'",
        "Trafik" to
            """for f in /var/log/nginx/access.log /var/log/apache2/access.log /var/log/httpd/access_log; do if test -r "${'$'}f"; then tail -n 30 "${'$'}f"; found=1; fi; done; test "${'$'}found" = 1 || { echo 'Okunabilen erişim günlüğü yok'; exit 1; }""",
        "SSH denetimi" to
            "journalctl -u ssh -u sshd --since '1 day ago' -n 300 --no-pager | awk '/Failed password|Invalid user/{n++; recent[++i%10]=$0} END{print \"Son 300 kayıtta başarısız giriş satırları:\",n+0; for(k=1;k<=10;k++) if(recent[(i+k)%10]) print recent[(i+k)%10]}'",
        "Fail2ban" to "fail2ban-client status sshd",
        "Cron" to "crontab -l; journalctl -u cron -u crond -n 80 --no-pager",
        "Cron hataları" to "journalctl -u cron -u crond -p warning -n 50 --no-pager",
    )

@Composable
fun Operations(h: Host, save: (Host) -> Unit) {
    var output by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf("") }
    var container by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun launch(block: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                output = block().ifBlank { "İşlem tamamlandı." }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                output = e.localizedMessage.orEmpty()
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(selected, h) {
        if (selected == "Trafik")
            while (isActive) {
                try {
                    output = runRemote(h, inspections.getValue("Trafik"))
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    output = e.localizedMessage.orEmpty()
                }
                delay(5000)
            }
    }
    fun inspect(name: String) {
        selected = name
        output = ""
        if (name != "Trafik")
            launch {
                if (name == "TLS") "${h.domain} · ${certificateDays(h.domain)} gün kaldı"
                else runRemote(h, inspections.getValue(name))
            }
    }
    Scroll {
        Heading("Yönetim")
        (inspections.keys.toList() + listOf("TLS")).chunked(3).forEach { group ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                group.forEach { t ->
                    TextButton(
                        enabled = !busy && (t != "TLS" || h.domain.isNotBlank()),
                        onClick = { inspect(t) },
                    ) {
                        Text(t)
                    }
                }
            }
        }
        if (selected == "Docker") {
            Field("Konteyner ID", container) { container = it }
            val valid = container.matches(Regex("[a-f0-9]{12,64}"))
            Row {
                TextButton(
                    enabled = !busy && valid,
                    onClick = { launch { runRemote(h, "docker logs --tail 50 " + container) } },
                ) {
                    Text("Loglar")
                }
                TextButton(
                    enabled = !busy && valid,
                    onClick = { pending = "docker start " + container },
                ) {
                    Text("Başlat")
                }
                TextButton(
                    enabled = !busy && valid,
                    onClick = {
                        launch {
                            runRemote(
                                h,
                                "docker inspect --format 'Yeniden başlatma: {{.RestartCount}} · Durum: {{.State.Status}} · OOM: {{.State.OOMKilled}}' " +
                                    container,
                            )
                        }
                    },
                ) {
                    Text("Çökme bilgisi")
                }
            }
        }
        if (busy) LinearProgressIndicator()
        if (output.isNotBlank()) BoxCard { Mono(output) }
        BoxCard {
            Text("SSH anahtarı", fontWeight = FontWeight.Bold)
            Note(
                "Cihazda RSA 3072 anahtarı üretir ve açık anahtarı bu hesabın authorized_keys dosyasına ekler."
            )
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    selected = "Anahtar"
                    pending = "Anahtar oluştur ve yetkilendir"
                },
            ) {
                Text("Anahtar oluştur")
            }
        }
        BoxCard {
            Text("Acil durum", color = MaterialTheme.colorScheme.error)
            Note(serviceNames(h.services).joinToString().ifBlank { "Tanımlı servis yok." })
            OutlinedButton(
                enabled = !busy && serviceNames(h.services).isNotEmpty(),
                onClick = {
                    selected = "Acil durum"
                    pending = "systemctl stop " + serviceNames(h.services).joinToString(" ")
                },
            ) {
                Text("Servisleri durdur")
            }
        }
    }
    if (pending.isNotEmpty())
        Confirm("İşlemi onaylayın", h.user + "@" + h.address + "\n" + pending, { pending = "" }) {
            val action = pending
            pending = ""
            launch {
                if (action == "Anahtar oluştur ve yetkilendir") {
                    val next = installKey(h)
                    save(next)
                    "Yeni anahtarla SSH bağlantısı doğrulandı."
                } else runRemote(h, action)
            }
        }
}

private suspend fun installKey(h: Host): Host =
    withContext(Dispatchers.IO) {
        val pair = KeyPair.genKeyPair(JSch(), KeyPair.RSA, 3072)
        try {
            val pub = ByteArrayOutputStream()
            val priv = ByteArrayOutputStream()
            pair.writePublicKey(pub, "vps-panel")
            pair.writePrivateKey(priv)
            val line = pub.toString("UTF-8").trim()
            require(line.matches(Regex("ssh-rsa [A-Za-z0-9+/=]+ vps-panel")))
            runRemote(
                h,
                "umask 077 && mkdir -p ~/.ssh && chmod 700 ~/.ssh && printf '\\n%s\\n' '$line' >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys",
            )
            val next = h.copy(key = priv.toString("UTF-8"), password = "")
            session(next).disconnect()
            next
        } finally {
            pair.dispose()
        }
    }
