package com.example.captchahelper

import android.content.Context
import java.io.File

object Store {
    private fun p(c: Context) = c.getSharedPreferences("qh", Context.MODE_PRIVATE)

    fun appMode(c: Context): String =
        p(c).getString("specialFeatureMode", "link") ?: "link"

    fun setAppMode(c: Context, mode: String) {
        p(c).edit().putString("specialFeatureMode", if (mode == "clone") "clone" else "link").apply()
    }

    fun cloneApps(c: Context): List<String> {
        val prefs = p(c)
        val indexed = (1..40).mapNotNull { n -> prefs.getString("cloneApp$n", null)?.takeIf { it.isNotBlank() } }
        return if (indexed.isNotEmpty()) indexed else
            prefs.getStringSet("cloneApps", emptySet())?.toList()?.sorted() ?: emptyList()
    }

    fun cloneApp(c: Context, slot: Int): String {
        if (slot !in 1..40) return ""
        val prefs = p(c)
        val current = prefs.getString("cloneApp$slot", null)
        if (current != null) return current
        val legacy = prefs.getStringSet("cloneApps", emptySet())?.toList()?.sorted().orEmpty()
        if (legacy.isEmpty()) return ""
        val editor = prefs.edit()
        legacy.take(40).forEachIndexed { i, pkg -> editor.putString("cloneApp${i + 1}", pkg) }
        editor.remove("cloneApps").commit()
        return prefs.getString("cloneApp$slot", "") ?: ""
    }

