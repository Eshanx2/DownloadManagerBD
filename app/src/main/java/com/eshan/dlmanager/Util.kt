package com.eshan.dlmanager

import java.util.Locale

/** ইংরেজি সংখ্যাকে বাংলা সংখ্যায় বদলায়। */
fun bn(s: String): String {
    val sb = StringBuilder()
    for (ch in s) {
        if (ch in '0'..'9') sb.append('০' + (ch - '0')) else sb.append(ch)
    }
    return sb.toString()
}

/** বাইট থেকে পড়ার মতো সাইজ (বাংলায়)। */
fun sizeText(bytes: Long): String {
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
