package com.rfc12.freegames.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

data class BrowserApp(val packageName: String, val label: String)

/** Lists every installed app that can open web links (Chrome, Firefox, Brave, Edge, Opera, Samsung, DuckDuckGo, Vivaldi…). */
object Browsers {
    fun installed(context: Context): List<BrowserApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        val list = if (Build.VERSION.SDK_INT >= 33) pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
        else @Suppress("DEPRECATION") pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        return list.map { BrowserApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    /** Opens [url] in the chosen browser, falling back to the system chooser. */
    fun open(context: Context, url: String, packageName: String?) {
        val base = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (packageName != null) {
            try { context.startActivity(Intent(base).setPackage(packageName)); return } catch (_: ActivityNotFoundException) { }
        }
        try { context.startActivity(base) } catch (_: ActivityNotFoundException) { }
    }
}
