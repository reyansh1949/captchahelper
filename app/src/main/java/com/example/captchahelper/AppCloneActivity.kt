package com.example.captchahelper

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class AppCloneActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var count: TextView
    private lateinit var search: EditText
    private val selected = linkedSetOf<String>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }
        val title = TextView(this).apply {
            text = "App Clone — Select Apps"
            textSize = 21f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        root.addView(title)
        count = TextView(this).apply { setPadding(0, dp(8), 0, dp(8)) }
        root.addView(count)
        search = EditText(this).apply {
            hint = "Search installed apps"
            setSingleLine(true)
        }
        root.addView(search)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(list) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val cancel = Button(this).apply {
            text = "Cancel"
            setOnClickListener { finish() }
        }
        val save = Button(this).apply {
            text = "Save (max 40)"
            setOnClickListener { saveSelection() }
        }
        actions.addView(cancel, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(save, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(actions)
        setContentView(root)

        selected.addAll(Store.cloneApps(this))
        search.addTextChangedListener(object : android.text.TextWatcher {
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
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(launcher, 0)
            .mapNotNull { ri ->
                val info = ri.activityInfo?.applicationInfo ?: return@mapNotNull null
                val pkg = info.packageName ?: return@mapNotNull null
                val system = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                    (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                if (system || pkg == packageName) return@mapNotNull null
                Pair(ri.loadLabel(packageManager).toString(), pkg)
            }
            .distinctBy { it.second }
            .filter { it.first.lowercase().contains(query) || it.second.lowercase().contains(query) }
            .sortedBy { it.first.lowercase() }

        list.removeAllViews()
        count.text = "Selected: ${selected.size} / 40"
        if (apps.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "No matching user-installed apps found"
                setPadding(0, dp(16), 0, dp(16))
            })
            return
        }
        apps.forEach { (name, pkg) ->
            val check = CheckBox(this).apply {
                text = "$name\n$pkg"
                textSize = 14f
                isChecked = selected.contains(pkg)
                setOnCheckedChangeListener { _, checked ->
                    if (checked && !selected.contains(pkg) && selected.size >= 40) {
                        isChecked = false
                        Toast.makeText(this@AppCloneActivity, "Maximum 40 apps allowed", Toast.LENGTH_SHORT).show()
                        return@setOnCheckedChangeListener
                    }
                    if (checked) selected.add(pkg) else selected.remove(pkg)
                    count.text = "Selected: ${selected.size} / 40"
                }
            }
            list.addView(check)
            list.addView(View(this).apply { setBackgroundColor(0xFFDDDDDD.toInt()) },
                LinearLayout.LayoutParams(-1, dp(1)))
        }
    }

    private fun saveSelection() {
        if (selected.size > 40 || !Store.setCloneApps(this, selected)) {
            Toast.makeText(this, "Could not save selection (maximum 40)", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "${selected.size} apps saved", Toast.LENGTH_SHORT).show()
        setResult(RESULT_OK)
        finish()
    }
}
