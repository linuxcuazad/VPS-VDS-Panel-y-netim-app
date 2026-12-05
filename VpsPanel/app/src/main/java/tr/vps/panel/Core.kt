package tr.vps.panel

import android.content.Context
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.jcraft.jsch.*
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

data class Host(
    val name: String,
    val address: String,
    val port: Int,
    val user: String,
    val pin: String,
    val password: String,
    val key: String,
    val domain: String,
    val services: String,
    val id: String = UUID.randomUUID().toString(),
) {
    fun json() =
        JSONObject().apply {
            put("name", name)
            put("address", address)
            put("port", port)
            put("user", user)
            put("pin", pin)
            put("password", password)
            put("key", key)
            put("domain", domain)
            put("services", services)
            put("id", id)
        }
}

class Vault(context: Context) {
    val prefs =
        EncryptedSharedPreferences.create(
            context,
            "vault",
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )

    fun hosts() =
        prefs.all
            .filterKeys { it.startsWith("host/") }
            .values
            .map {
                val j = JSONObject(it as String)
                Host(
                    j.getString("name"),
                    j.getString("address"),
                    j.getInt("port"),
                    j.getString("user"),
                    j.getString("pin"),
                    j.getString("password"),
                    j.getString("key"),
                    j.getString("domain"),
                    j.getString("services"),
                    j.getString("id"),
                )
            }
            .sortedBy { it.name }

    fun save(h: Host) = prefs.edit().putString("host/" + h.id, h.json().toString()).apply()

    fun history(h: Host) = JSONArray(prefs.getString("metrics/" + h.id, "[]"))

    fun append(h: Host, sample: JSONObject) =
        synchronized(lock) {
            val a = history(h)
            while (a.length() >= 60) a.remove(0)
            a.put(sample)
            prefs.edit().putString("metrics/" + h.id, a.toString()).apply()
        }

    companion object {
        private val lock = Any()
    }
}

val servicePattern = Regex("[A-Za-z0-9][A-Za-z0-9@_.-]{0,80}")

fun serviceNames(s: String) = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

fun session(h: Host): Session {
    val j = JSch()
    if (h.key.isNotBlank())
        j.addIdentity(
            "device",
            h.key.toByteArray(),
            null,
            h.password.takeIf { it.isNotEmpty() }?.toByteArray(),
        )
    j.setHostKeyRepository(
        object : HostKeyRepository {
            override fun check(host: String, key: ByteArray): Int {
                val hash =
                    Base64.encodeToString(
                        MessageDigest.getInstance("SHA-256").digest(key),
                        Base64.NO_WRAP or Base64.NO_PADDING,
                    )
                return if (h.pin == "SHA256:" + hash) HostKeyRepository.OK
                else HostKeyRepository.CHANGED
            }

            override fun add(key: HostKey, ui: UserInfo?) {}

            override fun remove(host: String?, type: String?) {}

            override fun remove(host: String?, type: String?, key: ByteArray?) {}

            override fun getKnownHostsRepositoryID() = "Device"

            override fun getHostKey(): Array<HostKey> = emptyArray()

            override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
        }
    )
    return j.getSession(h.user, h.address, h.port).apply {
        setConfig("StrictHostKeyChecking", "yes")
        if (h.key.isBlank()) setPassword(h.password)
        setConfig("PreferredAuthentications", if (h.key.isBlank()) "password" else "publickey")
        timeout = 18000
        try {
            connect(12000)
        } catch (e: Exception) {
            disconnect()
            throw e
        }
    }
}

suspend fun runRemote(h: Host, command: String): String =
    withContext(Dispatchers.IO) {
        val s = session(h)
        try {
            val c = s.openChannel("exec") as ChannelExec
            try {
                c.setCommand(command)
                val output = c.inputStream
                val errors = c.extInputStream
                val buf = ByteArray(4096)
                val result = ByteArrayOutputStream()
                c.connect(8000)
                withTimeout(25000) {
                    while (true) {
                        for (input in listOf(output, errors)) while (input.available() > 0) {
                            val n = input.read(buf, 0, minOf(input.available(), buf.size))
                            if (n <= 0) break
                            require(result.size() + n <= 262144) { "Çıktı sınırı aşıldı." }
                            result.write(buf, 0, n)
                        }
                        if (c.isClosed && output.available() == 0 && errors.available() == 0) break
                        delay(30)
                    }
                }
                val value = result.toString("UTF-8").trim()
                check(c.exitStatus == 0) { value.ifBlank { "Çıkış kodu ${c.exitStatus}" } }
                value
            } finally {
                c.disconnect()
            }
        } finally {
            s.disconnect()
        }
    }

val probe =
    """
export LC_ALL=C
awk '/^cpu /{printf "%.0f %.0f\n", $2+$3+$4+$5+$6+$7+$8+$9, $5+$6;exit}' /proc/stat
sleep 1
awk '/^cpu /{printf "%.0f %.0f\n", $2+$3+$4+$5+$6+$7+$8+$9, $5+$6;exit}' /proc/stat
awk '/^MemTotal:/{m=$2}/^MemAvailable:/{a=$2}/^SwapTotal:/{s=$2}/^SwapFree:/{f=$2} END{printf "%.0f %.0f\n",100*(m-a)/m,s?100*(s-f)/s:0}' /proc/meminfo
df -P / | awk 'NR==2{gsub(/%/,"",$5); print $5}'
"""
        .trimIndent()

suspend fun collect(v: Vault, h: Host): JSONObject {
    val sample = JSONObject().put("time", System.currentTimeMillis())
    try {
        val lines =
            runRemote(h, probe).lines().map { line ->
                line.trim().split(Regex("\\s+")).map { it.toDouble() }
            }
        val delta = lines[1][0] - lines[0][0]
        require(delta > 0) { "CPU örneği geçersiz" }
        sample
            .put("CPU", (100 * (1 - (lines[1][1] - lines[0][1]) / delta)).toInt().coerceIn(0, 100))
            .put("RAM", lines[2][0].toInt())
            .put("Swap", lines[2][1].toInt())
            .put("Disk", lines[3][0].toInt())
            .put("ok", true)
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        sample.put("ok", false).put("error", e.localizedMessage ?: "SSH bağlantı hatası")
    }
    v.append(h, sample)
    return sample
}

suspend fun certificateDays(domain: String): Long =
    withContext(Dispatchers.IO) {
        val factory = javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory
        java.net.Socket().use { raw ->
            raw.connect(java.net.InetSocketAddress(domain, 443), 8000)
            (factory.createSocket(raw, domain, 443, true) as javax.net.ssl.SSLSocket).use { tls ->
                tls.soTimeout = 8000
                tls.sslParameters =
                    tls.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                tls.startHandshake()
                val cert =
                    tls.session.peerCertificates.first() as java.security.cert.X509Certificate
                TimeUnit.MILLISECONDS.toDays(cert.notAfter.time - System.currentTimeMillis())
            }
        }
    }
