package com.rajibtutorial.ytpremium.chat

import com.rajibtutorial.ytpremium.R

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.app.AlertDialog
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface

data class ServerItem(
    val id: String,
    var name: String,
    var url: String
)

class ServerActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var serverSpinner: Spinner
    private lateinit var statusDot: View
    private lateinit var chatServer: EmbeddedChatServer

    private val prefs by lazy { getSharedPreferences("group_chat_servers", Context.MODE_PRIVATE) }
    private val servers = mutableListOf<ServerItem>()
    private var selectedIndex = 0
    private var suppressSpinnerCallback = false

    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    private val reqWebFile = 4101
    private val reqImport = 4102

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqWebFile) {
            val callback = filePathCallback
            filePathCallback = null
            if (callback == null) return
            if (resultCode != Activity.RESULT_OK || data == null) {
                callback.onReceiveValue(null)
                return
            }
            val uris = mutableListOf<Uri>()
            val clipData = data.clipData
            if (clipData != null) {
                for (i in 0 until clipData.itemCount) clipData.getItemAt(i)?.uri?.let { uris.add(it) }
            } else {
                data.data?.let { uris.add(it) }
            }
            if (uris.isEmpty()) callback.onReceiveValue(null) else callback.onReceiveValue(uris.toTypedArray())
        } else if (requestCode == reqImport) {
            val uri = data?.data
            if (resultCode == Activity.RESULT_OK && uri != null) handleImportedFile(uri)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_server)

        chatServer = EmbeddedChatServer(applicationContext)
        chatServer.start()

        webView = findViewById(R.id.webView)
        serverSpinner = findViewById(R.id.serverSpinner)
        statusDot = findViewById(R.id.statusDot)

        setDotColor("#F2B84B")
        loadServersFromPrefs()
        setupWebView()
        setupTopBar()

        // Give the embedded server 150ms on first launch to bind socket, then connect
        webView.postDelayed({ connectToSelectedServer() }, 150)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        chatServer.stop()
        super.onDestroy()
    }

    private fun setDotColor(hex: String) {
        val drawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor(hex))
        }
        statusDot.background = drawable
    }

    private fun loadServersFromPrefs() {
        servers.clear()
        val raw = prefs.getString("servers_json", null)
        if (raw != null) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    servers.add(
                        ServerItem(
                            id = obj.optString("id", "srv_$i"),
                            name = obj.optString("name", "Server ${i + 1}"),
                            url = obj.optString("url", "http://127.0.0.1:${chatServer.currentPort}")
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }

        if (servers.isEmpty()) {
            servers.add(ServerItem("srv_1", "Server 1 (Auto APK)", "http://127.0.0.1:${chatServer.currentPort}"))
            servers.add(ServerItem("srv_2", "Server 2 (LAN / Remote)", "http://192.168.0.100:3000"))
            saveServersToPrefs()
        }

        selectedIndex = prefs.getInt("selected_index", 0).coerceIn(0, servers.lastIndex)
    }

    private fun saveServersToPrefs() {
        val arr = JSONArray()
        for (s in servers) {
            val obj = JSONObject()
            obj.put("id", s.id)
            obj.put("name", s.name)
            obj.put("url", s.url)
            arr.put(obj)
        }
        prefs.edit()
            .putString("servers_json", arr.toString())
            .putInt("selected_index", selectedIndex.coerceIn(0, servers.lastIndex))
            .apply()
    }

    private fun setupTopBar() {
        refreshSpinner()

        serverSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (suppressSpinnerCallback) return
                if (position in servers.indices && position != selectedIndex) {
                    selectedIndex = position
                    saveServersToPrefs()
                    connectToSelectedServer()
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        findViewById<Button>(R.id.btnManageServers).setOnClickListener {
            showServerManagerDialog()
        }

        findViewById<ImageButton>(R.id.btnReload).setOnClickListener {
            chatServer.start(chatServer.currentPort)
            connectToSelectedServer()
        }
    }

    private fun refreshSpinner() {
        suppressSpinnerCallback = true
        val labels = servers.map { "${it.name}  •  ${it.url}" }
        val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, labels) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(Color.parseColor("#EEF3F1"))
                v.textSize = 13f
                v.maxLines = 1
                return v
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getDropDownView(position, convertView, parent) as TextView
                v.setTextColor(Color.parseColor("#EEF3F1"))
                v.setBackgroundColor(Color.parseColor("#183437"))
                v.setPadding(28, 24, 28, 24)
                v.textSize = 14f
                return v
            }
        }
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        serverSpinner.adapter = adapter
        serverSpinner.setSelection(selectedIndex.coerceIn(0, servers.lastIndex), false)
        serverSpinner.post { suppressSpinnerCallback = false }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url != null && !url.startsWith("file:///android_asset/")) {
                    setDotColor("#5FD68A")
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    setDotColor("#EF4444")
                    val current = servers.getOrNull(selectedIndex)
                    val encodedName = Uri.encode(current?.name ?: "Server")
                    val encodedUrl = Uri.encode(current?.url ?: "")
                    view?.loadUrl("file:///android_asset/chat_offline.html?name=$encodedName&url=$encodedUrl")
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@ServerActivity.filePathCallback?.onReceiveValue(null)
                this@ServerActivity.filePathCallback = filePathCallback

                val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    if (fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                }
                val chooser = Intent.createChooser(contentIntent, "ফাইল বা ছবি নির্বাচন করুন")
                return try {
                    startActivityForResult(chooser, reqWebFile)
                    true
                } catch (e: Exception) {
                    this@ServerActivity.filePathCallback = null
                    Toast.makeText(this@ServerActivity, "ফাইল পিকার খোলা যায়নি", Toast.LENGTH_SHORT).show()
                    false
                }
            }
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val request = DownloadManager.Request(Uri.parse(url))
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val cookies = CookieManager.getInstance().getCookie(url)
                if (cookies != null) request.addRequestHeader("Cookie", cookies)
                request.addRequestHeader("User-Agent", userAgent)
                request.setTitle(fileName)
                request.setDescription("ফাইল ডাউনলোড হচ্ছে...")
                request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)

                val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.enqueue(request)
                Toast.makeText(this, "ডাউনলোড শুরু হয়েছে: $fileName", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "ডাউনলোড ব্যর্থ: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun normalizeUrl(raw: String): String {
        var u = raw.trim()
        if (u.isEmpty()) return "http://127.0.0.1:${chatServer.currentPort}"
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            u = if (u.startsWith("localhost") || u.startsWith("127.") || u.startsWith("192.168.") || u.startsWith("10.")) {
                "http://$u"
            } else {
                "https://$u"
            }
        }
        return u.trimEnd('/')
    }

    private fun connectToSelectedServer() {
        val current = servers.getOrNull(selectedIndex) ?: return
        val targetUrl = normalizeUrl(current.url)
        if (targetUrl.startsWith("http://127.0.0.1:") || targetUrl.startsWith("http://localhost:")) {
            val port = targetUrl.substringAfterLast(':').substringBefore('/').toIntOrNull() ?: chatServer.currentPort
            chatServer.start(port)
        }
        setDotColor("#F2B84B")
        webView.loadUrl(targetUrl)
    }

    private fun showServerManagerDialog() {
        val lanIp = getDeviceLanIp()
        val lanInfo = if (lanIp != null) "http://$lanIp:${chatServer.currentPort}" else "Wi-Fi / Hotspot চালু নেই"

        val options = arrayOf(
            "📂 ফাইল আপলোড করুন (server.js / HTML — অটো চালু হবে)",
            "➕ নতুন সার্ভার অ্যাড করুন (Server ${servers.size + 1})",
            "✏️ বর্তমান সার্ভার এডিট করুন (${servers[selectedIndex].name})",
            "📡 এই ফোনের LAN সার্ভার IP কপি করুন ($lanInfo)",
            "🧹 চ্যাট মেসেজ হিস্ট্রি ক্লিয়ার করুন",
            "🗑️ বর্তমান সার্ভার মুছুন"
        )

        AlertDialog.Builder(this)
            .setTitle("সক্রিয় ফাইল: ${chatServer.activeScriptName}")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> launchImportServerFilePicker()
                    1 -> showAddOrEditServerDialog(editIndex = null)
                    2 -> showAddOrEditServerDialog(editIndex = selectedIndex)
                    3 -> {
                        if (lanIp != null) {
                            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("Server URL", lanInfo))
                            Toast.makeText(this, "কপি হয়েছে: $lanInfo", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(this, "অন্য ফোন কানেক্ট করতে Wi-Fi বা Hotspot চালু করুন", Toast.LENGTH_LONG).show()
                        }
                    }
                    4 -> {
                        chatServer.clearAllMessages()
                        connectToSelectedServer()
                        Toast.makeText(this, "সব মেসেজ মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
                    }
                    5 -> deleteCurrentServer()
                }
            }
            .setNegativeButton("বন্ধ করুন", null)
            .show()
    }

    private fun showAddOrEditServerDialog(editIndex: Int?) {
        val isEdit = editIndex != null
        val existing = if (isEdit) servers[editIndex!!] else null

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(52, 32, 52, 16)
        }

        val nameInput = EditText(this).apply {
            hint = "সার্ভারের নাম (যেমন: Server ${servers.size + 1})"
            setText(existing?.name ?: "Server ${servers.size + 1}")
        }

        val urlInput = EditText(this).apply {
            hint = "সার্ভার URL (যেমন: http://192.168.1.5:3000 বা https://...)"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setText(existing?.url ?: "")
        }

        val helperText = TextView(this).apply {
            text = "টিপস: এই ফোনের বিল্ট-ইন অটো সার্ভারের জন্য http://127.0.0.1:${chatServer.currentPort} এবং অন্য ফোনের সার্ভারের জন্য সেটির LAN IP বা ডোমেইন দিন।"
            textSize = 12f
            setPadding(0, 16, 0, 0)
        }

        layout.addView(nameInput)
        layout.addView(urlInput)
        layout.addView(helperText)

        AlertDialog.Builder(this)
            .setTitle(if (isEdit) "সার্ভার এডিট করুন" else "নতুন সার্ভার যোগ করুন")
            .setView(layout)
            .setPositiveButton("সেভ ও কানেক্ট") { _, _ ->
                val name = nameInput.text.toString().trim().ifEmpty { "Server ${servers.size + 1}" }
                val url = normalizeUrl(urlInput.text.toString())
                if (isEdit) {
                    servers[editIndex!!].name = name
                    servers[editIndex].url = url
                    selectedIndex = editIndex
                } else {
                    servers.add(ServerItem("srv_${System.currentTimeMillis()}", name, url))
                    selectedIndex = servers.lastIndex
                }
                saveServersToPrefs()
                refreshSpinner()
                connectToSelectedServer()
                Toast.makeText(this, "$name সেভ হয়েছে", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    private fun deleteCurrentServer() {
        if (servers.size <= 1) {
            Toast.makeText(this, "কমপক্ষে ১টি সার্ভার থাকতে হবে", Toast.LENGTH_SHORT).show()
            return
        }
        val removedName = servers[selectedIndex].name
        servers.removeAt(selectedIndex)
        selectedIndex = 0
        saveServersToPrefs()
        refreshSpinner()
        connectToSelectedServer()
        Toast.makeText(this, "$removedName মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
    }

    private fun launchImportServerFilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            startActivityForResult(intent, reqImport)
        } catch (e: Exception) {
            Toast.makeText(this, "ফাইল ম্যানেজার খোলা যায়নি", Toast.LENGTH_SHORT).show()
        }
    }

    private fun getFileNameFromUri(uri: Uri): String {
        var name = "server.js"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                name = cursor.getString(idx) ?: name
            }
        }
        return name
    }

    private fun handleImportedFile(uri: Uri) {
        try {
            val fileName = getFileNameFromUri(uri)
            val content = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: return

            val isServerOrHtml = fileName.endsWith(".js", ignoreCase = true) ||
                fileName.endsWith(".html", ignoreCase = true) ||
                fileName.endsWith(".htm", ignoreCase = true) ||
                content.contains("const PAGE") ||
                content.contains("http.createServer") ||
                content.contains("<html", ignoreCase = true)

            if (isServerOrHtml) {
                // Install and auto-start the uploaded server file inside the APK immediately
                val activePort = chatServer.installUploadedScript(fileName, content)
                val localUrl = "http://127.0.0.1:$activePort"

                val existingLocalIdx = servers.indexOfFirst {
                    it.id == "srv_1" || it.url.startsWith("http://127.0.0.1:") || it.url.startsWith("http://localhost:")
                }
                if (existingLocalIdx >= 0) {
                    servers[existingLocalIdx].name = "Server 1 ($fileName)"
                    servers[existingLocalIdx].url = localUrl
                    selectedIndex = existingLocalIdx
                } else {
                    servers.add(0, ServerItem("srv_1", "Server 1 ($fileName)", localUrl))
                    selectedIndex = 0
                }
            }

            // Also import any external server URLs present in the file (excluding dummy 'http://x')
            val urlRegex = Regex("https?://[a-zA-Z0-9.-]+(?::\\d+)?(?:/[^\\s\"'`<>)]*)?")
            val foundUrls = urlRegex.findAll(content)
                .map { it.value.trimEnd('/', ',', ';') }
                .filter { it != "http://x" && !it.contains("api.") }
                .distinct()
                .toList()

            for (u in foundUrls) {
                if (servers.none { it.url.equals(u, ignoreCase = true) }) {
                    val idx = servers.size + 1
                    servers.add(ServerItem("srv_${System.currentTimeMillis()}_$idx", "Server $idx", u))
                    if (!isServerOrHtml) selectedIndex = servers.lastIndex
                }
            }

            saveServersToPrefs()
            refreshSpinner()

            // Wait briefly for server restart, then auto-load in WebView
            webView.postDelayed({ connectToSelectedServer() }, 200)

            Toast.makeText(
                this,
                "✅ $fileName আপলোড হয়েছে এবং অটো চালু হয়েছে!",
                Toast.LENGTH_LONG
            ).show()

        } catch (e: Exception) {
            Toast.makeText(this, "ফাইল লোড করতে সমস্যা হয়েছে: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun getDeviceLanIp(): String? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                for (addr in intf.inetAddresses) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val ip = addr.hostAddress
                        if (!ip.isNullOrEmpty()) return ip
                    }
                }
            }
        } catch (_: Exception) {
        }
        return null
    }
}
