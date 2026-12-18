package com.eshan.dlmanager

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.URLUtil
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

data class DlItem(
    val id: Long,
    val name: String,
    val status: Int,
    val done: Long,
    val total: Long,
    val url: String
)

class MainActivity : Activity() {

    private lateinit var dm: DownloadManager
    private lateinit var etUrl: EditText
    private lateinit var etName: EditText
    private lateinit var listView: ListView
    private lateinit var tvEmpty: TextView
    private lateinit var adapter: ItemAdapter

    private val items = ArrayList<DlItem>()
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("downloads", Context.MODE_PRIVATE) }

    // এই সাইটগুলো থেকে ডাউনলোড সমর্থিত নয় (তাদের শর্ত ও কপিরাইটের কারণে)
    private val blockedHosts = listOf(
        "youtube.com", "youtu.be", "facebook.com", "fb.watch", "fb.com",
        "instagram.com", "tiktok.com", "twitter.com", "x.com"
    )

    private val refresher = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        etUrl = findViewById(R.id.etUrl)
        etName = findViewById(R.id.etName)
        listView = findViewById(R.id.listDownloads)
        tvEmpty = findViewById(R.id.tvEmpty)

        adapter = ItemAdapter()
        listView.adapter = adapter
        listView.setOnItemClickListener { _, _, pos, _ -> showActions(items[pos]) }

        findViewById<Button>(R.id.btnPaste).setOnClickListener { pasteFromClipboard() }
        findViewById<Button>(R.id.btnStart).setOnClickListener {
            startDownload(etUrl.text.toString(), etName.text.toString())
        }

        askPermissions()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        handler.post(refresher)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refresher)
    }

    // ---------- অনুমতি ----------

    private fun askPermissions() {
        val need = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            need.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT <= 28 &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            need.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 1)
    }

    private fun hasStoragePermission(): Boolean {
        return Build.VERSION.SDK_INT > 28 ||
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    // ---------- ইনপুট ----------

    private fun handleIntent(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val match = Regex("https?://\\S+").find(text)
            etUrl.setText(match?.value ?: text)
        }
    }

    private fun pasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        if (clip == null || clip.itemCount == 0) {
            toast("ক্লিপবোর্ডে কিছু নেই")
            return
        }
        val text = clip.getItemAt(0).coerceToText(this)?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            toast("ক্লিপবোর্ডে কিছু নেই")
        } else {
            etUrl.setText(text)
        }
    }

    // ---------- ডাউনলোড শুরু ----------

    private fun startDownload(rawUrl: String, rawName: String) {
        val url = rawUrl.trim()
        if (!(url.startsWith("http://") || url.startsWith("https://"))) {
            toast("সঠিক লিংক দিন (http বা https দিয়ে শুরু হতে হবে)")
            return
        }

        val host = try {
            Uri.parse(url).host?.lowercase().orEmpty()
        } catch (e: Exception) {
            ""
        }
        if (host.isEmpty()) {
            toast("লিংকটি সঠিক নয়")
            return
        }
        if (blockedHosts.any { host == it || host.endsWith(".$it") }) {
            toast("এই সাইট থেকে ডাউনলোড সমর্থিত নয়। শুধু সরাসরি ফাইলের লিংক দিন।")
            return
        }
        if (!hasStoragePermission()) {
            askPermissions()
            toast("ফাইল সেভ করার অনুমতি দিন, তারপর আবার চেষ্টা করুন")
            return
        }

        val guessed = URLUtil.guessFileName(url, null, null)
        var name = rawName.trim().ifEmpty { guessed }
        name = name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (!name.contains('.') && guessed.contains('.')) {
            name += "." + guessed.substringAfterLast('.')
        }

        val ext = name.substringAfterLast('.', "").lowercase()
        val dir = when (ext) {
            "mp4", "mkv", "webm", "3gp", "avi", "mov" -> Environment.DIRECTORY_MOVIES
            "mp3", "m4a", "aac", "wav", "ogg", "flac" -> Environment.DIRECTORY_MUSIC
            "jpg", "jpeg", "png", "gif", "webp" -> Environment.DIRECTORY_PICTURES
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt" -> Environment.DIRECTORY_DOCUMENTS
            else -> Environment.DIRECTORY_DOWNLOADS
        }

        try {
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle(name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
                .setDestinationInExternalPublicDir(dir, "DownloadManagerBD/$name")
            val id = dm.enqueue(req)

            val ids = loadIds().toMutableList()
            ids.add(id)
            saveIds(ids)
            prefs.edit().putString("url_$id", url).apply()

            etUrl.setText("")
            etName.setText("")
            toast("ডাউনলোড শুরু হয়েছে")
            refresh()
        } catch (e: Exception) {
            toast("ডাউনলোড শুরু করা যায়নি। লিংকটি আবার দেখুন।")
        }
    }

    // ---------- তালিকা ----------

    private fun loadIds(): List<Long> {
        val s = prefs.getString("ids", "").orEmpty()
        return s.split(",").mapNotNull { it.trim().toLongOrNull() }
    }

    private fun saveIds(ids: List<Long>) {
        prefs.edit().putString("ids", ids.joinToString(",")).apply()
    }

    private fun refresh() {
        val ids = loadIds()
        items.clear()
        if (ids.isNotEmpty()) {
            val found = HashSet<Long>()
            val cursor = dm.query(DownloadManager.Query().setFilterById(*ids.toLongArray()))
            cursor?.use { c ->
                val iId = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
                val iTitle = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)
                val iStatus = c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                val iDone = c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val iTotal = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    found.add(id)
                    items.add(
                        DlItem(
                            id = id,
                            name = c.getString(iTitle) ?: "ফাইল",
                            status = c.getInt(iStatus),
                            done = c.getLong(iDone),
                            total = c.getLong(iTotal),
                            url = prefs.getString("url_$id", "").orEmpty()
                        )
                    )
                }
            }
            items.sortByDescending { it.id }

            val missing = ids.filter { it !in found }
            if (missing.isNotEmpty()) saveIds(ids - missing.toSet())
        }
        adapter.notifyDataSetChanged()
        tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showActions(item: DlItem) {
        val labels = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()

        when (item.status) {
            DownloadManager.STATUS_SUCCESSFUL -> {
                labels.add("খুলুন")
                actions.add { openFile(item.id) }
                labels.add("তালিকা থেকে সরান (ফাইল থাকবে)")
                actions.add { removeFromList(item.id) }
                labels.add("ফাইলসহ মুছে ফেলুন")
                actions.add {
                    dm.remove(item.id)
                    removeFromList(item.id)
                }
            }
            DownloadManager.STATUS_FAILED -> {
                if (item.url.isNotEmpty()) {
                    labels.add("আবার চেষ্টা করুন")
                    actions.add {
                        dm.remove(item.id)
                        removeFromList(item.id)
                        startDownload(item.url, item.name)
                    }
                }
                labels.add("তালিকা থেকে সরান")
                actions.add {
                    dm.remove(item.id)
                    removeFromList(item.id)
                }
            }
            else -> {
                labels.add("ডাউনলোড বাতিল করুন")
                actions.add {
                    dm.remove(item.id)
                    removeFromList(item.id)
                }
            }
        }

        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setItems(labels.toTypedArray()) { _, which -> actions[which]() }
            .show()
    }

    private fun removeFromList(id: Long) {
        saveIds(loadIds() - id)
        prefs.edit().remove("url_$id").apply()
        refresh()
    }

    private fun openFile(id: Long) {
        val uri = dm.getUriForDownloadedFile(id)
        if (uri == null) {
            toast("ফাইলটি পাওয়া যায়নি")
            return
        }
        val mime = dm.getMimeTypeForDownloadedFile(id) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast("এই ফাইল খোলার মতো অ্যাপ নেই")
        }
    }

    // ---------- সাহায্যকারী ----------

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun bn(s: String): String {
        val sb = StringBuilder()
        for (ch in s) {
            if (ch in '0'..'9') sb.append('০' + (ch - '0')) else sb.append(ch)
        }
        return sb.toString()
    }

    private fun sizeText(bytes: Long): String {
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        val s = when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f জিবি", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f এমবি", mb)
            else -> String.format(Locale.US, "%.0f কেবি", kb)
        }
        return bn(s)
    }

    private fun statusText(it: DlItem): String = when (it.status) {
        DownloadManager.STATUS_PENDING -> "অপেক্ষায় আছে…"
        DownloadManager.STATUS_RUNNING -> {
            if (it.total > 0) {
                val pct = (it.done * 100 / it.total).toInt()
                bn("ডাউনলোড হচ্ছে • $pct% (") + sizeText(it.done) + " / " + sizeText(it.total) + ")"
            } else {
                "ডাউনলোড হচ্ছে • " + sizeText(it.done)
            }
        }
        DownloadManager.STATUS_PAUSED -> "থেমে আছে • নেটওয়ার্কের জন্য অপেক্ষা"
        DownloadManager.STATUS_SUCCESSFUL -> "সম্পন্ন • " + sizeText(it.total) + " • খুলতে চাপুন"
        DownloadManager.STATUS_FAILED -> "ব্যর্থ হয়েছে • আবার চেষ্টা করতে চাপুন"
        else -> ""
    }

    // ---------- অ্যাডাপ্টার ----------

    private inner class ItemAdapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = items[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val v = convertView
                ?: LayoutInflater.from(this@MainActivity).inflate(R.layout.item_download, parent, false)
            val item = items[position]

            v.findViewById<TextView>(R.id.tvName).text = item.name
            v.findViewById<TextView>(R.id.tvStatus).text = statusText(item)

            val bar = v.findViewById<ProgressBar>(R.id.progress)
            when {
                item.status == DownloadManager.STATUS_SUCCESSFUL -> {
                    bar.isIndeterminate = false
                    bar.progress = 100
                }
                item.total > 0 -> {
                    bar.isIndeterminate = false
                    bar.progress = (item.done * 100 / item.total).toInt()
                }
                item.status == DownloadManager.STATUS_FAILED -> {
                    bar.isIndeterminate = false
                    bar.progress = 0
                }
                else -> bar.isIndeterminate = true
            }
            return v
        }
    }
}
