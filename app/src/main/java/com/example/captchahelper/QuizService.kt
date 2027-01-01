package com.example.captchahelper

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class QuizService : AccessibilityService() {
    private var megaScreenScrolled = false
    private var superScreenScrolled = false
    private var myOffersAddedBack = false
    private var myOffersBackInProgress = false
    private var myOffersBackCount = 0
    private var myOffersBackRunnable: Runnable? = null

    class N(
        val cls: String,
        val text: String,
        val desc: String,
        val r: Rect,
        val clickable: Boolean,
        val node: AccessibilityNodeInfo
    )

    companion object {
        const val PKG = "com.earn.money.online.cash.earning"
        const val CLONE_QUIZ_PKG = "com.quiz.earn.money.game"
        const val GUARD_MS = 5000L      // same sawal par dobara tap se pehle
        const val CGUARD_MS = 2000L     // Collect button dobara dabane se pehle
        const val AD_WAIT_MS = 0L    // ad dikhne ke kitni der baad Close try kare

        const val AD_MAX = 90
        val AD_LABELS = setOf(
            "close", "close ad", "skip", "skip all", "skip ad", "skip ads", "skip video",
            "x", "×", "✕", "✖", "छोड़ें", "बंद करें"
        )
    }

    private val handler = Handler(Looper.getMainLooper())
    private val loop = object : Runnable {
        override fun run() {
            try {
                tick()
            } catch (e: Exception) {
                Logger.add("error: " + e.message)
            }
            handler.postDelayed(this, 300)
        }
    }

    private var lastClass = ""
    private var lastQ = ""
    private var lastNumber = ""
    private var lastNumberTap = 0L
    private var lastTap = 0L
    private var lastCollect = 0L
    private var collectNoAdAt = 0L
    private var collectNoAdAdSeen = false
    private var lastMegaOfferTap = 0L
    private var megaOfferMissingLogged = false
    private var lastMegaClaimTap = 0L
    private var lastStartOfferTap = 0L
    private var lastGoBackLaunch = 0L
    private var splitGoBackHandled = false
    private var switchExitRecentStage = 0
    private var lastSwitchExitRecentsAttemptAt = 0L
    private var lastSwitchExitSwipeAttemptAt = 0L
    private var switchExitSwipeCompletedAt = 0L
    private var switchExitCardMissingCount = 0
    private var switchExitSwipeRetryCount = 0
    // Independent flow started only after Recent Apps target card disappears.
    private var appCardAfterSwipeStage = 0
    private var appCardAfterSwipeAt = 0L
    private var goBackActionPending = false
    private var lastVivoBackAt = 0L
    private var adSeen = 0L
    private var adTries = 0
    private var lastAdTry = 0L
    private var lastAdTime = 0L
    private var lastTargetSeenAt = 0L
    private var lastFirstAppRetryAt = 0L

    // HOME_TEXT_REPEAT_PATCH
    private var homeTextLastTap = 0L
    private var homeTextScenario = ""

    private var backs = 0
    private var adBackRunnable: Runnable? = null
    private var wasAd = false
    private var answersRaw = "\u0000"
    private var answers: Map<String, String> = HashMap()
    private var debugSaved = false
    private var blockLogged = false
    private var apprLogged = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        Logger.init(applicationContext)
        handler.removeCallbacks(loop)
        handler.post(loop)
        Logger.add("service chalu")
    }

    override fun onDestroy() {
        handler.removeCallbacks(loop)
        myOffersBackRunnable?.let { handler.removeCallbacks(it) }
        myOffersBackRunnable = null
        myOffersBackInProgress = false
        super.onDestroy()
    }

    override fun onInterrupt() {}

    private fun isIgnoredIcon(n: N): Boolean {
        val d = (n.desc + " " + n.text).lowercase()
        return d.contains("mute") || d.contains("sound") || d.contains("volume") || d.contains("ad choices")
    }

    private fun nearIgnored(n: N, ig: List<N>): Boolean {
        for (g in ig) {
            if (n.r.contains(g.r.centerX(), g.r.centerY()) || g.r.contains(n.r.centerX(), n.r.centerY())) return true
        }
        return false
    }

    private fun cornerDist(n: N, w: Int): Double {
        val dl = Math.hypot(n.r.centerX().toDouble(), n.r.centerY().toDouble())
        val dr = Math.hypot((w - n.r.centerX()).toDouble(), n.r.centerY().toDouble())
        return Math.min(dl, dr)
    }

    private fun isAdClass(c: String): Boolean {
        val s = c.lowercase()
        return s.contains("adactivity") || s.contains(".ads.") || s.contains("vungle") ||
            s.contains("inmobi") || s.contains("applovin") || s.contains("unity3d") ||
            s.contains("mbridge") || s.contains("mintegral") || s.contains("ironsource") ||
            s.contains("chartboost") || s.contains("adcolony") || s.contains("startapp") ||
            s.contains("pangle") || s.contains("bytedance") || s.contains("fyber") ||
            s.contains("audiencenetwork")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            (event.packageName?.toString() == PKG || event.packageName?.toString() == "com.earn.money.online.cash.earning")
        ) {
            lastClass = event.className?.toString() ?: ""
        }
    }

    // ---------- screen padhna ----------
    private fun collect(node: AccessibilityNodeInfo, out: MutableList<N>, depth: Int) {
        val r = Rect()
        node.getBoundsInScreen(r)
        out.add(
            N(
                node.className?.toString() ?: "",
                (node.text?.toString() ?: "").replace("\n", " "),
                (node.contentDescription?.toString() ?: "").replace("\n", " "),
                r,
                node.isClickable,
                node
            )
        )
        if (depth > 40) return
        for (i in 0 until node.childCount) {
            val c = node.getChild(i) ?: continue
            collect(c, out, depth + 1)
        }
    }

    // ---------- tap ----------
    private fun tapXY(x: Int, y: Int): Boolean {
        val p = Path()
        p.moveTo(x.toFloat(), y.toFloat())
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0L, 50L))
            .build()
        return dispatchGesture(g, null, null)
    }

    private fun swipeRecentAppCard(card: Rect): Boolean {
        val left = card.left.coerceAtLeast(0)
        val right = card.right.coerceAtMost(resources.displayMetrics.widthPixels)
        val top = card.top.coerceAtLeast(0)
        val bottom = card.bottom.coerceAtMost(resources.displayMetrics.heightPixels)

        if (right - left < 300 || bottom - top < 700) return false

        val x = (left + right) / 2f
        val startY = (bottom - 140).coerceAtLeast(top + 500).toFloat()
        val endY = (top + 250).coerceAtMost(bottom - 500).toFloat()
        if (startY <= endY) return false

        val path = Path().apply {
            moveTo(x, startY)
            lineTo(x, endY)
        }

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 450L))
            .build()

        return dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    switchExitSwipeCompletedAt = SystemClock.uptimeMillis()
                    switchExitCardMissingCount = 0
                    switchExitRecentStage = 2
                    Logger.add("Recent Apps: target app card swipe completed")
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    switchExitSwipeCompletedAt = 0L
                    switchExitRecentStage = 1
                    Logger.add("Recent Apps: app card swipe cancelled; waiting for retry")
                }
            },
            null
        )
    }

    @Suppress("DEPRECATION")
    private fun isHomeLauncherVisible(): Boolean {
        val homeIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
        val homePackage = packageManager.resolveActivity(
            homeIntent, 0
        )?.activityInfo?.packageName ?: "com.android.launcher3"

        return getWindows().any {
            it.root?.packageName?.toString() == homePackage
        } || rootInActiveWindow?.packageName?.toString() == homePackage
    }

    private fun handleAppCardAfterSwipe(): Boolean {
        when (appCardAfterSwipeStage) {
            0 -> return false

            // Wait for Home after the Recent Apps card has disappeared.
            1 -> {
                if (!isHomeLauncherVisible()) return true

                if (tapXY(143, 292)) {
                    appCardAfterSwipeStage = 2
                    Logger.add("App Card flow: Home (143,292) tapped for Captcha Earn")
                } else {
                    Logger.add("App Card flow: Captcha Earn Home tap dispatch failed")
                }
                return true
            }

            // Wait until Captcha Earn is actually foreground.
            2 -> {
                val foreground = rootInActiveWindow
                    ?.packageName?.toString() ?: ""
                if (foreground != PKG) return true

                val w = resources.displayMetrics.widthPixels.toFloat()
                val h = resources.displayMetrics.heightPixels.toFloat()

                val gesture = GestureDescription.Builder()
                    .addStroke(
                        GestureDescription.StrokeDescription(
                            Path().apply {
                                moveTo(w * 0.20f, h * 0.84f)
                                lineTo(w * 0.20f, h * 0.16f)
                            }, 0L, 420L
                        )
                    )
                    .addStroke(
                        GestureDescription.StrokeDescription(
                            Path().apply {
                                moveTo(w * 0.50f, h * 0.84f)
                                lineTo(w * 0.50f, h * 0.16f)
                            }, 0L, 420L
                        )
                    )
                    .addStroke(
                        GestureDescription.StrokeDescription(
                            Path().apply {
                                moveTo(w * 0.80f, h * 0.84f)
                                lineTo(w * 0.80f, h * 0.16f)
                            }, 0L, 420L
                        )
                    )
                    .build()

                // Stage 3 means the gesture is in flight; don't dispatch duplicates.
                appCardAfterSwipeStage = 3
                val dispatched = dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(
                            gestureDescription: GestureDescription?
                        ) {
                            appCardAfterSwipeAt =
                                SystemClock.uptimeMillis() + 2000L
                            appCardAfterSwipeStage = 4
                            Logger.add("App Card flow: three simultaneous swipes completed; waiting 2 seconds")
                        }

                        override fun onCancelled(
                            gestureDescription: GestureDescription?
                        ) {
                            appCardAfterSwipeStage = 2
                            Logger.add("App Card flow: three-swipe gesture cancelled; retrying")
                        }
                    },
                    null
                )

                if (!dispatched) {
                    appCardAfterSwipeStage = 2
                    Logger.add("App Card flow: three-swipe dispatch failed; retrying")
                } else {
                    Logger.add("App Card flow: three simultaneous upward swipes dispatched")
                }
                return true
            }

            // Wait 2 seconds after callback, then detect Home Launcher.
            3 -> return true

            4 -> {
                if (SystemClock.uptimeMillis() < appCardAfterSwipeAt) return true
                if (!isHomeLauncherVisible()) return true

                if (tapXY(341, 292)) {
                    appCardAfterSwipeStage = 5
                    Logger.add("App Card flow: Home (341,292) tapped for Quiz & Earn")
                } else {
                    Logger.add("App Card flow: Quiz & Earn Home tap dispatch failed")
                }
                return true
            }

            // Finish only after Quiz & Earn reaches foreground.
            5 -> {
                val foreground = rootInActiveWindow
                    ?.packageName?.toString() ?: ""
                if (foreground == CLONE_QUIZ_PKG) {
                    Logger.add("App Card flow: Quiz & Earn foreground verified; sequence complete")
                    appCardAfterSwipeStage = 0
                    appCardAfterSwipeAt = 0L
                }
                return true
            }

            else -> {
                appCardAfterSwipeStage = 0
                appCardAfterSwipeAt = 0L
                return true
            }
        }
    }

    private fun longPressXY(x: Int, y: Int): Boolean {
        val path = Path().apply {
            moveTo(x.toFloat(), y.toFloat())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(
                GestureDescription.StrokeDescription(path, 0L, 1100L)
            ).build()
        return dispatchGesture(gesture, null, null)
    }

    @Suppress("DEPRECATION")
    private fun handleCloningMethod(now: Long): Boolean {
        if (Store.cloneMethodStage(this) != 1) return false

        if (!Store.cloningMethod(this) || Store.appMode(this) != "clone") {
            Logger.add("Cloning Method: inactive mode; clearing pending sequence")
            Store.clearCloneMethod(this)
            return false
        }

        val app1 = Store.cloneApp(this, 1).trim()

        if (app1.isEmpty()) {
            Logger.add("Cloning Method: App 1 not selected")
            Store.clearCloneMethod(this)
            return true
        }

        if (now < Store.cloneMethodAt(this)) return false

        val homeIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
        val homePackage = packageManager.resolveActivity(
            homeIntent, 0
        )?.activityInfo?.packageName ?: "com.android.launcher3"

        val step = Store.cloneMethodStep(this)

        when (step) {
            0 -> {
                val homeRoot = getWindows().firstNotNullOfOrNull { window ->
                    window.root?.takeIf {
                        it.packageName?.toString() == homePackage
                    }
                } ?: rootInActiveWindow?.takeIf {
                    it.packageName?.toString() == homePackage
                } ?: return false

                val label = try {
                    val launcherIntent = Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setPackage(app1)

                    packageManager.queryIntentActivities(
                        launcherIntent, 0
                    ).firstOrNull()?.loadLabel(packageManager)?.toString()
                        ?: packageManager.getApplicationLabel(
                            packageManager.getApplicationInfo(app1, 0)
                        ).toString()
                } catch (e: Exception) {
                    Logger.add("Cloning Method: App 1 label error: ${e.message}")
                    Store.clearCloneMethod(this)
                    return true
                }

                val nodes = ArrayList<N>()
                collect(homeRoot, nodes, 0)

                val appIcon = nodes.firstOrNull { n ->
                    n.clickable &&
                    (n.text.trim().equals(label, true) ||
                     n.desc.trim().equals(label, true)) &&
                    n.r.width() > 0 && n.r.height() > 0
                }

                if (appIcon == null) return false

                if (longPressXY(
                    appIcon.r.centerX(),
                    appIcon.r.centerY()
                )) {
                    Store.setCloneMethodStep(this, 1)
                    Store.setCloneMethodAt(this, now + 1500L)
                    Logger.add("Cloning Method: App 1 icon long-press dispatched")
                } else {
                    Logger.add("Cloning Method: App 1 long-press failed")
                    Store.clearCloneMethod(this)
                }
                return true
            }

            1 -> {
                val popupRoots = getWindows().mapNotNull { it.root } +
                    listOfNotNull(rootInActiveWindow)

                var cloneNode: N? = null

                for (popupRoot in popupRoots) {
                    val nodes = ArrayList<N>()
                    collect(popupRoot, nodes, 0)

                    cloneNode = nodes.firstOrNull { n ->
                        n.cls == "android.widget.TextView" &&
                        n.text.trim() == "App clone" &&
                        n.desc.trim().isEmpty() &&
                        n.clickable
                    }

                    if (cloneNode != null) break
                }

                val exactNode = cloneNode ?: return false
                if (!clickNode(exactNode)) return false

                Store.setCloneMethodStep(this, 2)
                Store.setCloneMethodAt(this, now + 900L)
                Logger.add("Cloning Method: Exact App clone TextView clicked")
                return true
            }

            2 -> {
                val homeRoot = getWindows().firstNotNullOfOrNull { window ->
                    window.root?.takeIf {
                        it.packageName?.toString() == homePackage
                    }
                } ?: rootInActiveWindow?.takeIf {
                    it.packageName?.toString() == homePackage
                } ?: return false

                if (!tapXY(143, 292)) return false

                Store.setCloneMethodStep(this, 3)
                Store.setCloneMethodAt(this, now + 700L)
                Logger.add("Cloning Method: Home par fixed coordinate (143,292) tap dispatched for Captcha Earn")
                return true
            }

            3 -> {
                val foregroundPackage =
                    rootInActiveWindow?.packageName?.toString() ?: ""

                if (foregroundPackage != PKG) return false

                val w = resources.displayMetrics.widthPixels.toFloat()
                val h = resources.displayMetrics.heightPixels.toFloat()

                val gesture = GestureDescription.Builder()
                    .addStroke(
                        GestureDescription.StrokeDescription(
                            Path().apply {
                                moveTo(w * 0.20f, h * 0.84f)
                                lineTo(w * 0.20f, h * 0.16f)
                            }, 0L, 420L
                        )
                    )
                    .addStroke(
                        GestureDescription.StrokeDescription(
                            Path().apply {
                                moveTo(w * 0.50f, h * 0.84f)
                                lineTo(w * 0.50f, h * 0.16f)
                            }, 0L, 420L
                        )
                    )
                    .addStroke(
                        GestureDescription.StrokeDescription(
                            Path().apply {
                                moveTo(w * 0.80f, h * 0.84f)
                                lineTo(w * 0.80f, h * 0.16f)
                            }, 0L, 420L
                        )
                    )
                    .build()

                val dispatched = dispatchGesture(
                    gesture,
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(
                            completedGesture: GestureDescription
                        ) {
                            Store.setCloneMethodStep(this@QuizService, 4)
                            Store.setCloneMethodAt(
                                this@QuizService,
                                SystemClock.elapsedRealtime() + 2000L
                            )
                            Logger.add("Cloning Method: Three-finger swipe completed; waiting 2 seconds before Home detection")
                        }

                        override fun onCancelled(
                            cancelledGesture: GestureDescription
                        ) {
                            Store.setCloneMethodStep(this@QuizService, 4)
                            Store.setCloneMethodAt(
                                this@QuizService,
                                SystemClock.elapsedRealtime() + 2000L
                            )
                            Logger.add("Cloning Method: Swipe cancelled; checking Home after 2 seconds")
                        }
                    },
                    null
                )

                if (!dispatched) {
                    Logger.add("Cloning Method: Three-finger swipe dispatch failed")
                    Store.clearCloneMethod(this)
                } else {
                    Logger.add("Cloning Method: Three simultaneous upward strokes dispatched")
                }
                return true
            }

            4 -> {
                val homeRoot = getWindows().firstNotNullOfOrNull { window ->
                    window.root?.takeIf {
                        it.packageName?.toString() == homePackage
                    }
                } ?: rootInActiveWindow?.takeIf {
                    it.packageName?.toString() == homePackage
                } ?: return false

                if (!tapXY(341, 292)) return false

                Store.setCloneMethodStep(this, 5)
                Store.setCloneMethodAt(this, now + 2000L)
                Logger.add("Cloning Method: Home par fixed coordinate (341,292) tap dispatched for Quiz & Earn")
                return true
            }

            5 -> {
                val foregroundPackage =
                    rootInActiveWindow?.packageName?.toString() ?: ""

                if (foregroundPackage == CLONE_QUIZ_PKG) {
                    Logger.add("Cloning Method: Quiz & Earn package verified in foreground")
                } else {
                    Logger.add("Cloning Method: Quiz & Earn foreground verification failed; found=$foregroundPackage")
                }

                Store.clearCloneMethod(this)
                return true
            }

            else -> {
                Store.clearCloneMethod(this)
                return true
            }
        }
    }

    private fun clickNode(n: N): Boolean {
        if (n.clickable && n.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        return tapXY(n.r.centerX(), n.r.centerY())
    }

    private fun startMyOffersBackSequence() {
        myOffersBackRunnable?.let { handler.removeCallbacks(it) }
        myOffersBackInProgress = true
        myOffersBackCount = 0

        val task = object : Runnable {
            override fun run() {
                if (!myOffersBackInProgress) {
                    myOffersBackRunnable = null
                    return
                }

                back()
                myOffersBackCount++
                Logger.add("My Offers Back ${myOffersBackCount}/5")

                if (myOffersBackCount < 5) {
                    handler.postDelayed(this, 2000L)
                } else {
                    myOffersBackInProgress = false
                    myOffersBackRunnable = null
                    Logger.add("My Offers: 5 Back presses completed")
                }
            }
        }

        myOffersBackRunnable = task
        handler.post(task)
    }

    private fun back(): Boolean {
        return performGlobalAction(GLOBAL_ACTION_BACK)
    }


    // BACK_ON_REFERRAL_MISSIONS_PATCH
    private var referralMissionsBackHandled = false
    private var lastReferralMissionsBackAttempt = 0L

    private fun handleReferralMissionsBack(): Boolean {
        val targetPackages = setOf(PKG)
        // Back only when every exact text in a screen group is present.
        val requiredTextGroups = mutableListOf(
            listOf(
                "Invite Friends & Earn",
                "Get 300 coins when your friend makes their first withdrawal!"
            ),
            listOf(
                "Daily Login Reward",
                "Claim your daily bonus!"
            ),
            listOf(
                "Compete for daily & weekly bonus coins"
            )
        )

        val nodes = ArrayList<N>()
        var targetWindowFound = false

        for (window in getWindows()) {
            val windowRoot = window.root ?: continue
            val packageId = windowRoot.packageName?.toString() ?: continue
            if (packageId !in targetPackages) continue

            targetWindowFound = true
            collect(windowRoot, nodes, 0)
        }

        if (!targetWindowFound) {
            val root = rootInActiveWindow
            val packageId = root?.packageName?.toString() ?: ""
            if (root != null && packageId in targetPackages) {
                targetWindowFound = true
                collect(root, nodes, 0)
            }
        }

        if (!targetWindowFound) {
            referralMissionsBackHandled = false
            lastReferralMissionsBackAttempt = 0L
            return false
        }

        val exactTexts = nodes.flatMap { node ->
            listOf(node.text.toString().trim(), node.desc.toString().trim())
        }.filter { it.isNotEmpty() }.toSet()

        // Every text in at least one complete group must match exactly.
        val matched = requiredTextGroups.any { group ->
            group.all { required -> required in exactTexts }
        }

        if (!matched) {
            referralMissionsBackHandled = false
            lastReferralMissionsBackAttempt = 0L
            return false
        }

        if (referralMissionsBackHandled) return false

        val now = SystemClock.elapsedRealtime()
        if (now - lastReferralMissionsBackAttempt < 1200L) return false
        lastReferralMissionsBackAttempt = now

        if (back()) {
            referralMissionsBackHandled = true
            Logger.add("Referral/Missions detected; system Back action dispatched")
            return true
        }

        Logger.add("Referral/Missions detected; system Back action failed, will retry")
        return false
    }

    // ---------- main loop ----------
    private fun tick() {

        val dAt = Store.dumpAt(this)
        if (dAt > 0L && System.currentTimeMillis() >= dAt) {
            Store.setDumpAt(this, 0L)
            val rootOnlyDump = Store.rootDump(this)
            Store.setRootDump(this, false)
            val sb = StringBuilder()
            var total = 0
            val accessibleWindows = if (rootOnlyDump) emptyList() else getWindows()

            if (accessibleWindows.isNotEmpty()) {
                for ((windowIndex, window) in accessibleWindows.withIndex()) {
                    val rt = window.root ?: continue
                    val nodes = ArrayList<N>()
                    collect(rt, nodes, 0)

                    sb.append("===== WINDOW ").append(windowIndex + 1)
                        .append(" | package: ").append(rt.packageName)
                        .append(" | title: ").append(window.title ?: "")
                        .append(" | type: ").append(window.type)
                        .append(" | active: ").append(window.isActive)
                        .append(" | focused: ").append(window.isFocused)
                        .append(" =====\n")

                    var count = 0
                    for (n in nodes) {
                        if (count >= 250) break
                        if (n.r.height() < 20 && n.text.isEmpty() && n.desc.isEmpty()) continue

                        val cls = n.cls.substringAfterLast('.')
                        var line = "[${n.r.left},${n.r.top}][${n.r.right},${n.r.bottom}] | $cls | text=${n.text} | desc=${n.desc} | click=${n.clickable}"
                        if (line.length > 160) line = line.substring(0, 160)

                        sb.append(line).append("\n")
                        count++
                    }
                    total += count
                }
            } else {
                val rt = rootInActiveWindow
                if (rt != null) {
                    val nodes = ArrayList<N>()
                    collect(rt, nodes, 0)

                    sb.append("===== ACTIVE WINDOW | package: ")
                        .append(rt.packageName)
                        .append(" | window: ").append(lastClass)
                        .append(" =====\n")

                    for (n in nodes) {
                        if (total >= 250) break
                        if (n.r.height() < 20 && n.text.isEmpty() && n.desc.isEmpty()) continue

                        val cls = n.cls.substringAfterLast('.')
                        var line = "[${n.r.left},${n.r.top}][${n.r.right},${n.r.bottom}] | $cls | text=${n.text} | desc=${n.desc} | click=${n.clickable}"
                        if (line.length > 160) line = line.substring(0, 160)

                        sb.append(line).append("\n")
                        total++
                    }
                }
            }

            if (sb.isNotEmpty()) {
                Store.setScreen(this, sb.toString())
                Logger.add("multi-window screen dump saved ($total elements, ${accessibleWindows.size} windows)")
            }
        }
        // Referral/Missions detector runs even when Block or automation is ON.
        if (handleReferralMissionsBack()) return

        if (!Store.enabled(this)) return
        Update.check(this, 300000L)
        if (Update.blocked(this)) {
            if (!blockLogged) {
                blockLogged = true
                Logger.add("You need to update your application - naya APK install karo")
            }
            return
        }
        Approval.check(this, if (Approval.allowed(this)) 300000L else 1000L)
        if (!Approval.allowed(this)) {
            if (!apprLogged) {
                apprLogged = true
                Logger.add("Device is not Approved - Get Approval from Admin")
            }
            return
        }
        apprLogged = false

        val now = SystemClock.elapsedRealtime()

        if (handleCloningMethod(now)) return

        // My Offers confirmation: scan all accessible windows before other automation returns.
        val myOffersAddedMessages = listOf(
            "Your app has been added to My Offers. Complete milestones to earn more coins!",
            "Verification Successful!",
            "App added to your offers. Complete milestones to earn more!"
        )

        val myOffersAddedEarly = getWindows().any { window ->
            val windowRoot = window.root ?: return@any false
            val windowNodes = ArrayList<N>()
            collect(windowRoot, windowNodes, 0)
            windowNodes.any { node ->
                myOffersAddedMessages.any { message ->
                    node.text.contains(message, ignoreCase = true) ||
                    node.desc.contains(message, ignoreCase = true)
                }
            }
        }

        if (myOffersAddedEarly) {
            if (!myOffersAddedBack) {
                myOffersAddedBack = true
                if (Store.appMode(this) == "clone") {
                    val completedIndex = Store.nextCloneIndex(this)
                    Store.advanceCloneIndex(this)
                    Logger.add("My Offers confirmation detected for App Clone App $completedIndex; next clone: ${Store.nextCloneIndex(this)}")
                } else {
                    val completedIndex = Store.nextAppLinkIndex(this)
                    Store.advanceAppLinkIndex(this)
                    Logger.add("My Offers confirmation detected for App Link $completedIndex; next link: ${Store.nextAppLinkIndex(this)}")
                }
                Logger.add("My Offers: starting 5 Back presses")
                startMyOffersBackSequence()
            }
            return
        }

        if (myOffersBackInProgress) return
        myOffersAddedBack = false


        // Go Back action schedule hone ke dauran duplicate processing rokna.
        if (goBackActionPending) return

        // PACKAGE_ADDED broadcast miss ho jaye to expected App Link package poll karo.
        val expectedInstall = Store.firstInstallExpectedPackage(this)
        if (expectedInstall.isNotEmpty() && Store.isFirstInstallTracking(this)) {
            try {
                packageManager.getApplicationInfo(expectedInstall, 0)

                if (Store.captureFirstTrackedInstall(this, expectedInstall)) {
                    Store.queueFirstInstalledAppLaunch(this, expectedInstall)
                    Logger.add("FIRST APP INSTALLED | Package: $expectedInstall | Detected by package polling")
                    Logger.add("Newly installed app queued for automatic launch")
                }
            } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                // App abhi install nahi hui; next service tick mein dobara check hoga.
            } catch (e: Exception) {
                Logger.add("Install polling error for $expectedInstall: " + e.message)
            }
        }

        // First detected app ko open karo.
        val pendingApp = Store.pendingFirstInstalledApp(this)
        if (pendingApp.isNotEmpty()) {
            Store.clearPendingFirstInstalledApp(this)

            try {
                val appIntent = packageManager.getLaunchIntentForPackage(pendingApp)

                if (appIntent != null) {
                    appIntent.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )

                    startActivity(appIntent)
                    Store.setActiveFirstInstalledApp(this, pendingApp)
                    Store.setTargetGameLaunchAt(
                        this,
                        SystemClock.elapsedRealtime() + 132000L
                    )
                    Logger.add("First installed app opened: $pendingApp")
                    Logger.add("Target game will launch after 2.2 minutes")
                } else {
                    Logger.add("Installed app has no launch activity: $pendingApp")
                }
            } catch (e: Exception) {
                Logger.add("Installed app launch error: " + e.message)
            }
            return
        }

        // 2.2 minutes after opening the newly installed app, launch target game.
        val targetLaunchAt = Store.targetGameLaunchAt(this)

        // 2.2 minutes complete hone se pehle first installed app ko foreground mein rakho.
        if (targetLaunchAt > 0L && now < targetLaunchAt) {
            val firstApp = Store.activeFirstInstalledApp(this)
            val foregroundPkg = rootInActiveWindow?.packageName?.toString() ?: ""

            if (firstApp.isNotEmpty() &&
                foregroundPkg != firstApp &&
                now - lastFirstAppRetryAt >= 1500L
            ) {
                lastFirstAppRetryAt = now
                try {
                    val retryIntent = packageManager.getLaunchIntentForPackage(firstApp)
                    if (retryIntent != null) {
                        retryIntent.addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                        startActivity(retryIntent)
                        Logger.add("First installed app foreground se hati; dobara open ki: $firstApp")
                    } else {
                        Logger.add("First installed app launch intent nahi mila: $firstApp")
                    }
                } catch (e: Exception) {
                    Logger.add("First installed app retry error: " + e.message)
                }
            }
        }

        // Split-screen flow: target app -> Vivo three-finger swipe -> adjacent app.
        val splitStage = Store.splitFlowStage(this)

        if (splitStage == 1 && now >= Store.splitFlowAt(this)) {
            val foregroundPkg = rootInActiveWindow?.packageName?.toString() ?: ""
            if (foregroundPkg != PKG) {
                try {
                    val targetIntent = packageManager.getLaunchIntentForPackage(PKG)
                    if (targetIntent != null) {
                        targetIntent.addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                        startActivity(targetIntent)
                    } else {
                        Logger.add("Split flow: earning app launch intent nahi mila")
                        Store.clearSplitFlow(this)
                        return
                    }
                } catch (e: Exception) {
                    Logger.add("Split flow: earning app foreground error: " + e.message)
                    Store.clearSplitFlow(this)
                    return
                }
                Store.setSplitFlowAt(this, now + 1000L)
                return
            }

            val width = resources.displayMetrics.widthPixels.toFloat()
            val height = resources.displayMetrics.heightPixels.toFloat()
            val gesture = GestureDescription.Builder()

            for (xRatio in listOf(0.20f, 0.50f, 0.80f)) {
                val path = Path().apply {
                    moveTo(width * xRatio, height * 0.84f)
                    lineTo(width * xRatio, height * 0.16f)
                }
                gesture.addStroke(
                    GestureDescription.StrokeDescription(path, 0L, 420L)
                )
            }

            val accepted = dispatchGesture(
                gesture.build(),
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        Store.setSplitFlowStage(this@QuizService, 2)
                        Store.setSplitFlowAt(
                            this@QuizService,
                            SystemClock.elapsedRealtime() + 1000L
                        )
                        Logger.add("Vivo three-finger upward swipe completed")
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        Store.clearSplitFlow(this@QuizService)
                        Logger.add("Vivo three-finger swipe cancelled")
                    }
                },
                null
            )

            if (!accepted) {
                Store.clearSplitFlow(this)
                Logger.add("Vivo three-finger swipe dispatch nahi hua")
            }
            return
        }

        if (splitStage == 2 && now >= Store.splitFlowAt(this)) {
            try {
                val secondApp =
                    packageManager.getLaunchIntentForPackage("com.quiz.earn.money.game")

                if (secondApp != null) {
                    secondApp.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                    startActivity(secondApp)
                    Logger.add("Split flow: quiz app adjacent launch request sent")
                } else {
                    Logger.add("Split flow: com.quiz.earn.money.game launch intent nahi mila")
                }
            } catch (e: Exception) {
                Logger.add("Split flow: second app launch error: " + e.message)
            } finally {
                Store.clearSplitFlow(this)
            }
            return
        }

        if (targetLaunchAt > 0L && now >= targetLaunchAt) {
            Store.clearTargetGameLaunchAt(this)
            Store.clearActiveFirstInstalledApp(this)

            try {
                val launchIntent = packageManager.getLaunchIntentForPackage(PKG)
                if (launchIntent != null) {
                    launchIntent.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                    startActivity(launchIntent)

                    if (Store.splitScreen(this)) {
                        Store.clearSplitFlow(this)
                        Store.setSplitFlowStage(this, 1)
                        Store.setSplitFlowAt(this, now + 1200L)
                        Logger.add("132 seconds complete: earning app opened; swipe scheduled")
                    } else {
                        Logger.add("132 seconds complete: target game launched")
                    }
                } else {
                    Logger.add("Target game launch intent nahi mila")
                }
            } catch (e: Exception) {
                Logger.add("Target game launch error: " + e.message)
            }
            return
        }

        // Prefer Earning app window, even when another split-screen pane is focused.
        // If it is unavailable, preserve existing foreground-app handlers.
        // Never process Telegram or dispatch gestures to its window.
        val accessibleWindows = getWindows()

        // Separate post-card-swipe flow; does not enter Clone Method.
        if (handleAppCardAfterSwipe()) return

        // No-ad fallback: 10 seconds after the latest accepted Collect tap.
        // The existing exact Switch apps + Exit app detection below is unchanged.
        if (collectNoAdAt > 0L && !collectNoAdAdSeen &&
            now - collectNoAdAt >= 10000L &&
            switchExitRecentStage == 0 && appCardAfterSwipeStage == 0
        ) {
            if (performGlobalAction(GLOBAL_ACTION_RECENTS)) {
                switchExitRecentStage = 1
                switchExitSwipeRetryCount = 0
                switchExitSwipeCompletedAt = 0L
                switchExitCardMissingCount = 0
                Logger.add("Collect Gem: 10 seconds tak ad nahi mila; Recent Apps opened")
            } else {
                Logger.add("Collect Gem no-ad fallback: Recent Apps action failed")
            }
            collectNoAdAt = 0L
        }

        // Both exact texts must exist in the same popup window.
        // OEM popup package can be SystemUI or a vendor package such as Vivo.
        // clickable state and popup bounds are irrelevant.
        val popupRoots = accessibleWindows.mapNotNull { it.root } +
            listOfNotNull(rootInActiveWindow)

        val switchExitPopup = popupRoots.any { popupRoot ->
            val popupNodes = ArrayList<N>()
            collect(popupRoot, popupNodes, 0)

            val hasSwitchApps = popupNodes.any {
                it.text.trim().equals("Switch apps", ignoreCase = true) ||
                it.desc.trim().equals("Switch apps", ignoreCase = true)
            }
            val hasExitApp = popupNodes.any {
                it.text.trim().equals("Exit app", ignoreCase = true) ||
                it.desc.trim().equals("Exit app", ignoreCase = true)
            }

            hasSwitchApps && hasExitApp
        }

        val earningWindowPresent = accessibleWindows.any {
            it.root?.packageName?.toString() == PKG
        }

        if (switchExitRecentStage == 0 && switchExitPopup && earningWindowPresent &&
            now - lastSwitchExitRecentsAttemptAt >= 1200L
        ) {
            lastSwitchExitRecentsAttemptAt = now
            if (performGlobalAction(GLOBAL_ACTION_RECENTS)) {
                switchExitRecentStage = 1
                switchExitSwipeRetryCount = 0
                switchExitSwipeCompletedAt = 0L
                switchExitCardMissingCount = 0
                Logger.add("Both exact popup texts detected; Recent Apps opened")
            } else {
                Logger.add("Recent Apps action failed")
            }
            return
        }

        val recentAppCardTitle = "Ⅱ·Captcha Earn/Ⅱ·Quiz & Earn"
        var matchingRecentCard: Rect? = null

        for (window in accessibleWindows) {
            val root = window.root ?: continue
            val nodes = ArrayList<N>()
            collect(root, nodes, 0)

            val titleNode = nodes.firstOrNull {
                it.cls.endsWith("TextView") &&
                it.text.trim() == recentAppCardTitle
            } ?: continue

            var ancestor = titleNode.node.parent
            while (ancestor != null) {
                val bounds = Rect()
                ancestor.getBoundsInScreen(bounds)

                if (ancestor.className?.toString()?.endsWith("FrameLayout") == true &&
                    bounds.width() >= 500 && bounds.height() >= 1000
                ) {
                    matchingRecentCard = bounds
                    break
                }
                ancestor = ancestor.parent
            }

            if (matchingRecentCard != null) break
        }

        if (switchExitRecentStage == 1) {
            val card = matchingRecentCard
            val nowUptime = SystemClock.uptimeMillis()

            if (card != null &&
                nowUptime - lastSwitchExitSwipeAttemptAt >= 1000L
            ) {
                lastSwitchExitSwipeAttemptAt = nowUptime

                if (swipeRecentAppCard(card)) {
                    switchExitRecentStage = 2
                    Logger.add("Exact Recent Apps card found; upward swipe dispatched")
                } else {
                    Logger.add("Matching card found; swipe dispatch failed")
                }
            }
            return
        }

        if (switchExitRecentStage == 2) {
            val nowUptime = SystemClock.uptimeMillis()
            val swipeAge = nowUptime - switchExitSwipeCompletedAt

            if (switchExitSwipeCompletedAt > 0L &&
                matchingRecentCard == null &&
                swipeAge >= 700L
            ) {
                switchExitCardMissingCount++

                if (switchExitCardMissingCount >= 2) {
                    switchExitRecentStage = 0
                    switchExitSwipeCompletedAt = 0L
                    switchExitCardMissingCount = 0
                    switchExitSwipeRetryCount = 0

                    if (appCardAfterSwipeStage == 0) {
                        appCardAfterSwipeStage = 1
                        appCardAfterSwipeAt = 0L
                        Logger.add("Recent Apps target card disappeared; starting separate Home-to-app flow")
                    }
                }
            } else if (
                switchExitSwipeCompletedAt > 0L &&
                matchingRecentCard != null &&
                swipeAge >= 1800L
            ) {
                switchExitCardMissingCount = 0

                if (switchExitSwipeRetryCount < 2) {
                    switchExitSwipeRetryCount++
                    switchExitRecentStage = 1
                    switchExitSwipeCompletedAt = 0L
                    Logger.add("Recent Apps card still present; retrying swipe " +
                        switchExitSwipeRetryCount + "/2")
                } else {
                    switchExitRecentStage = 0
                    switchExitSwipeCompletedAt = 0L
                    switchExitSwipeRetryCount = 0
                    Logger.add("Recent Apps card remained after retries; sequence stopped")
                }
            } else {
                switchExitCardMissingCount = 0
            }
            return
        }

        // Split Screen: alag-alag app windows mein Go Back detect karo.
        if (Store.splitScreen(this)) {
            val goBackPackages = accessibleWindows.mapNotNull { window ->
                val windowRoot = window.root ?: return@mapNotNull null
                val windowNodes = ArrayList<N>()
                collect(windowRoot, windowNodes, 0)

                val hasGoBack = windowNodes.any {
                    it.text.trim().equals("Go Back", ignoreCase = true) ||
                    it.desc.trim().equals("Go Back", ignoreCase = true)
                }

                if (hasGoBack) windowRoot.packageName?.toString() else null
            }.distinct()

            if (goBackPackages.size < 2) {
                splitGoBackHandled = false
            }

            if (goBackPackages.size >= 2 &&
                !splitGoBackHandled &&
                now - lastGoBackLaunch >= 5000L
            ) {
                splitGoBackHandled = true
                lastGoBackLaunch = now

                if (Store.block(this)) {
                    Logger.add("Block ON: split-screen Double Go Back action skipped; Home text detection continues")
                } else {
                    goBackActionPending = true
                    Logger.add("Split Screen: Go Back detected; 3-second delay started")

                    handler.postDelayed({
                        try {
                            if (!Store.block(this@QuizService)) {
                                Logger.add("Split Screen: 3-second wait complete; Home action")
                                handler.postDelayed({
                                    try {
                                        if (Store.cloningMethod(this@QuizService)) {
                                            val home = Intent(Intent.ACTION_MAIN).apply {
                                                addCategory(Intent.CATEGORY_HOME)
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            startActivity(home)
                                            Store.startCloneMethod(this@QuizService)
                                            Logger.add("Cloning Method: Home opened; searching App 1")
                                        } else {
                                            val launch = packageManager.getLaunchIntentForPackage(packageName)
                                            if (launch != null) {
                                                launch.putExtra("AUTO_OPEN_NEXT_APP_LINK", true)
                                                launch.addFlags(
                                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                                                )
                                                startActivity(launch)
                                                Logger.add("Home ke baad CaptchaHelper open kiya")
                                            } else {
                                                Logger.add("CaptchaHelper launch intent nahi mila")
                                            }
                                        }
                                    } catch (e: Exception) {
                                        Logger.add("CaptchaHelper launch error: " + e.message)
                                    } finally {
                                        goBackActionPending = false
                                    }
                                }, 700L)
                            } else {
                                goBackActionPending = false
                                Logger.add("Block ON: delayed split-screen Go Back action skipped")
                            }
                        } catch (e: Exception) {
                            goBackActionPending = false
                            Logger.add("Delayed split-screen Go Back error: " + e.message)
                        }
                    }, 3000L)
                }

                if (!Store.block(this)) return
            }
        } else {
            splitGoBackHandled = false
        }

        val targetWindow = accessibleWindows.firstOrNull {
            it.root?.packageName?.toString() == PKG
        }
        val root = targetWindow?.root
            ?: rootInActiveWindow?.takeIf {
                it.packageName?.toString() != "org.telegram.messenger"
            }
            ?: return
        val pkg = root.packageName?.toString() ?: ""

        val windowBounds = Rect()
        root.getBoundsInScreen(windowBounds)
        if (windowBounds.width() <= 0 || windowBounds.height() <= 0) return

        val windowLeft = windowBounds.left
        val windowTop = windowBounds.top
        val sw = windowBounds.width()
        val sh = windowBounds.height()
        val sc = minOf(sw / 1080f, sh / 2392f)
        ClickText.step(this, SystemClock.elapsedRealtime())
        val isSplitWindow = sw < 900 || sh < 1800

        val numberTopMin = if (isSplitWindow) 100f * sc else 400f
        val numberBottomMax = if (isSplitWindow) 1100f * sc else 900f
        val numberLeftMin = if (isSplitWindow) 20f * sc else 200f
        val numberRightMax = if (isSplitWindow) 900f * sc else 900f

        val questionTopMin = if (isSplitWindow) 100f * sc else 430f
        val questionTopMax = if (isSplitWindow) 900f * sc else 640f
        val questionLeftMax = if (isSplitWindow) 200f * sc else 200f

        // Vivo App Store foreground mein ho to Back repeat karo.
        if (pkg == "com.vivo.appstore") {
            if (now - lastVivoBackAt >= 500L) {
                lastVivoBackAt = now
                back()
                Logger.add("Vivo App Store foreground: Back pressed")
            }
            return
        }

        if (pkg == Hub.PKG) {
            Hub.step(this, root, now)
        }

        if (pkg != PKG && !(pkg == "com.earn.money.online.cash.earning" && isAdClass(lastClass))) {
            wasAd = false
            stopAdBackSequence()
            // App Link 1 se khule Play Store page par Install detect karo.
            if (pkg == "com.android.vending") {
                val expectedPackage = Store.pendingInstallPackage(this)
                val pendingAt = Store.pendingInstallAt(this)
                val age = now - pendingAt

                // App Link session mein purana target timestamp use na ho.
                if (expectedPackage.isNotEmpty()) {
                    lastTargetSeenAt = 0L
                }

                if (expectedPackage.isNotEmpty() && pendingAt > 0L &&
                    age in 0L..30000L
                ) {
                    val playNodes = ArrayList<N>()
                    collect(root, playNodes, 0)

                    val install = playNodes.firstOrNull {
                        it.text.trim().equals("Install", ignoreCase = true) ||
                        it.desc.trim().equals("Install", ignoreCase = true)
                    }

                    if (install != null) {
                        Logger.add("Play Store Install found for App Link target: $expectedPackage")
                        clickNode(install)
                        Store.clearPendingInstall(this)
                    }
                    return
                }

                if (expectedPackage.isNotEmpty() && age > 30000L) {
                    Store.clearPendingInstall(this)
                    Logger.add("Play Store install session expired")
                }

                // App Link Play Store: 10-second Back hold.
                val appLinkOpenedAt = Store.appLinkOpenedAt(this)
                if (appLinkOpenedAt > 0L &&
                    now - appLinkOpenedAt in 0L until 10000L
                ) {
                    return
                }

                // Target app ke andar se Play Store khula ho to Back.
                if (lastTargetSeenAt > 0L &&
                    now - lastTargetSeenAt < 20000L
                ) {
                    lastTargetSeenAt = 0L
                    back()
                    Logger.add("Target app se Play Store khula, Back dabaya")
                    return
                }
            }

            // Existing ad ke baad Play Store/Chrome Back logic.
            if ((pkg == "com.android.vending" || pkg == "com.android.chrome") &&
                now - lastAdTime < 20000L && backs < 3
            ) {
                backs++
                back()
                Logger.add("ad ke baad Play Store/Chrome khula, Back dabaya ($backs)")
            }
            return
        }

        lastTargetSeenAt = now

        val nodes = ArrayList<N>()
        collect(root, nodes, 0)

        // HOME_TEXT_REPEAT_PATCH: text-only paired screen detection.
        val homeScenarios = listOf(
            listOf("Report a Problem", "Let us know if something isn't working"),
            listOf("Your Balance", "Manage your earnings"),
            listOf("Events", "Giveaways"),
            listOf("Tasks", "My Submissions")
        )

        val visibleHomeScenario = homeScenarios.firstOrNull { pair ->
            pair.all { required ->
                nodes.any { n ->
                    n.text.trim().equals(required, ignoreCase = true) &&
                    (
                        n.cls.endsWith("TextView") ||
                        (required == "My Submissions" && n.cls.endsWith("Button") && n.clickable)
                    )
                }
            }
        }?.joinToString("|") ?: ""

        if (visibleHomeScenario.isEmpty()) {
            homeTextScenario = ""
            homeTextLastTap = 0L
        } else {
            if (homeTextScenario != visibleHomeScenario) {
                homeTextScenario = visibleHomeScenario
                homeTextLastTap = 0L
            }

            val homeButton = nodes.firstOrNull {
                it.cls.endsWith("Button") &&
                it.text.trim().equals("Home", ignoreCase = true) &&
                it.clickable
            }

            if (homeButton != null &&
                (homeTextLastTap == 0L || now - homeTextLastTap >= 2000L)
            ) {
                val x = homeButton.r.centerX()
                val y = homeButton.r.centerY()

                if (tapXY(x, y)) {
                    homeTextLastTap = now
                    Logger.add("Home text scenario: center gesture tap dispatched")
                } else {
                    Logger.add("Home text scenario: gesture dispatch failed")
                }
            }
        }




        // Split Screen OFF: existing single Go Back behavior.
        val goBackButton = nodes.firstOrNull {
            it.text.trim().equals("Go Back", ignoreCase = true) ||
            it.desc.trim().equals("Go Back", ignoreCase = true)
        }
        if (!Store.splitScreen(this) && goBackButton != null && now - lastGoBackLaunch >= 5000L) {
            lastGoBackLaunch = now
            goBackActionPending = true
            Logger.add("Go Back detected; CaptchaHelper 3 seconds baad open hoga")

            handler.postDelayed({
                try {
                    val launch = packageManager.getLaunchIntentForPackage(packageName)
                    if (launch != null) {
                        launch.putExtra("AUTO_OPEN_NEXT_APP_LINK", true)
                        launch.addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                        startActivity(launch)
                        Logger.add("3-second delay ke baad CaptchaHelper open kiya")
                    } else {
                        Logger.add("CaptchaHelper launch intent nahi mila")
                    }
                } catch (e: Exception) {
                    Logger.add("CaptchaHelper launch error: " + e.message)
                } finally {
                    goBackActionPending = false
                }
            }, 3000L)
            return
        }

        // Mega Offer Claim Now
        val hasMegaOfferCard = nodes.any {
            it.text.trim().equals("MEGA OFFER", ignoreCase = true) ||
            it.desc.trim().equals("MEGA OFFER", ignoreCase = true)
        }

        val megaClaimNow = nodes.firstOrNull {
            it.text.trim().equals("Claim Now", ignoreCase = true) ||
            it.desc.trim().equals("Claim Now", ignoreCase = true)
        }

        if (hasMegaOfferCard && megaClaimNow != null &&
            now - lastMegaClaimTap >= 5000L
        ) {
            lastMegaClaimTap = now
            val x = megaClaimNow.r.centerX()
            val y = megaClaimNow.r.centerY()
            Logger.add("Mega Offer Claim Now tap: x=$x y=$y")
            tapXY(x, y)
            return
        }

        // Mega Offer aur Super Offer screens ki alag scroll detection
        val megaScreen = nodes.any {
            it.text.trim().equals("Mega Offer", ignoreCase = true)
        } && nodes.any {
            it.text.trim().equals("Mega Gems Collected", ignoreCase = true)
        }

        val superScreen = nodes.any {
            it.text.trim().equals("Super Offer", ignoreCase = true)
        } && nodes.any {
            it.text.trim().equals("Gems Collected!", ignoreCase = true)
        }

        if (megaScreen || superScreen) {
            val alreadyScrolled = if (megaScreen) megaScreenScrolled else superScreenScrolled

            if (!alreadyScrolled) {
                val path = Path().apply {
                    moveTo(windowLeft + sw * 0.5f, windowTop + sh * 0.75f)
                    lineTo(windowLeft + sw * 0.5f, windowTop + sh * 0.30f)
                }

                val gesture = GestureDescription.Builder()
                    .addStroke(
                        GestureDescription.StrokeDescription(path, 0L, 450L)
                    )
                    .build()

                if (dispatchGesture(gesture, null, null)) {
                    if (megaScreen) megaScreenScrolled = true
                    if (superScreen) superScreenScrolled = true
                    Logger.add("Offer screen: upward scroll dispatched")
                }
                return
            }
        } else {
            megaScreenScrolled = false
            superScreenScrolled = false
        }

        val targetText = "Go to Mega Offer"
        val megaOffer = nodes.firstOrNull {
            it.text.contains(targetText, ignoreCase = true) ||
            it.desc.contains(targetText, ignoreCase = true)
        }

        if (megaOffer != null && now - lastMegaOfferTap >= 2500L) {
            lastMegaOfferTap = now

            val x = megaOffer.r.centerX()
            val y = megaOffer.r.centerY()

            Logger.add("Mega Offer direct tap: x=$x y=$y")
            tapXY(x, y)
            return
        }

        val offerRelatedScreen = nodes.any {
            it.text.contains("offer", ignoreCase = true) ||
            it.desc.contains("offer", ignoreCase = true)
        }

        if (megaOffer != null) {
            megaOfferMissingLogged = false
        } else if (offerRelatedScreen && !megaOfferMissingLogged) {
            megaOfferMissingLogged = true
            Logger.add("Mega Offer not found in accessibility nodes")
        } else if (!offerRelatedScreen) {
            megaOfferMissingLogged = false
        }

        // Start Offer: visible button ko har 500ms par repeat tap karo
        val startOffer = nodes.firstOrNull {
            it.cls.endsWith("Button") &&
            it.text.trim().equals("Start Offer", ignoreCase = true)
        }

        if (startOffer != null && now - lastStartOfferTap >= 500L) {
            lastStartOfferTap = now
            val x = startOffer.r.centerX()
            val y = startOffer.r.centerY()
            Logger.add("Start Offer repeat tap: x=$x y=$y")
            tapXY(x, y)
            return
        } else if (startOffer != null) {
            return
        }

        // Collect Gem & Continue
        for (n in nodes) {
            if (n.cls.endsWith("Button") && n.text.startsWith("Collect Gem")) {
                lastClass = ""
                wasAd = false
                stopAdBackSequence()
                if (now - lastCollect >= CGUARD_MS) {
                    lastCollect = now
                    collectNoAdAt = now
                    collectNoAdAdSeen = false
                    tapXY(n.r.centerX(), n.r.centerY())
                    Logger.add("Collect Gem & Continue dabaya; 10-second no-ad timer started")
                }
                return
            }
        }

        // Number matching question (Accessibility text, no OCR)
        val numberNode = nodes.firstOrNull { n ->
            n.cls.endsWith("TextView") &&
            n.text.trim().matches(Regex("\\d{3,}")) &&
            (n.r.top - windowTop) >= numberTopMin &&
            (n.r.bottom - windowTop) <= numberBottomMax &&
            (n.r.left - windowLeft) >= numberLeftMin &&
            (n.r.right - windowLeft) <= numberRightMax &&
            n.r.width() >= 100 * sc &&
            n.r.height() >= 80 * sc
        }

        if (numberNode != null) {
            val target = numberNode.text.trim()
            val match = nodes.firstOrNull { n ->
                n.cls.endsWith("Button") &&
                n.clickable &&
                n.text.trim() == target
            }

            if (match != null) {
                if (target != lastNumber || now - lastNumberTap >= GUARD_MS) {
                    lastNumber = target
                    lastNumberTap = now
                    tapXY(match.r.centerX(), match.r.centerY())
                    Logger.add("number match: $target tap kiya")
                }
                return
            }
        }

        // Sawal + options
        var q = ""
        val opts = ArrayList<Opt>()
        val questionCandidates = ArrayList<N>()
        var firstOptionTop = Int.MAX_VALUE

        for (n in nodes) {
            if (n.cls.endsWith("Button")) {
                val t = n.text
                if (t.length >= 3 && t[0] in 'A'..'D' && t[1] == ' ') {
                    opts.add(Opt(t.substring(0, 1), t.substring(2), n.r.centerX(), n.r.centerY()))
                    if (n.r.top < firstOptionTop) {
                        firstOptionTop = n.r.top
                    }
                }
            } else if (n.cls.endsWith("TextView")) {
                if (n.text.isNotBlank() &&
                    (n.r.top - windowTop) >= questionTopMin &&
                    (n.r.top - windowTop) < questionTopMax &&
                    (n.r.left - windowLeft) < questionLeftMax
                ) {
                    questionCandidates.add(n)
                }
            }
        }

        // Heading jaise MATH ko chhodkar options se turant pehle wala sawal chuno.
        val questionNode = questionCandidates
            .filter { it.r.bottom < firstOptionTop }
            .maxByOrNull { it.r.top }

        q = questionNode?.text ?: ""
        if (q.isNotEmpty() && opts.isNotEmpty()) {
            lastClass = ""
            wasAd = false
            stopAdBackSequence()
            answerStep(q, opts, now)
            return
        }

        // Ad
        if (isAdClass(lastClass)) {
            lastAdTime = now
            adStep(nodes, now, sc, sw, sh)
        } else {
            wasAd = false
            stopAdBackSequence()
        }
    }

    private fun answerStep(q: String, opts: List<Opt>, now: Long) {
        if (q == lastQ && now - lastTap < GUARD_MS) return
        val raw = Store.answers(this)
        if (raw != answersRaw) {
            answersRaw = raw
            answers = Logic.parseAnswers(raw)
        }
        var ans: String? = answers[Logic.norm(q)]
        if (ans == null) ans = Logic.calc(q)
        if (ans == null) {
            Store.addUnknown(this, q)
            Logger.add("jawab nahi pata: $q")
            lastQ = q
            lastTap = now + 52000L
            return
        }
        val pick = Logic.pick(ans, opts)
        lastQ = q
        lastTap = now
        if (pick == null) {
            Logger.add("options mein jawab nahi mila: $q (jawab: $ans)")
            lastTap = now + 52000L
            return
        }
        tapXY(pick.cx, pick.cy)
        Logger.add("sawal: $q -> ${pick.letter} ($ans)")
    }

    private fun adStep(nodes: List<N>, now: Long, sc: Float, w: Int, h: Int) {
        val ox = nodes.firstOrNull()?.r?.left ?: 0
        val oy = nodes.firstOrNull()?.r?.top ?: 0
        for (n0 in nodes) n0.r.offset(-ox, -oy)
        try {
            adStepRun(nodes, now, w, h, ox, oy)
        } finally {
            for (n0 in nodes) n0.r.offset(ox, oy)
        }
    }

    // AD_BACK_90_SEQUENCE_PATCH
    private fun stopAdBackSequence() {
        adBackRunnable?.let { handler.removeCallbacks(it) }
        adBackRunnable = null
    }

    private fun startAdBackSequence() {
        if (adBackRunnable != null) return

        var count = 0
        val task = object : Runnable {
            override fun run() {
                if (!wasAd || !isAdClass(lastClass)) {
                    adBackRunnable = null
                    return
                }

                if (count >= 90) {
                    adBackRunnable = null
                    Logger.add("Ad fallback: 90 Back presses completed")
                    return
                }

                count++
                val success = back()
                Logger.add("Ad fallback Back $count/90: " +
                    if (success) "pressed" else "failed")

                if (count < 90 && wasAd && isAdClass(lastClass)) {
                    handler.postDelayed(this, 1000L)
                } else {
                    adBackRunnable = null
                    if (count >= 90) {
                        Logger.add("Ad fallback: 90 Back presses completed")
                    }
                }
            }
        }

        adBackRunnable = task
        handler.post(task)
    }

    private fun adStepRun(nodes: List<N>, now: Long, w: Int, h: Int, ox: Int, oy: Int) {
        val sc = Math.min(w, h) / 1080f
        if (!wasAd) {
            wasAd = true
            if (collectNoAdAt > 0L) {
                collectNoAdAdSeen = true
                collectNoAdAt = 0L
            }
            adSeen = now
            adTries = 0
            lastAdTry = 0L
            backs = 0
            debugSaved = false
            Logger.add("ad mila")
        }
        if (now - adSeen < AD_WAIT_MS) return

        if (adTries >= AD_MAX) return
        if (now - lastAdTry < 500L) return
        adTries++

        val ig = nodes.filter { isIgnoredIcon(it) }
        var label: N? = null
        var corner: N? = null
        for (n in nodes) {
            val bw = n.r.width()
            val bh = n.r.height()
            if (bw <= 0 || bh <= 0) continue
            if (n.r.right <= 0 || n.r.left >= w || n.r.bottom <= 0 || n.r.top >= h) continue
            if ((label == null || cornerDist(n, w) < cornerDist(label, w)) && n.r.centerY() < h / 2) {
                val t = n.text.trim().lowercase()
                val d = n.desc.trim().lowercase()
                if ((t.isNotEmpty() && AD_LABELS.contains(t)) || (d.isNotEmpty() && AD_LABELS.contains(d))) {
                    label = n
                }
            }
            if ((corner == null || cornerDist(n, w) < cornerDist(corner, w)) &&
                n.r.top < 400 * sc && !Regex("privacy|install|download|open|play|%3d|gclid").containsMatchIn((n.desc + n.text).lowercase()) && (n.desc + n.text).length <= 20 && !nearIgnored(n, ig) &&
                bw >= 40 * sc && bw <= 300 * sc && bh >= 40 * sc && bh <= 300 * sc &&
                (n.r.left < 0.324f * w || n.r.right > 0.676f * w)
            ) {
                corner = n
            }
        }
        val target = label ?: nodes.firstOrNull { lastClass.lowercase().contains("inmobi") && it.cls.endsWith("TextView") && it.text.isEmpty() && it.desc.isEmpty() && it.r.width() in (60 * sc).toInt()..(80 * sc).toInt() && it.r.height() in (60 * sc).toInt()..(80 * sc).toInt() && it.r.left in (30 * sc).toInt()..(60 * sc).toInt() && it.r.top in (90 * sc).toInt()..(140 * sc).toInt() } ?: corner ?: nodes.firstOrNull { it.desc.trim().lowercase() == "back" && it.r.width() >= 30 * sc && it.r.width() <= 300 * sc && it.r.height() >= 30 * sc && it.r.height() <= 300 * sc && it.r.left >= 0 && it.r.right <= w && it.r.top >= 0 && it.r.bottom <= h }
        if (target != null) {
            stopAdBackSequence()
            if (!isAdClass(lastClass)) return
            tapXY(target.r.centerX() + ox, target.r.centerY() + oy)
            lastAdTry = now
            val kind = if (label != null) "label" else "icon"
            Logger.add("ad: tap kiya ($adTries) ${target.r.centerX()},${target.r.centerY()} [$kind]")
            if (adTries == 6 && !debugSaved) {
                debugSaved = true
                saveDebug(nodes)
            }
        } else {
            Logger.add("ad: Close/Skip button nahi mila ($adTries)")
            startAdBackSequence()
            if (!debugSaved) {
                debugSaved = true
                saveDebug(nodes)
            }
        }
    }

    private fun saveDebug(nodes: List<N>) {
        val sb = StringBuilder()
        for (n in nodes) {
            val cls = n.cls.substringAfterLast('.')
            sb.append("[${n.r.left},${n.r.top}][${n.r.right},${n.r.bottom}] | $cls | text=${n.text} | desc=${n.desc}\n")
        }
        Store.setDebug(this, sb.toString())
    }
}