    @Synchronized
    fun setCloneApp(c: Context, slot: Int, packageId: String): Boolean {
        if (slot !in 1..40) return false
        if (packageId.isNotBlank() && !packageId.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))) return false
        if (packageId.isNotBlank() && (1..40).any { n ->
                n != slot && p(c).getString("cloneApp$n", null) == packageId
            }) return false
        val editor = p(c).edit()
        if (packageId.isBlank()) editor.remove("cloneApp$slot") else editor.putString("cloneApp$slot", packageId)
        editor.remove("cloneApps")
        return editor.commit()
    }

    @Synchronized
    fun clearCloneApp(c: Context, slot: Int) {
        if (slot in 1..40) p(c).edit().remove("cloneApp$slot").commit()
    }

    @Synchronized
    fun setCloneApps(c: Context, packages: Collection<String>): Boolean {
        val clean = packages.filter {
            it.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))
        }.distinct().take(40).toSet()
        return p(c).edit().putStringSet("cloneApps", clean).commit()
    }

    @Synchronized
    fun clearCloneApps(c: Context) {
        val editor = p(c).edit()
            .remove("cloneApps")
            .putInt("nextCloneIndex", 1)
        for (slot in 1..40) editor.remove("cloneApp$slot")
        editor.commit()
    }

    // Purane App Link 1 methods compatibility ke liye rakhe gaye hain.
    fun appLink(c: Context): String = appLink(c, 1)

    fun setAppLink(c: Context, v: String) {
        setAppLink(c, 1, v)
    }

    fun appLink(c: Context, index: Int): String =
        p(c).getString("appLink$index", "") ?: ""

    fun setAppLink(c: Context, index: Int, value: String) {
        p(c).edit().putString("appLink$index", value).apply()
    }

    fun appName(c: Context, index: Int): String =
        p(c).getString("appName$index", "") ?: ""

    fun setAppName(c: Context, index: Int, value: String) {
        p(c).edit().putString("appName$index", value).apply()
    }

    fun nextAppLinkIndex(c: Context): Int =
        p(c).getInt("nextAppLinkIndex", 1).coerceIn(1, 41)

    fun advanceAppLinkIndex(c: Context) {
        val prefs = p(c)
        val current = prefs.getInt("nextAppLinkIndex", 1).coerceIn(1, 41)
        prefs.edit().putInt("nextAppLinkIndex", (current + 1).coerceAtMost(41)).apply()
    }

    // App Clone sequence: same My Offers trigger, independent counter.
    fun nextCloneIndex(c: Context): Int =
        p(c).getInt("nextCloneIndex", 1).coerceIn(1, 41)

    fun advanceCloneIndex(c: Context) {
        val prefs = p(c)
        val current = prefs.getInt("nextCloneIndex", 1).coerceIn(1, 41)
        prefs.edit().putInt("nextCloneIndex", (current + 1).coerceAtMost(41)).apply()
    }

    @Synchronized
    fun resetAppLinksAndInstalledApps(c: Context) {
        val editor = p(c).edit()
        for (index in 1..40) {
            editor.remove("appLink$index")
            editor.remove("appName$index")
        }
        editor.putInt("nextAppLinkIndex", 1)
            .putBoolean("trackFirstInstall", false)
            .remove("firstInstallExpectedPackage")
            .remove("pendingInstallPackage")
            .remove("pendingInstallAt")
            .remove("trackedInstalledApps")
            .remove("firstInstalledAppToLaunch")
            .remove("activeFirstInstalledApp")
            .remove("targetGameLaunchAt")
            .remove("splitFlowStage")
            .remove("splitFlowAt")
            .commit()
    }

    fun armPendingInstall(c: Context, packageId: String) {
        p(c).edit()
            .putString("pendingInstallPackage", packageId)
            .putLong("pendingInstallAt", android.os.SystemClock.elapsedRealtime())
            .apply()
    }

    fun pendingInstallPackage(c: Context): String =
        p(c).getString("pendingInstallPackage", "") ?: ""

    fun pendingInstallAt(c: Context): Long =
        p(c).getLong("pendingInstallAt", 0L)

    fun setAppLinkOpenedAt(c: Context) {
        p(c).edit().putLong("appLinkOpenedAt", android.os.SystemClock.elapsedRealtime()).apply()
    }

    fun appLinkOpenedAt(c: Context): Long =
        p(c).getLong("appLinkOpenedAt", 0L)

    fun clearPendingInstall(c: Context) {
        p(c).edit()
            .remove("pendingInstallPackage")
            .remove("pendingInstallAt")
            .apply()
    }

    // App Link session: capture only the first newly installed app.
    @Synchronized
    fun startFirstInstallTracking(c: Context) {
        p(c).edit().putBoolean("trackFirstInstall", true).commit()
    }

    @Synchronized
    fun stopFirstInstallTracking(c: Context) {
        p(c).edit()
            .putBoolean("trackFirstInstall", false)
            .remove("firstInstallExpectedPackage")
            .commit()
    }

    fun isFirstInstallTracking(c: Context): Boolean =
        p(c).getBoolean("trackFirstInstall", false)

    fun setFirstInstallExpectedPackage(c: Context, packageId: String) {
        p(c).edit().putString("firstInstallExpectedPackage", packageId).commit()
    }

    fun firstInstallExpectedPackage(c: Context): String =
        p(c).getString("firstInstallExpectedPackage", "") ?: ""

    fun clearFirstInstallExpectedPackage(c: Context) {
        p(c).edit().remove("firstInstallExpectedPackage").commit()
    }

    @Synchronized
    fun captureFirstTrackedInstall(c: Context, packageId: String): Boolean {
        val prefs = p(c)
        if (!prefs.getBoolean("trackFirstInstall", false)) return false

        val expectedPackage = prefs.getString("firstInstallExpectedPackage", "") ?: ""
        if (expectedPackage.isEmpty() || expectedPackage != packageId) return false

        val apps = prefs.getStringSet("trackedInstalledApps", emptySet())
            ?.toMutableSet() ?: mutableSetOf()

        apps.add(packageId)

        return prefs.edit()
            .putStringSet("trackedInstalledApps", apps)
            .putBoolean("trackFirstInstall", false)
            .remove("firstInstallExpectedPackage")
            .commit()
    }

    fun trackedInstalledApps(c: Context): List<String> =
        p(c).getStringSet("trackedInstalledApps", emptySet())
            ?.toList()
            ?.sorted() ?: emptyList()

    @Synchronized
    fun clearTrackedInstalledApps(c: Context) {
        p(c).edit().remove("trackedInstalledApps").commit()
    }

    fun queueFirstInstalledAppLaunch(c: Context, packageId: String) {
        p(c).edit().putString("firstInstalledAppToLaunch", packageId).commit()
    }

    fun pendingFirstInstalledApp(c: Context): String =
        p(c).getString("firstInstalledAppToLaunch", "") ?: ""

    fun clearPendingFirstInstalledApp(c: Context) {
        p(c).edit().remove("firstInstalledAppToLaunch").commit()
    }

    fun setActiveFirstInstalledApp(c: Context, packageId: String) {
        p(c).edit().putString("activeFirstInstalledApp", packageId).commit()
    }

    fun activeFirstInstalledApp(c: Context): String =
        p(c).getString("activeFirstInstalledApp", "") ?: ""

    fun clearActiveFirstInstalledApp(c: Context) {
        p(c).edit().remove("activeFirstInstalledApp").commit()
    }

    fun setTargetGameLaunchAt(c: Context, time: Long) {
        p(c).edit().putLong("targetGameLaunchAt", time).commit()
    }

    fun targetGameLaunchAt(c: Context): Long =
        p(c).getLong("targetGameLaunchAt", 0L)

    fun clearTargetGameLaunchAt(c: Context) {
        p(c).edit().remove("targetGameLaunchAt").commit()
    }

    fun splitFlowStage(c: Context): Int =
        p(c).getInt("splitFlowStage", 0)

    fun setSplitFlowStage(c: Context, stage: Int) {
        p(c).edit().putInt("splitFlowStage", stage).commit()
    }

    fun splitFlowAt(c: Context): Long =
        p(c).getLong("splitFlowAt", 0L)

    fun setSplitFlowAt(c: Context, time: Long) {
        p(c).edit().putLong("splitFlowAt", time).commit()
    }

    fun clearSplitFlow(c: Context) {
        p(c).edit().remove("splitFlowStage").remove("splitFlowAt").commit()
    }


    fun splitScreen(c: Context): Boolean =
        p(c).getBoolean("splitScreen", false)

    fun setSplitScreen(c: Context, v: Boolean) {
        p(c).edit().putBoolean("splitScreen", v).apply()
    }

    fun cloningMethod(c: Context): Boolean =
        p(c).getBoolean("cloningMethod", false)

    fun setCloningMethod(c: Context, enabled: Boolean) {
        p(c).edit().putBoolean("cloningMethod", enabled).apply()
    }

    fun cloneMethodStage(c: Context): Int =
        p(c).getInt("cloneMethodStage", 0)

    fun cloneMethodStep(c: Context): Int =
        p(c).getInt("cloneMethodStep", 0)

    fun startCloneMethod(c: Context) {
        p(c).edit()
            .putInt("cloneMethodStage", 1)
            .putInt("cloneMethodStep", 0)
            .putLong("cloneMethodAt", android.os.SystemClock.elapsedRealtime())
            .commit()
    }

    fun advanceCloneMethod(c: Context) {
        p(c).edit()
            .putInt("cloneMethodStep", cloneMethodStep(c) + 1)
            .putLong("cloneMethodAt",
                android.os.SystemClock.elapsedRealtime() + 650L)
            .commit()
    }

    fun cloneMethodAt(c: Context): Long =
        p(c).getLong("cloneMethodAt", 0L)

    fun setCloneMethodStep(c: Context, step: Int) {
        p(c).edit().putInt("cloneMethodStep", step).commit()
    }

    fun setCloneMethodAt(c: Context, time: Long) {
        p(c).edit().putLong("cloneMethodAt", time).commit()
    }

    fun clearCloneMethod(c: Context) {
        p(c).edit()
            .remove("cloneMethodStage")
            .remove("cloneMethodStep")
            .remove("cloneMethodAt")
            .commit()
    }

    // Guard for delayed split-screen Go Back actions.
    fun block(c: Context): Boolean =
        p(c).getBoolean("block", false)

    fun setBlock(c: Context, v: Boolean) {
        p(c).edit().putBoolean("block", v).apply()
    }

    fun enabled(c: Context): Boolean = p(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, v: Boolean) { p(c).edit().putBoolean("enabled", v).apply() }

    fun answers(c: Context): String = p(c).getString("answers", "") ?: ""
    fun setAnswers(c: Context, v: String) { p(c).edit().putString("answers", v).apply() }

    fun unknown(c: Context): String = p(c).getString("unknown", "") ?: ""
    fun setUnknown(c: Context, v: String) { p(c).edit().putString("unknown", v).apply() }
    fun addUnknown(c: Context, q: String) {
        val cur = unknown(c)
        if (cur.split("\n").contains(q)) return
        setUnknown(c, cur + q + "\n")
    }

    fun dumpAt(c: Context): Long = p(c).getLong("dumpAt", 0L)
    fun setDumpAt(c: Context, v: Long) { p(c).edit().putLong("dumpAt", v).apply() }
    fun rootDump(c: Context): Boolean = p(c).getBoolean("rootDump", false)
    fun setRootDump(c: Context, v: Boolean) { p(c).edit().putBoolean("rootDump", v).apply() }
    fun screen(c: Context): String = p(c).getString("screen", "") ?: ""
    fun setScreen(c: Context, v: String) { p(c).edit().putString("screen", v).apply() }

    fun approved(c: Context): Boolean = p(c).getBoolean("approved", false)
    fun setApproved(c: Context, v: Boolean) {
        p(c).edit().putBoolean("approved", v).apply()
    }
    fun approvedAt(c: Context): Long = p(c).getLong("approvedAt", 0L)
    fun setApprovedAt(c: Context, v: Long) {
        p(c).edit().putLong("approvedAt", v).apply()
    }

    fun developerApproved(c: Context): Boolean =
        p(c).getBoolean("developerApproved", false)

    fun setDeveloperApproved(c: Context, v: Boolean) {
        p(c).edit().putBoolean("developerApproved", v).apply()
    }

    fun developerApprovedAt(c: Context): Long =
        p(c).getLong("developerApprovedAt", 0L)

    fun setDeveloperApprovedAt(c: Context, v: Long) {
        p(c).edit().putLong("developerApprovedAt", v).apply()
    }

    fun latest(c: Context): Int = p(c).getInt("latest", 0)
    fun setLatest(c: Context, v: Int) { p(c).edit().putInt("latest", v).apply() }

    fun debug(c: Context): String = p(c).getString("debug", "") ?: ""
    fun setDebug(c: Context, v: String) { p(c).edit().putString("debug", v).apply() }
}


