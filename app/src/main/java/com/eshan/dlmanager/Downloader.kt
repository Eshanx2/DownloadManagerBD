package com.eshan.dlmanager

import android.Manifest
import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.URLUtil

/** ডাউনলোড শুরু করার কাজ এক জায়গায়, যাতে ব্রাউজার আর ডাউনলোড পাতা দুটোই এটা ব্যবহার করে। */
object Downloader {

    // এই সাইটগুলো থেকে ডাউনলোড সমর্থিত নয় (তাদের শর্ত ও কপিরাইটের কারণে)
    private val blockedHosts = listOf(
        "youtube.com", "youtu.be", "facebook.com", "fb.watch", "fb.com",
        "instagram.com", "tiktok.com", "twitter.com", "x.com"
    )

    fun hasStoragePermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT > 28 ||
            ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /**
     * ডাউনলোড শুরু করে। সফল হলে null, ব্যর্থ হলে বাংলায় কারণ ফেরত দেয়।
     */
    fun start(
        ctx: Context,
        rawUrl: String,
        rawName: String,
        userAgent: String? = null,
        cookie: String? = null,
        referer: String? = null
    ): String? {
        val url = rawUrl.trim()
        if (!(url.startsWith("http://") || url.startsWith("https://"))) {
            return "সঠিক লিংক দিন (http বা https দিয়ে শুরু হতে হবে)"
        }

        val host = try {
            Uri.parse(url).host?.lowercase().orEmpty()
        } catch (e: Exception) {
            ""
        }
        if (host.isEmpty()) return "লিংকটি সঠিক নয়"
        if (blockedHosts.any { host == it || host.endsWith(".$it") }) {
            return "এই সাইট থেকে ডাউনলোড সমর্থিত নয়। শুধু সরাসরি ফাইলের লিংক দিন।"
        }
        if (!hasStoragePermission(ctx)) {
            return "ফাইল সেভ করার অনুমতি দিন, তারপর আবার চেষ্টা করুন"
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

        return try {
            val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle(name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
                .setDestinationInExternalPublicDir(dir, "DownloadManagerBD/$name")
            if (!userAgent.isNullOrBlank()) req.addRequestHeader("User-Agent", userAgent)
            if (!cookie.isNullOrBlank()) req.addRequestHeader("Cookie", cookie)
            if (!referer.isNullOrBlank()) req.addRequestHeader("Referer", referer)

            val id = dm.enqueue(req)
            Store.addDownload(ctx, id, url)
            null
        } catch (e: Exception) {
            "ডাউনলোড শুরু করা যায়নি। লিংকটি আবার দেখুন।"
        }
    }
}
