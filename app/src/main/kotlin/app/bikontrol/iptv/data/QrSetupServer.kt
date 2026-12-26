package app.bikontrol.iptv.data

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Lightweight embedded HTTP server on port 8899 so users can send Xtream/M3U
 * credentials from their phone or PC instead of typing on a TV remote.
 */
class QrSetupServer(
    private val port: Int = 8899,
    private val onSourceAdded: (IptvSource) -> Unit,
    private val onSubdlKeyAdded: (String) -> Unit,
) {
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    @Volatile
    private var running = false

    val url: String
        get() = "http://${getLocalIpAddress()}:$port"

    fun start() {
        if (running) return
        running = true
        executor.execute {
            try {
                val ss = ServerSocket(port)
                serverSocket = ss
                while (running) {
                    val socket = ss.accept()
                    executor.execute { handleClient(socket) }
                }
            } catch (_: Throwable) {
                // Stopped
            }
        }
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            runCatching {
                s.soTimeout = 5000
                val input = BufferedInputStream(s.getInputStream())
                val headerBytes = ArrayList<Byte>(1024)
                var prev3 = 0; var prev2 = 0; var prev1 = 0
                while (true) {
                    val b = input.read()
                    if (b == -1) break
                    headerBytes.add(b.toByte())
                    if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) break
                    prev3 = prev2; prev2 = prev1; prev1 = b
                    if (headerBytes.size > 16384) break
                }
                val headerText = String(headerBytes.toByteArray(), Charsets.UTF_8)
                val lines = headerText.split("\r\n")
                val requestLine = lines.firstOrNull().orEmpty()
                val parts = requestLine.split(" ")
                val method = parts.getOrNull(0).orEmpty().uppercase()
                val path = parts.getOrNull(1).orEmpty().substringBefore('?')

                var contentLen = 0
                for (l in lines) {
                    if (l.lowercase().startsWith("content-length:")) {
                        contentLen = l.substringAfter(':').trim().toIntOrNull() ?: 0
                    }
                }
                val body = if (contentLen > 0) {
                    val buf = ByteArray(contentLen.coerceAtMost(65536))
                    var read = 0
                    while (read < buf.size) {
                        val n = input.read(buf, read, buf.size - read)
                        if (n <= 0) break
                        read += n
                    }
                    String(buf, 0, read, Charsets.UTF_8)
                } else ""

                val out = s.getOutputStream()
                when {
                    method == "GET" && (path == "/" || path == "/index.html") -> {
                        writeResponse(out, "200 OK", "text/html; charset=utf-8", setupHtmlPage())
                    }
                    method == "POST" && path == "/api/source" -> {
                        val json = JSONObject(body)
                        val name = json.optString("name").trim().ifEmpty { "IPTV Kaynağı" }
                        val type = json.optString("source_type", "xtream").trim()
                        val server = json.optString("server_url").trim()
                        val user = json.optString("username").trim()
                        val pass = json.optString("password").trim()
                        val subdlKey = json.optString("subdl_api_key").trim()

                        if (subdlKey.isNotEmpty()) {
                            onSubdlKeyAdded(subdlKey)
                        }

                        if (server.isEmpty() && subdlKey.isNotEmpty()) {
                            writeResponse(out, "200 OK", "application/json", """{"ok":true,"message":"Subdl API anahtarı TV'ye kaydedildi."}""")
                        } else if (server.isEmpty()) {
                            writeResponse(out, "400 Bad Request", "application/json", """{"ok":false,"message":"Sunucu/M3U URL zorunlu."}""")
                        } else {
                            val src = IptvSource(
                                id = UUID.randomUUID().toString(),
                                name = name,
                                sourceType = if (type == "m3u_url") "m3u_url" else "xtream",
                                serverUrl = server,
                                username = user,
                                password = pass,
                            )
                            onSourceAdded(src)
                            writeResponse(out, "200 OK", "application/json", """{"ok":true,"message":"Kaynak TV'ye gönderildi ve senkronize ediliyor!"}""")
                        }
                    }
                    else -> writeResponse(out, "404 Not Found", "text/plain; charset=utf-8", "Bulunamadı")
                }
            }
        }
    }

    private fun writeResponse(out: OutputStream, status: String, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $status\r\nContent-Type: $contentType\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun setupHtmlPage(): String = """
<!doctype html>
<html lang="tr">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width,initial-scale=1"/>
<title>Bi'IPTV TV Kurulum</title>
<style>
  body{margin:0;padding:24px;font-family:system-ui,sans-serif;background:#080c14;color:#e2e8f0}
  .card{max-width:460px;margin:0 auto;background:#0f172a;border:1px solid #1e293b;border-radius:20px;padding:22px}
  h1{margin:0 0 6px;font-size:20px;color:#22d3ee}
  p{margin:0 0 18px;font-size:13px;color:#94a3b8}
  label{display:block;font-size:12px;font-weight:700;margin:12px 0 5px;color:#cbd5e1}
  input,select{width:100%;box-sizing:border-box;padding:11px 12px;border-radius:12px;border:1px solid #334155;background:#020617;color:#fff;font-size:14px}
  button{margin-top:18px;width:100%;padding:13px;border:0;border-radius:12px;background:linear-gradient(90deg,#10b981,#06b6d4);color:#020617;font-weight:800;font-size:15px;cursor:pointer}
  .msg{margin-top:14px;font-size:13px;font-weight:600;text-align:center}
  .ok{color:#34d399}.err{color:#fb7185}
  .sep{height:1px;background:#1e293b;margin:18px 0}
</style>
</head>
<body>
<div class="card">
  <h1>Bi'IPTV • TV Kurulum</h1>
  <p>IPTV bilgilerinizi telefonunuzdan tek tıkla TCL televizyonunuza gönderin.</p>
  <label>Kaynak Adı</label>
  <input id="name" placeholder="Örn: Ana IPTV"/>
  <label>Tür</label>
  <select id="type" onchange="document.getElementById('xFields').style.display=this.value==='xtream'?'block':'none'">
    <option value="xtream">Xtream Codes API</option>
    <option value="m3u_url">M3U / M3U8 URL</option>
  </select>
  <label>Sunucu / M3U URL</label>
  <input id="server" placeholder="http://sunucu.com:8080"/>
  <div id="xFields">
    <label>Kullanıcı Adı</label>
    <input id="user" placeholder="Xtream kullanıcı adı"/>
    <label>Şifre</label>
    <input id="pass" type="password" placeholder="Xtream şifre"/>
  </div>
  <div class="sep"></div>
  <label>Subdl API Anahtarı (Opsiyonel — Stremio ücretsiz zaten çalışır)</label>
  <input id="subdl" type="password" placeholder="Boş bırakılabilir"/>
  <button onclick="send()">TV'ye Gönder ve Senkronize Et</button>
  <div id="msg" class="msg"></div>
</div>
<script>
async function send(){
  const m=document.getElementById('msg');
  m.textContent='Gönderiliyor...';m.className='msg';
  try{
    const r=await fetch('/api/source',{
      method:'POST',
      headers:{'Content-Type':'application/json'},
      body:JSON.stringify({
        name:document.getElementById('name').value,
        source_type:document.getElementById('type').value,
        server_url:document.getElementById('server').value,
        username:document.getElementById('user').value,
        password:document.getElementById('pass').value,
        subdl_api_key:document.getElementById('subdl').value
      })
    });
    const j=await r.json();
    m.textContent=j.message||'Tamamlandı';
    m.className='msg '+(j.ok?'ok':'err');
  }catch(e){
    m.textContent='Hata: '+e;
    m.className='msg err';
  }
}
</script>
</body>
</html>
""".trimIndent()

    companion object {
        fun getLocalIpAddress(): String {
            runCatching {
                val ifaces = NetworkInterface.getNetworkInterfaces()
                while (ifaces.hasMoreElements()) {
                    val ni = ifaces.nextElement()
                    if (!ni.isUp || ni.isLoopback) continue
                    val addrs = ni.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            return addr.hostAddress ?: continue
                        }
                    }
                }
            }
            return "127.0.0.1"
        }

        fun generateQrBitmap(content: String, sizePx: Int = 360): ImageBitmap {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
                }
            }
            return bmp.asImageBitmap()
        }
    }
}
