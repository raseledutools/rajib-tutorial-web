package com.rajibtutorial.ytpremium.chat

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Built-in zero-dependency HTTP server running directly inside the Android APK.
 * Automatically executes the UI & protocol of any uploaded `server.js` or HTML chat file
 * without needing Termux or any `.sh` script.
 */
class EmbeddedChatServer(private val context: Context) {

    private val dataDir = File(context.filesDir, "chat_runtime").apply { mkdirs() }
    private val uploadDir = File(dataDir, "uploads").apply { mkdirs() }
    private val messagesFile = File(dataDir, "messages.json")
    private val activeScriptFile = File(dataDir, "active_server.js")

    private val messages = mutableListOf<JSONObject>()
    private var nextId = 1
    private val seenClients = ConcurrentHashMap<String, Long>()
    private val lock = Any()
    private val random = SecureRandom()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var running = false

    @Volatile
    var currentPort: Int = 3000
        private set

    @Volatile
    var activeScriptName: String = "server.js (Built-in)"
        private set

    private var maxKeep = 200
    private var maxFileBytes = 25L * 1024L * 1024L
    private var cachedPageHtml: String = ""

    private val executor = Executors.newCachedThreadPool()

    private val imgTypes = mapOf(
        "jpg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp"
    )

    init {
        cleanupPartialUploads()
        loadMessagesFromDisk()
        reloadScriptConfiguration()
    }

    private fun cleanupPartialUploads() {
        uploadDir.listFiles()?.forEach { f ->
            if (f.name.endsWith(".part")) f.delete()
        }
    }

    private fun loadMessagesFromDisk() {
        synchronized(lock) {
            messages.clear()
            if (messagesFile.exists()) {
                try {
                    val arr = JSONArray(messagesFile.readText(Charsets.UTF_8))
                    for (i in 0 until arr.length()) {
                        messages.add(arr.getJSONObject(i))
                    }
                } catch (_: Exception) {
                }
            }
            nextId = if (messages.isNotEmpty()) {
                messages.last().optInt("id", messages.size) + 1
            } else {
                1
            }
        }
    }

    private fun saveMessagesToDisk() {
        val snapshot = synchronized(lock) {
            val arr = JSONArray()
            messages.forEach { arr.put(it) }
            arr.toString()
        }
        executor.execute {
            try {
                messagesFile.writeText(snapshot, Charsets.UTF_8)
            } catch (_: Exception) {
            }
        }
    }

    fun installUploadedScript(fileName: String, content: String): Int {
        activeScriptFile.writeText(content, Charsets.UTF_8)
        context.getSharedPreferences("group_chat_servers", Context.MODE_PRIVATE)
            .edit()
            .putString("active_script_name", fileName)
            .apply()
        reloadScriptConfiguration()
        restart(currentPort)
        return currentPort
    }

    fun reloadScriptConfiguration() {
        val prefs = context.getSharedPreferences("group_chat_servers", Context.MODE_PRIVATE)
        val rawScript = if (activeScriptFile.exists()) {
            activeScriptName = prefs.getString("active_script_name", "server.js") ?: "server.js"
            activeScriptFile.readText(Charsets.UTF_8)
        } else {
            activeScriptName = "server.js (Built-in)"
            context.assets.open("server.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }

        // Detect PORT || 3000
        val portMatch = Regex("""PORT\s*\|\|\s*(\d{2,5})""").find(rawScript)
        currentPort = portMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1024, 65535) ?: 3000

        // Detect MAX_KEEP = 200
        val keepMatch = Regex("""MAX_KEEP\s*=\s*(\d+)""").find(rawScript)
        maxKeep = keepMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(10, 5000) ?: 200

        // Extract HTML UI from `const PAGE = `...`;` or raw HTML file
        cachedPageHtml = extractPageHtml(rawScript) ?: run {
            val fallbackJs = context.assets.open("server.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
            extractPageHtml(fallbackJs) ?: "<html><body><h3>Group Chat Server Ready</h3></body></html>"
        }
    }

    private fun extractPageHtml(source: String): String? {
        val trimmed = source.trim()
        if (trimmed.startsWith("<!doctype", ignoreCase = true) || trimmed.startsWith("<html", ignoreCase = true)) {
            return trimmed
        }

        val marker = Regex("""(?:const|let|var)\s+PAGE\s*=\s*`""").find(source) ?: return null
        var i = marker.range.last + 1
        val sb = StringBuilder()
        while (i < source.length) {
            val ch = source[i]
            if (ch == '\\' && i + 1 < source.length) {
                val next = source[i + 1]
                when (next) {
                    '`' -> sb.append('`')
                    '\\' -> sb.append('\\')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    '$' -> sb.append('$')
                    else -> {
                        sb.append(ch)
                        sb.append(next)
                    }
                }
                i += 2
            } else if (ch == '`') {
                return sb.toString()
            } else {
                sb.append(ch)
                i++
            }
        }
        return null
    }

    fun start(port: Int = currentPort) {
        if (running && currentPort == port && serverSocket != null && !serverSocket!!.isClosed) {
            return
        }
        stop()
        currentPort = port
        running = true

        executor.execute {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress("0.0.0.0", port))
                serverSocket = ss

                while (running && !ss.isClosed) {
                    try {
                        val client = ss.accept()
                        executor.execute { handleClient(client) }
                    } catch (_: Exception) {
                        if (!running) break
                    }
                }
            } catch (_: Exception) {
                running = false
            }
        }
    }

