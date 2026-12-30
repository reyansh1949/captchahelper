package com.example.captchahelper

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class AppCloneActivity : Activity() {
    companion object {
        const val EXTRA_SLOT_INDEX = "CLONE_SLOT_INDEX"
        const val EXTRA_SELECTED_PACKAGE = "CLONE_SELECTED_PACKAGE"
    }

    private lateinit var list: LinearLayout
    private lateinit var search: EditText
    private var slot = 0
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        slot = intent.getIntExtra(EXTRA_SLOT_INDEX, 0)
        if (slot !in 1..40) { finish(); return }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }
        root.addView(TextView(this).apply {
            text = "Select app for App $slot"
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        search = EditText(this).apply { hint = "Search installed user apps"; setSingleLine(true) }
        root.addView(search)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(Button(this).apply {
            text = "Clear App $slot"
            setOnClickListener { returnSelection("") }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(Button(this).apply {
            text = "Cancel"
            setOnClickListener { setResult(RESULT_CANCELED); finish() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(actions)
        setContentView(root)

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { loadApps() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        loadApps()
    }

    @Suppress("DEPRECATION")
    private fun loadApps() {
        if (!::list.isInitialized) return
        val query = search.text.toString().trim().lowercase()
        val current = Store.cloneApp(this, slot)
        val usedElsewhere = Store.cloneApps(this).toMutableSet().apply { remove(current) }
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(launcher, 0).mapNotNull { ri ->
            val info = ri.activityInfo?.applicationInfo ?: return@mapNotNull null
            val pkg = info.packageName ?: return@mapNotNull null
            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (isSystem || pkg == packageName || usedElsewhere.contains(pkg)) return@mapNotNull null
            Pair(ri.loadLabel(packageManager).toString(), pkg)
        }.distinctBy { it.second }
            .filter { it.first.lowercase().contains(query) || it.second.lowercase().contains(query) }
            .sortedBy { it.first.lowercase() }

        list.removeAllViews()
        if (apps.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "No matching available user apps found"
                setPadding(0, dp(16), 0, dp(16))
            })
            return
        }
        apps.forEach { (name, pkg) ->
            list.addView(Button(this).apply {
                text = "$name\n$pkg"
                isAllCaps = false
                setOnClickListener { returnSelection(pkg) }
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
            list.addView(View(this).apply { setBackgroundColor(0xFFDDDDDD.toInt()) },
                LinearLayout.LayoutParams(-1, dp(1)))
        }
    }

    private fun returnSelection(packageId: String) {
        val result = Intent().apply {
            putExtra(EXTRA_SLOT_INDEX, slot)
            putExtra(EXTRA_SELECTED_PACKAGE, packageId)
        }
        setResult(RESULT_OK, result)
        finish()
    }
}
