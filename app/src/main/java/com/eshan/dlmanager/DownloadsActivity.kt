package com.eshan.dlmanager

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

data class DlItem(
    val id: Long,
    val name: String,
    val status: Int,
    val done: Long,
    val total: Long,
    val url: String
)

class DownloadsActivity : Activity() {

    private lateinit var dm: DownloadManager
    private lateinit var etUrl: EditText
    private lateinit var etName: EditText
    private lateinit var listView: ListView
    private lateinit var tvEmpty: TextView
    private lateinit var adapter: ItemAdapter

    private val items = ArrayList<DlItem>()
    private val handler = Handler(Looper.getMainLooper())

    private val refresher = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_downloads)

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
    }

    override fun onResume() {
        super.onResume()
        handler.post(refresher)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refresher)
    }

    // ---------- ইনপুট ----------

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

    private fun startDownload(rawUrl: String, rawName: String) {
        val err = Downloader.start(this, rawUrl, rawName)
        if (err != null) {
            toast(err)
            if (!Downloader.hasStoragePermission(this)) {
                requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 2)
            }
            return
        }
        etUrl.setText("")
        etName.setText("")
        toast("ডাউনলোড শুরু হয়েছে")
        refresh()
    }

    // ---------- তালিকা ----------

    private fun refresh() {
        val ids = Store.loadIds(this)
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
                            url = Store.downloadUrl(this, id)
                        )
                    )
                }
            }
            items.sortByDescending { it.id }

            val missing = ids.filter { it !in found }
            if (missing.isNotEmpty()) Store.saveIds(this, ids.filter { it !in missing })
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
        Store.removeDownload(this, id)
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

    private fun statusText(d: DlItem): String = when (d.status) {
        DownloadManager.STATUS_PENDING -> "অপেক্ষায় আছে…"
        DownloadManager.STATUS_RUNNING -> {
            if (d.total > 0) {
                val pct = (d.done * 100 / d.total).toInt()
                bn("ডাউনলোড হচ্ছে • $pct% (") + sizeText(d.done) + " / " + sizeText(d.total) + ")"
            } else {
                "ডাউনলোড হচ্ছে • " + sizeText(d.done)
            }
        }
        DownloadManager.STATUS_PAUSED -> "থেমে আছে • নেটওয়ার্কের জন্য অপেক্ষা"
        DownloadManager.STATUS_SUCCESSFUL -> "সম্পন্ন • " + sizeText(d.total) + " • খুলতে চাপুন"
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
                ?: LayoutInflater.from(this@DownloadsActivity).inflate(R.layout.item_download, parent, false)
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
