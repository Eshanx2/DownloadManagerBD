package com.eshan.dlmanager

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayInputStream

class MainActivity : Activity() {

    private class Tab(val web: WebView, val incognito: Boolean) {
        var title: String = "নতুন ট্যাব"
        var url: String = ""
    }

    private val tabs = ArrayList<Tab>()
    private var current = 0

    private lateinit var etAddress: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var container: FrameLayout
    private lateinit var fullscreen: FrameLayout
    private lateinit var btnTabs: Button

    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null

    @Volatile
    private var adblockOn = true
    private var nightOn = false
    private var desktopOn = false

    private val desktopUa =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    // বিজ্ঞাপন দেখানো সার্ভার, এগুলোর অনুরোধ আটকে দেওয়া হয়
    private val adHosts = listOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "adnxs.com", "taboola.com", "outbrain.com",
        "popads.net", "propellerads.com", "adsterra.com", "exoclick.com",
        "pubmatic.com", "rubiconproject.com", "criteo.com", "amazon-adsystem.com",
        "moatads.com", "adsafeprotected.com", "mgid.com", "revcontent.com",
        "popcash.net", "hilltopads.net", "adcash.com", "trafficjunky.net",
        "clickadu.com", "onclickads.net"
    )

    private val nightOnJs = """
        (function(){
          var s=document.getElementById('__night');
          if(!s){
            s=document.createElement('style');
            s.id='__night';
            s.innerHTML='html{filter:invert(1) hue-rotate(180deg)!important;background:#fff} img,video,picture,canvas,iframe{filter:invert(1) hue-rotate(180deg)!important}';
            (document.head||document.documentElement).appendChild(s);
          }
        })();
    """.trimIndent()

    private val nightOffJs = """
        (function(){
          var s=document.getElementById('__night');
          if(s){s.parentNode.removeChild(s);}
        })();
    """.trimIndent()

    // ---------- ব্রাউজারের ক্লায়েন্ট ----------

    private val webClient = object : WebViewClient() {

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val u = request?.url ?: return false
            val scheme = u.scheme?.lowercase() ?: return false
            if (scheme == "http" || scheme == "https") return false
            if (scheme == "javascript" || scheme == "about" || scheme == "data" || scheme == "blob") return false
            if (scheme == "tel" || scheme == "mailto" || scheme == "sms" || scheme == "whatsapp") {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, u))
                } catch (e: Exception) {
                    toast("এই লিংক খোলার মতো অ্যাপ নেই")
                }
            }
            return true
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            if (adblockOn) {
                val host = request?.url?.host?.lowercase() ?: return null
                if (adHosts.any { host == it || host.endsWith(".$it") }) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
            }
            return null
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            val tab = tabOf(view) ?: return
            if (url != null && url.startsWith("http") && !isHome(url)) tab.url = url
            if (tab === tabs[current]) {
                updateAddress(tab)
                progressBar.progress = 0
                progressBar.visibility = View.VISIBLE
            }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            val tab = tabOf(view) ?: return
            val u = url ?: ""
            if (isHome(u)) {
                tab.url = ""
                tab.title = "নতুন ট্যাব"
            } else if (u.startsWith("http")) {
                tab.url = u
                val t = view?.title
                if (!t.isNullOrBlank()) tab.title = t
                if (!tab.incognito) Store.addHistory(this@MainActivity, tab.title, u)
            }
            if (nightOn && view != null) applyNight(view, true)
            if (tab === tabs[current]) {
                updateAddress(tab)
                progressBar.visibility = View.GONE
            }
        }

        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
            if (request?.isForMainFrame == true) {
                view?.loadDataWithBaseURL(null, StartPage.ERROR_HTML, "text/html", "utf-8", null)
            }
        }
    }

    private val chromeClient = object : WebChromeClient() {

        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            val tab = tabOf(view) ?: return
            if (tab === tabs[current]) {
                progressBar.progress = newProgress
                progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            val tab = tabOf(view) ?: return
            if (!title.isNullOrBlank() && !isHome(view?.url ?: "") && !title.startsWith("data:")) {
                tab.title = title
            }
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (view == null) return
            if (customView != null) {
                callback?.onCustomViewHidden()
                return
            }
            customView = view
            customCallback = callback
            fullscreen.addView(view, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            fullscreen.visibility = View.VISIBLE
            setFullscreenMode(true)
        }

        override fun onHideCustomView() {
            hideCustomView()
        }
    }

    // ---------- জীবনচক্র ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        etAddress = findViewById(R.id.etAddress)
        progressBar = findViewById(R.id.progressTop)
        container = findViewById(R.id.webContainer)
        fullscreen = findViewById(R.id.fullscreenContainer)
        btnTabs = findViewById(R.id.btnTabs)

        adblockOn = Store.getBool(this, "adblock", true)
        nightOn = Store.getBool(this, "night", false)
        desktopOn = Store.getBool(this, "desktop", false)

        etAddress.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER &&
                event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_GO || enter) {
                go()
                true
            } else {
                false
            }
        }

        findViewById<Button>(R.id.btnReload).setOnClickListener { reload() }
        findViewById<Button>(R.id.btnBack).setOnClickListener {
            val w = tabs[current].web
            if (w.canGoBack()) w.goBack()
        }
        findViewById<Button>(R.id.btnForward).setOnClickListener {
            val w = tabs[current].web
            if (w.canGoForward()) w.goForward()
        }
        findViewById<Button>(R.id.btnHome).setOnClickListener { loadHome(tabs[current].web) }
        btnTabs.setOnClickListener { showTabs() }
        findViewById<Button>(R.id.btnMenu).setOnClickListener { showMenu() }

        askPermissions()
        newTab(urlFromIntent(intent), false)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        val url = urlFromIntent(intent)
        if (url != null) newTab(url, false)
    }

    override fun onResume() {
        super.onResume()
        if (tabs.isNotEmpty()) tabs[current].web.onResume()
    }

    override fun onPause() {
        super.onPause()
        if (tabs.isNotEmpty()) tabs[current].web.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        for (t in tabs) {
            (t.web.parent as? ViewGroup)?.removeView(t.web)
            t.web.destroy()
        }
        tabs.clear()
        super.onDestroy()
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (customView != null) {
            hideCustomView()
            return
        }
        val t = tabs[current]
        if (t.web.canGoBack()) {
            t.web.goBack()
        } else if (tabs.size > 1) {
            closeCurrentTab()
        } else {
            super.onBackPressed()
        }
    }

    // ---------- অনুমতি ----------

    private fun askPermissions() {
        val need = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            need.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (!Downloader.hasStoragePermission(this)) {
            need.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 1)
    }

    // ---------- ট্যাব ----------

    private fun tabOf(view: WebView?): Tab? = tabs.firstOrNull { it.web === view }

    private fun isHome(url: String): Boolean = url.startsWith(StartPage.BASE)

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(incognito: Boolean): WebView {
        val web = WebView(this)
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.setSupportMultipleWindows(false)
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        if (incognito) s.cacheMode = WebSettings.LOAD_NO_CACHE
        if (desktopOn) s.userAgentString = desktopUa

        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)

        web.webViewClient = webClient
        web.webChromeClient = chromeClient
        web.setDownloadListener { url, ua, cd, mime, len ->
            confirmDownload(url, ua, cd, mime, len)
        }
        return web
    }

    private fun newTab(url: String?, incognito: Boolean) {
        val web = createWebView(incognito)
        val tab = Tab(web, incognito)
        tabs.add(tab)
        switchTo(tabs.size - 1)
        if (url == null) loadHome(web) else web.loadUrl(url)
    }

    private fun switchTo(index: Int) {
        current = index
        val t = tabs[index]
        container.removeAllViews()
        (t.web.parent as? ViewGroup)?.removeView(t.web)
        container.addView(t.web, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        t.web.onResume()
        updateAddress(t)
        progressBar.visibility = View.GONE
        btnTabs.text = bn("ট্যাব ${tabs.size}")
        if (nightOn) applyNight(t.web, true)
    }

    private fun closeCurrentTab() {
        val i = current
        val t = tabs.removeAt(i)
        container.removeView(t.web)
        t.web.destroy()
        if (tabs.isEmpty()) {
            newTab(null, false)
        } else {
            switchTo(minOf(i, tabs.size - 1))
        }
    }

    private fun showTabs() {
        val labels = ArrayList<String>()
        for ((i, t) in tabs.withIndex()) {
            val mark = if (i == current) "● " else "   "
            val inc = if (t.incognito) "[ইনকগনিটো] " else ""
            labels.add(mark + inc + t.title)
        }
        labels.add("+ নতুন ট্যাব")
        labels.add("× বর্তমান ট্যাব বন্ধ করুন")

        AlertDialog.Builder(this)
            .setTitle(bn("ট্যাব (${tabs.size})"))
            .setItems(labels.toTypedArray()) { _, which ->
                when {
                    which < tabs.size -> switchTo(which)
                    which == tabs.size -> newTab(null, false)
                    else -> closeCurrentTab()
                }
            }
            .show()
    }

    // ---------- ঠিকানা ও নেভিগেশন ----------

    private fun updateAddress(tab: Tab) {
        if (!etAddress.hasFocus()) etAddress.setText(tab.url)
    }

    private fun normalize(input: String): String {
        val s = input.trim()
        return when {
            s.startsWith("http://") || s.startsWith("https://") -> s
            s.contains(' ') || !s.contains('.') -> "https://www.google.com/search?q=" + Uri.encode(s)
            else -> "https://$s"
        }
    }

    private fun go() {
        val input = etAddress.text.toString().trim()
        if (input.isEmpty()) return
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etAddress.windowToken, 0)
        etAddress.clearFocus()
        tabs[current].web.loadUrl(normalize(input))
    }

    private fun reload() {
        val t = tabs[current]
        val shown = t.web.url ?: ""
        if (t.url.isNotEmpty() && !shown.startsWith("http")) {
            t.web.loadUrl(t.url)
        } else {
            t.web.reload()
        }
    }

    private fun loadHome(web: WebView) {
        web.loadDataWithBaseURL(StartPage.BASE, StartPage.HTML, "text/html", "utf-8", null)
    }

    private fun urlFromIntent(i: Intent?): String? {
        return when (i?.action) {
            Intent.ACTION_VIEW -> i?.dataString?.takeIf { it.startsWith("http") }
            Intent.ACTION_SEND -> i?.getStringExtra(Intent.EXTRA_TEXT)?.let { t ->
                Regex("https?://\\S+").find(t)?.value ?: normalize(t)
            }
            else -> null
        }
    }

    private fun hideCustomView() {
        val v = customView ?: return
        fullscreen.removeView(v)
        fullscreen.visibility = View.GONE
        customCallback?.onCustomViewHidden()
        customView = null
        customCallback = null
        setFullscreenMode(false)
    }

    @Suppress("DEPRECATION")
    private fun setFullscreenMode(on: Boolean) {
        window.decorView.systemUiVisibility = if (on) {
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        } else {
            View.SYSTEM_UI_FLAG_VISIBLE
        }
    }

    // ---------- নাইট মোড ----------

    private fun applyNight(web: WebView, on: Boolean) {
        web.evaluateJavascript(if (on) nightOnJs else nightOffJs, null)
    }

    // ---------- ডাউনলোড ----------

    private fun confirmDownload(url: String, ua: String?, cd: String?, mime: String?, len: Long) {
        if (!(url.startsWith("http://") || url.startsWith("https://"))) {
            toast("এই ধরনের ডাউনলোড সমর্থিত নয়")
            return
        }
        val name = URLUtil.guessFileName(url, cd, mime)
        val size = if (len > 0) "\nসাইজ: " + sizeText(len) else ""

        AlertDialog.Builder(this)
            .setTitle("ডাউনলোড করবেন?")
            .setMessage(name + size)
            .setPositiveButton("ডাউনলোড") { _, _ ->
                val cookie = CookieManager.getInstance().getCookie(url)
                val err = Downloader.start(this, url, name, ua, cookie, tabs[current].url)
                if (err != null) {
                    toast(err)
                    if (!Downloader.hasStoragePermission(this)) askPermissions()
                } else {
                    toast("ডাউনলোড শুরু হয়েছে। মেনু থেকে \"আমার ডাউনলোড\" দেখুন।")
                }
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    // ---------- মেনু ----------

    private fun onOff(b: Boolean) = if (b) "চালু" else "বন্ধ"

    private fun showMenu() {
        val labels = arrayOf(
            "নতুন ট্যাব",
            "নতুন ইনকগনিটো ট্যাব (হিস্ট্রি সেভ হয় না)",
            "এই পেজ বুকমার্ক করুন",
            "বুকমার্ক তালিকা",
            "হিস্ট্রি",
            "আমার ডাউনলোড",
            "নাইট মোড: " + onOff(nightOn),
            "ডেস্কটপ সাইট: " + onOff(desktopOn),
            "বিজ্ঞাপন আটকানো: " + onOff(adblockOn),
            "পেজ শেয়ার করুন",
            "ব্রাউজিং ডাটা মুছুন"
        )
        AlertDialog.Builder(this)
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> newTab(null, false)
                    1 -> newTab(null, true)
                    2 -> addBookmark()
                    3 -> showEntries("বুকমার্ক (মুছতে চেপে ধরুন)", "bookmarks")
                    4 -> showEntries("হিস্ট্রি (মুছতে চেপে ধরুন)", "history")
                    5 -> startActivity(Intent(this, DownloadsActivity::class.java))
                    6 -> toggleNight()
                    7 -> toggleDesktop()
                    8 -> toggleAdblock()
                    9 -> sharePage()
                    10 -> confirmClearData()
                }
            }
            .show()
    }

    private fun addBookmark() {
        val t = tabs[current]
        if (t.url.isEmpty()) {
            toast("এই পেজ বুকমার্ক করা যাবে না")
            return
        }
        if (Store.addBookmark(this, t.title, t.url)) {
            toast("বুকমার্ক করা হয়েছে")
        } else {
            toast("এটা আগেই বুকমার্ক করা আছে")
        }
    }

    private fun toggleNight() {
        nightOn = !nightOn
        Store.setBool(this, "night", nightOn)
        applyNight(tabs[current].web, nightOn)
        toast("নাইট মোড " + onOff(nightOn))
    }

    private fun toggleDesktop() {
        desktopOn = !desktopOn
        Store.setBool(this, "desktop", desktopOn)
        for (t in tabs) {
            t.web.settings.userAgentString = if (desktopOn) desktopUa else null
        }
        reload()
        toast("ডেস্কটপ সাইট " + onOff(desktopOn))
    }

    private fun toggleAdblock() {
        adblockOn = !adblockOn
        Store.setBool(this, "adblock", adblockOn)
        reload()
        toast("বিজ্ঞাপন আটকানো " + onOff(adblockOn))
    }

    private fun sharePage() {
        val t = tabs[current]
        if (t.url.isEmpty()) {
            toast("শেয়ার করার মতো পেজ নেই")
            return
        }
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, t.url)
        startActivity(Intent.createChooser(send, "শেয়ার করুন"))
    }

    private fun confirmClearData() {
        AlertDialog.Builder(this)
            .setTitle("ব্রাউজিং ডাটা মুছবেন?")
            .setMessage("হিস্ট্রি, ক্যাশ ও কুকি মুছে যাবে। সাইটগুলোতে আবার লগইন করতে হবে। বুকমার্ক থাকবে।")
            .setPositiveButton("মুছুন") { _, _ ->
                for (t in tabs) {
                    t.web.clearCache(true)
                    t.web.clearHistory()
                }
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
                Store.clearHistory(this)
                toast("ব্রাউজিং ডাটা মুছে ফেলা হয়েছে")
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    private fun showEntries(title: String, key: String) {
        val list = Store.loadList(this, key)
        if (list.isEmpty()) {
            toast("এখনো কিছু নেই")
            return
        }
        val lv = ListView(this)
        val adapter = object : BaseAdapter() {
            override fun getCount() = list.size
            override fun getItem(position: Int) = list[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val v = convertView ?: LayoutInflater.from(this@MainActivity)
                    .inflate(android.R.layout.simple_list_item_2, parent, false)
                val e = list[position]
                val t1 = v.findViewById<TextView>(android.R.id.text1)
                val t2 = v.findViewById<TextView>(android.R.id.text2)
                t1.text = e.title.ifBlank { e.url }
                t1.maxLines = 1
                t2.text = e.url
                t2.maxLines = 1
                return v
            }
        }
        lv.adapter = adapter

        val builder = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(lv)
            .setNegativeButton("বন্ধ", null)
        if (key == "history") {
            builder.setNeutralButton("সব মুছুন") { _, _ ->
                Store.clearHistory(this)
                toast("হিস্ট্রি মুছে ফেলা হয়েছে")
            }
        }
        val dlg = builder.create()

        lv.setOnItemClickListener { _, _, pos, _ ->
            dlg.dismiss()
            tabs[current].web.loadUrl(list[pos].url)
        }
        lv.setOnItemLongClickListener { _, _, pos, _ ->
            list.removeAt(pos)
            Store.saveList(this, key, list)
            adapter.notifyDataSetChanged()
            if (list.isEmpty()) dlg.dismiss()
            true
        }
        dlg.show()
    }

    // ---------- সাহায্যকারী ----------

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