object Logger {
    private var logFile: File? = null
    private var appContext: Context? = null

    @Synchronized
    fun init(context: Context) {
        appContext = context.applicationContext
        logFile = File(context.applicationContext.filesDir, "live_log.txt")
    }

    @Synchronized
    fun add(msg: String) {
        val file = logFile ?: return
        val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
            .format(java.util.Date())
        try {
            file.appendText("$t $msg\n", Charsets.UTF_8)
        } catch (_: Exception) { }
    }

    @Synchronized
    fun localText(): String {
        val file = logFile ?: return ""
        return try {
            if (!file.exists()) return ""
            file.readLines(Charsets.UTF_8).asReversed().joinToString("\n")
        } catch (_: Exception) { "" }
    }

    fun text(): String {
        val context = appContext ?: return localText()
        val local = localText().lineSequence()
            .filter { it.isNotBlank() }
            .map { "CaptchaHelper | $it" }
            .toList()

        val remote = try {
            context.contentResolver.call(
                android.net.Uri.parse("content://com.example.quizhelper.sharedlogs"),
                "get_logs", null, null
            )?.getString("logs").orEmpty()
                .lineSequence()
                .filter { it.isNotBlank() }
                .map { "QuizHelper | $it" }
                .toList()
        } catch (_: Exception) { emptyList() }

        return (local + remote)
            .sortedByDescending { it.substringAfter("| ").substringBefore(" ") }
            .joinToString("\n")
    }

    @Synchronized
    fun clearLocal() {
        try { logFile?.writeText("", Charsets.UTF_8) } catch (_: Exception) { }
    }

    fun clear() {
        clearLocal()
        val context = appContext ?: return
        try {
            context.contentResolver.call(
                android.net.Uri.parse("content://com.example.quizhelper.sharedlogs"),
                "clear_logs", null, null
            )
        } catch (_: Exception) { }
    }
}
