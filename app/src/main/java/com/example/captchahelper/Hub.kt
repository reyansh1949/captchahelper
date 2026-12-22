package com.example.captchahelper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

// Hub app ki Home screen par SIRF "Mega Offer" box kholta hai.
object Hub {
    const val PKG = "com.earn.money.online.cash.earning"
    private const val GAP_MS = 2000L
    private var last = 0L

    private class Found {
        var home = false
        var box: Rect? = null
    }

    private fun walk(n: AccessibilityNodeInfo, f: Found, depth: Int) {
        val t = (n.text?.toString() ?: "").replace("\n", " ")

        if (t == "COIN BALANCE") f.home = true

        val cls = n.className?.toString() ?: ""

        if (cls.endsWith("Button") &&
            t.startsWith("Mega Offer") &&
            t.contains("Claim now")) {

            val r = Rect()
            n.getBoundsInScreen(r)

            if (f.box == null) f.box = r
        }

        if (depth > 40) return

        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            walk(c, f, depth + 1)
        }
    }

    fun step(
        svc: AccessibilityService,
        root: AccessibilityNodeInfo,
        now: Long
    ) {
        if (now - last < GAP_MS) return

        val f = Found()
        walk(root, f, 0)

        val b = f.box

        if (!f.home || b == null) return

        val rb = Rect()
        root.getBoundsInScreen(rb)

        if (b.width() <= 0 ||
            b.height() <= 0 ||
            !rb.contains(b.centerX(), b.centerY())) return

        last = now

        val p = Path()
        p.moveTo(b.centerX().toFloat(), b.centerY().toFloat())

        val g = GestureDescription.Builder()
            .addStroke(
                GestureDescription.StrokeDescription(p, 0L, 50L)
            )
            .build()

        svc.dispatchGesture(g, null, null)

        Logger.add("Hub: Mega Offer box dabaya (sirf kholne ke liye)")
    }
}