    fun restart(port: Int = currentPort) {
        stop()
        start(port)
    }

    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }

    fun clearAllMessages() {
        synchronized(lock) {
            messages.clear()
            nextId = 1
        }
        uploadDir.listFiles()?.forEach { it.delete() }
        saveMessagesToDisk()
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            try {
                sock.soTimeout = 30_000
                val input = BufferedInputStream(sock.getInputStream())
                val output = sock.getOutputStream()

                val headerText = readHeaders(input) ?: return
                val lines = headerText.split("\r\n")
                if (lines.isEmpty()) return

                val requestParts = lines[0].split(" ")
                if (requestParts.size < 2) return
                val method = requestParts[0].uppercase()
                val rawTarget = requestParts[1]

                val headers = mutableMapOf<String, String>()
                for (i in 1 until lines.size) {
                    val idx = lines[i].indexOf(':')
                    if (idx > 0) {
                        val k = lines[i].substring(0, idx).trim().lowercase()
                        val v = lines[i].substring(idx + 1).trim()
                        headers[k] = v
                    }
                }

                val qIdx = rawTarget.indexOf('?')
                val path = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
                val query = if (qIdx >= 0) parseQuery(rawTarget.substring(qIdx + 1)) else emptyMap()

                when {
                    method == "GET" && path == "/" -> {
                        val bytes = cachedPageHtml.toByteArray(Charsets.UTF_8)
                        writeResponse(output, 200, "OK", "text/html; charset=utf-8", bytes)
                    }

                    method == "GET" && path == "/poll" -> {
                        val after = query["after"]?.toIntOrNull() ?: 0
                        val cid = (query["cid"] ?: "").take(30)
                        val now = System.currentTimeMillis()
                        if (cid.isNotEmpty()) seenClients[cid] = now

                        var online = 0
                        val it = seenClients.entries.iterator()
                        while (it.hasNext()) {
                            val entry = it.next()
                            if (now - entry.value > 6000L) it.remove() else online++
                        }

                        val newMsgs = JSONArray()
                        synchronized(lock) {
                            for (m in messages) {
                                if (m.optInt("id", 0) > after) newMsgs.put(m)
                            }
                        }

                        val respJson = JSONObject().apply {
                            put("messages", newMsgs)
                            put("online", online)
                        }
                        writeResponse(
                            output,
                            200,
                            "OK",
                            "application/json; charset=utf-8",
                            respJson.toString().toByteArray(Charsets.UTF_8),
                            mapOf("Cache-Control" to "no-store")
                        )
                    }

                    method == "POST" && path == "/send" -> {
                        val contentLen = headers["content-length"]?.toIntOrNull() ?: 0
                        if (contentLen <= 0 || contentLen > 20_000) {
                            writeResponse(output, 400, "Bad Request", "text/plain", ByteArray(0))
                            return
                        }
                        val bodyBytes = readExactBytes(input, contentLen) ?: return
                        val json = JSONObject(String(bodyBytes, Charsets.UTF_8))
                        val name = json.optString("name", "").trim().take(20)
                        val text = json.optString("text", "").trim().take(1000)
                        if (name.isEmpty() || text.isEmpty()) {
                            writeResponse(output, 400, "Bad Request", "text/plain", ByteArray(0))
                            return
                        }
                        val msg = JSONObject().apply {
                            put("id", synchronized(lock) { nextId++ })
                            put("name", name)
                            put("text", text)
                            put("time", System.currentTimeMillis())
                        }
                        pushMessage(msg)
                        writeResponse(output, 200, "OK", "text/plain", "ok".toByteArray(Charsets.UTF_8))
                    }

                    method == "POST" && path == "/upload" -> {
                        val contentLen = headers["content-length"]?.toLongOrNull() ?: 0L
                        if (contentLen <= 0L) {
                            writeResponse(output, 400, "Bad Request", "text/plain", ByteArray(0))
                            return
                        }
                        if (contentLen > maxFileBytes) {
                            writeResponse(output, 413, "Payload Too Large", "text/plain", "too big".toByteArray())
                            return
                        }

                        val name = (query["name"] ?: "").trim().take(20)
                        val caption = (query["caption"] ?: "").trim().take(1000)
                        val rawFname = (query["fname"] ?: "file")
                            .replace(Regex("""[/\\\x00-\x1f]"""), "_")
                            .trim()
                            .take(100)
                            .ifEmpty { "file" }

                        if (name.isEmpty()) {
                            writeResponse(output, 400, "Bad Request", "text/plain", ByteArray(0))
                            return
                        }

                        val hexId = randomHex8()
                        val tmpFile = File(uploadDir, "$hexId.part")
                        val headBuf = ByteArrayOutputStream()
                        var written = 0L

                        try {
                            FileOutputStream(tmpFile).use { fos ->
                                val buf = ByteArray(8192)
                                while (written < contentLen) {
                                    val toRead = minOf(buf.size.toLong(), contentLen - written).toInt()
                                    val n = input.read(buf, 0, toRead)
                                    if (n <= 0) break
                                    fos.write(buf, 0, n)
                                    if (headBuf.size() < 16) {
                                        val take = minOf(16 - headBuf.size(), n)
                                        headBuf.write(buf, 0, take)
                                    }
                                    written += n
                                }
                            }
                        } catch (e: Exception) {
                            tmpFile.delete()
                            writeResponse(output, 500, "Server Error", "text/plain", ByteArray(0))
                            return
                        }

                        if (written != contentLen || written == 0L) {
                            tmpFile.delete()
                            writeResponse(output, 400, "Bad Request", "text/plain", ByteArray(0))
                            return
                        }

                        val sniffed = sniffImage(headBuf.toByteArray())
                        val isImage = sniffed != null
                        val ext = if (sniffed != null) {
                            sniffed
                        } else {
                            val rawExt = rawFname.substringAfterLast('.', "")
                                .lowercase()
                                .replace(Regex("[^a-z0-9]"), "")
                                .take(8)
                                .ifEmpty { "bin" }
                            if (imgTypes.containsKey(rawExt)) "bin" else rawExt
                        }

                        val storedName = "$hexId.$ext"
                        val finalFile = File(uploadDir, storedName)
                        if (!tmpFile.renameTo(finalFile)) {
                            tmpFile.delete()
                            writeResponse(output, 500, "Server Error", "text/plain", ByteArray(0))
                            return
                        }

                        val fileMeta = JSONObject().apply {
                            put("stored", storedName)
                            put("name", rawFname)
                            put("size", written)
                            put("image", isImage)
                        }
                        val msgId = synchronized(lock) { nextId++ }
                        val msg = JSONObject().apply {
                            put("id", msgId)
                            put("name", name)
                            put("text", caption)
                            put("time", System.currentTimeMillis())
                            put("file", fileMeta)
                        }
                        pushMessage(msg)

                        val resp = JSONObject().apply {
                            put("ok", true)
                            put("id", msgId)
                        }
                        writeResponse(
                            output,
                            200,
                            "OK",
                            "application/json; charset=utf-8",
                            resp.toString().toByteArray(Charsets.UTF_8)
                        )
                    }

                    method == "GET" && path.startsWith("/files/") -> {
                        val fileId = path.removePrefix("/files/")
                        if (!Regex("""^[a-f0-9]{16}\.[a-z0-9]{1,8}$""").matches(fileId)) {
                            writeResponse(output, 404, "Not Found", "text/plain", ByteArray(0))
                            return
                        }
                        val targetFile = File(uploadDir, fileId)
                        if (!targetFile.exists() || !targetFile.isFile) {
                            writeResponse(output, 404, "Not Found", "text/plain", "Not found".toByteArray())
                            return
                        }
                        val ext = fileId.substringAfterLast('.', "")
                        val extraHeaders = mutableMapOf(
                            "Cache-Control" to "public, max-age=31536000, immutable",
                            "X-Content-Type-Options" to "nosniff"
                        )
                        val contentType = if (imgTypes.containsKey(ext)) {
                            imgTypes[ext]!!
                        } else {
                            val origName = synchronized(lock) {
                                messages.firstOrNull {
                                    it.optJSONObject("file")?.optString("stored") == fileId
                                }?.optJSONObject("file")?.optString("name") ?: fileId
                            }
                            val encoded = URLEncoder.encode(origName, "UTF-8").replace("+", "%20")
                            extraHeaders["Content-Disposition"] = "attachment; filename*=UTF-8''$encoded"
                            "application/octet-stream"
                        }
                        streamFileResponse(output, targetFile, contentType, extraHeaders)
                    }

                    else -> {
                        writeResponse(output, 404, "Not Found", "text/plain", "Not found".toByteArray())
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun pushMessage(msg: JSONObject) {
        synchronized(lock) {
            messages.add(msg)
            if (messages.size > maxKeep) {
                val dropCount = messages.size - maxKeep
                for (i in 0 until dropCount) {
                    val dropped = messages.removeAt(0)
                    val stored = dropped.optJSONObject("file")?.optString("stored")
                    if (!stored.isNullOrEmpty() && Regex("""^[a-f0-9]{16}\.[a-z0-9]{1,8}$""").matches(stored)) {
                        File(uploadDir, stored).delete()
                    }
                }
            }
        }
        saveMessagesToDisk()
    }

    private fun readHeaders(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        var state = 0
        while (baos.size() < 32_768) {
            val b = input.read()
            if (b == -1) return null
            baos.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> return baos.toString("UTF-8")
                b == '\r'.code -> 1
                else -> 0
            }
        }
        return null
    }

    private fun readExactBytes(input: BufferedInputStream, length: Int): ByteArray? {
        val out = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val n = input.read(out, offset, length - offset)
            if (n <= 0) return null
            offset += n
        }
        return out
    }

    private fun parseQuery(qs: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        for (pair in qs.split('&')) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            if (idx >= 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                map[k] = v
            } else {
                map[URLDecoder.decode(pair, "UTF-8")] = ""
            }
        }
        return map
    }

    private fun sniffImage(buf: ByteArray): String? {
        if (buf.size >= 3 && buf[0] == 0xFF.toByte() && buf[1] == 0xD8.toByte() && buf[2] == 0xFF.toByte()) {
            return "jpg"
        }
        if (buf.size >= 8 &&
            buf[0] == 0x89.toByte() && buf[1] == 0x50.toByte() &&
            buf[2] == 0x4E.toByte() && buf[3] == 0x47.toByte() &&
            buf[4] == 0x0D.toByte() && buf[5] == 0x0A.toByte() &&
            buf[6] == 0x1A.toByte() && buf[7] == 0x0A.toByte()
        ) {
            return "png"
        }
        if (buf.size >= 6) {
            val head6 = String(buf, 0, 6, Charsets.ISO_8859_1)
            if (head6 == "GIF87a" || head6 == "GIF89a") return "gif"
        }
        if (buf.size >= 12) {
            val riff = String(buf, 0, 4, Charsets.ISO_8859_1)
            val webp = String(buf, 8, 4, Charsets.ISO_8859_1)
            if (riff == "RIFF" && webp == "WEBP") return "webp"
        }
        return null
    }

    private fun randomHex8(): String {
        val bytes = ByteArray(8)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun writeResponse(
        output: OutputStream,
        code: Int,
        statusText: String,
        contentType: String,
        body: ByteArray,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(code).append(' ').append(statusText).append("\r\n")
        sb.append("Content-Type: ").append(contentType).append("\r\n")
        sb.append("Content-Length: ").append(body.size).append("\r\n")
        sb.append("Connection: close\r\n")
        for ((k, v) in extraHeaders) {
            sb.append(k).append(": ").append(v).append("\r\n")
        }
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(Charsets.UTF_8))
        if (body.isNotEmpty()) output.write(body)
        output.flush()
    }

    private fun streamFileResponse(
        output: OutputStream,
        file: File,
        contentType: String,
        extraHeaders: Map<String, String>
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 200 OK\r\n")
        sb.append("Content-Type: ").append(contentType).append("\r\n")
        sb.append("Content-Length: ").append(file.length()).append("\r\n")
        sb.append("Connection: close\r\n")
        for ((k, v) in extraHeaders) {
            sb.append(k).append(": ").append(v).append("\r\n")
        }
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(Charsets.UTF_8))

        FileInputStream(file).use { fis ->
            val buf = ByteArray(8192)
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                output.write(buf, 0, n)
            }
        }
        output.flush()
    }
}
