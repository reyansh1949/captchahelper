package com.example.captchahelper

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var banner: TextView
    private lateinit var updateBtn: Button
    private lateinit var content: ScrollView
    private val cloneSlotLabels = mutableListOf<TextView>()
    private val CLONE_SLOT_REQUEST = 7401
    private lateinit var approvalBox: LinearLayout
    private lateinit var developerSettingsBtn: Button
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            val blocked = Update.blocked(this@MainActivity)
            banner.visibility = if (blocked) View.VISIBLE else View.GONE
            updateBtn.visibility = if (blocked) View.VISIBLE else View.GONE
            val approved = Approval.allowed(this@MainActivity)
            DeveloperApproval.check(this@MainActivity, 60000L)
            if (::developerSettingsBtn.isInitialized) {
                developerSettingsBtn.visibility =
                    if (approved && DeveloperApproval.allowed(this@MainActivity)) View.VISIBLE else View.GONE
            }
            approvalBox.visibility =
                if (!blocked && !approved) View.VISIBLE else View.GONE
            content.visibility =
                if (!blocked && approved) View.VISIBLE else View.GONE
            status.text = if (serviceOn()) "Service: ON" else "Service: OFF"
            handler.postDelayed(this, 1000)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun label(t: String): TextView {
        val tv = TextView(this)
        tv.text = t
        tv.textSize = 16f
        tv.setPadding(0, dp(16), 0, dp(4))
        tv.setTypeface(tv.typeface, android.graphics.Typeface.BOLD)
        return tv
    }

    private fun serviceOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.contains(packageName + "/" + QuizService::class.java.name)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(16), dp(16), dp(32))

        val title = TextView(this)
        title.text = "CaptchaHelper"
        title.textSize = 22f
        col.addView(title)

        status = TextView(this)
        status.setPadding(0, dp(8), 0, dp(8))
        col.addView(status)

        val open = Button(this)
        open.text = "Open Accessibility Settings"
        open.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        col.addView(open)

        val sw = Switch(this)
        sw.isChecked = Store.enabled(this)
        sw.text = "Helper — ${if (sw.isChecked) "ON" else "OFF"}"
        sw.setOnCheckedChangeListener { _, on ->
            Store.setEnabled(this, on)
            sw.text = "Helper — ${if (on) "ON" else "OFF"}"
        }
        sw.setPadding(0, dp(12), 0, dp(12))
        col.addView(sw)

        val splitScreenSwitch = Switch(this)
        splitScreenSwitch.isChecked = Store.splitScreen(this)
        splitScreenSwitch.text = "Split Screen — ${if (splitScreenSwitch.isChecked) "ON" else "OFF"}"
        splitScreenSwitch.setOnCheckedChangeListener { _, on ->
            Store.setSplitScreen(this, on)
            splitScreenSwitch.text = "Split Screen — ${if (on) "ON" else "OFF"}"
        }
        splitScreenSwitch.setPadding(0, dp(12), 0, dp(12))
        col.addView(splitScreenSwitch)

        val cloningMethodSwitch = Switch(this)
        cloningMethodSwitch.isChecked = Store.cloningMethod(this)
        cloningMethodSwitch.text =
            "Cloning Method — ${if (cloningMethodSwitch.isChecked) "ON" else "OFF"}"

        cloningMethodSwitch.setOnCheckedChangeListener { _, enabled ->
            Store.setCloningMethod(this, enabled)
            cloningMethodSwitch.text =
                "Cloning Method — ${if (enabled) "ON" else "OFF"}"
        }

        cloningMethodSwitch.setPadding(0, dp(12), 0, dp(12))
        col.addView(cloningMethodSwitch)

        developerSettingsBtn = Button(this)
        developerSettingsBtn.text = "Developer Settings"
        developerSettingsBtn.setOnClickListener {
            startActivity(Intent(this, DeveloperSettingsActivity::class.java))
        }
        col.addView(developerSettingsBtn)

        val specialFeaturesRow = LinearLayout(this)
        specialFeaturesRow.orientation = LinearLayout.HORIZONTAL
        val specialFeaturesTitle = label("Special Features")
        specialFeaturesRow.addView(
            specialFeaturesTitle,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val resetAppLinksButton = Button(this)
        resetAppLinksButton.text = "Reset"
        resetAppLinksButton.setOnClickListener {
            if (Store.appMode(this) == "clone") {
                Store.clearCloneApps(this)
                refreshCloneSlotLabels()
                Toast.makeText(this, "App Clone list reset", Toast.LENGTH_LONG).show()
            } else {
                Store.resetAppLinksAndInstalledApps(this)
                Toast.makeText(this, "App Links, App Names and Installed Apps reset", Toast.LENGTH_LONG).show()
                recreate()
            }
        }
        specialFeaturesRow.addView(resetAppLinksButton)
        col.addView(specialFeaturesRow)

        col.addView(label("Select Mode"))
        val modeGroup = RadioGroup(this)
        modeGroup.orientation = RadioGroup.HORIZONTAL
        val appLinkMode = RadioButton(this)
        appLinkMode.id = View.generateViewId()
        appLinkMode.text = "App Link"
        val appCloneMode = RadioButton(this)
        appCloneMode.id = View.generateViewId()
        appCloneMode.text = "App Clone"
        modeGroup.addView(appLinkMode)
        modeGroup.addView(appCloneMode)
        val savedMode = Store.appMode(this)
        appLinkMode.isChecked = savedMode == "link"
        appCloneMode.isChecked = savedMode == "clone"
        col.addView(modeGroup)

        val appLinkContainer = LinearLayout(this)
        appLinkContainer.orientation = LinearLayout.VERTICAL
        val appCloneContainer = LinearLayout(this)
        appCloneContainer.orientation = LinearLayout.VERTICAL

        // App Link 1 se 40 tak
        for (index in 1..40) {
            appLinkContainer.addView(label("App Link $index"))

            val appLinkRow = LinearLayout(this)
            appLinkRow.orientation = LinearLayout.HORIZONTAL

            val appLinkInput = EditText(this)
            appLinkInput.hint = "Paste URL here"
            appLinkInput.setSingleLine(true)
            appLinkInput.inputType =
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            appLinkInput.setText(Store.appLink(this, index))

            appLinkRow.addView(
                appLinkInput,
                LinearLayout.LayoutParams(0, dp(52), 1f)
            )

            val saveButton = Button(this)
            saveButton.text = "Save"

            appLinkRow.addView(
                saveButton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(52)
                )
            )

            appLinkContainer.addView(appLinkRow)

            val nameInput = EditText(this)
            nameInput.hint = "App Name"
            nameInput.setSingleLine(true)
            nameInput.inputType =
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            nameInput.setText(Store.appName(this, index))

            appLinkContainer.addView(
                nameInput,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(52)
                )
            )

            saveButton.setOnClickListener {
                val url = appLinkInput.text.toString().trim()
                val name = nameInput.text.toString().trim()

                if (url.isEmpty() && name.isEmpty()) {
                    Toast.makeText(
                        this,
                        "App Link aur App Name dono khali hain",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Store.setAppLink(this, index, url)
                    Store.setAppName(this, index, name)

                    Toast.makeText(
                        this,
                        "App Link $index saved",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }


        col.addView(appLinkContainer)

        appCloneContainer.addView(label("Select up to 40 installed apps (system apps excluded)"))
        cloneSlotLabels.clear()
        for (slot in 1..40) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            val slotLabel = TextView(this).apply {
                text = cloneSlotText(slot)
                textSize = 14f
                setPadding(0, dp(6), dp(8), dp(6))
            }
            cloneSlotLabels.add(slotLabel)
            row.addView(slotLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val selectButton = Button(this).apply {
                text = "Select"
                setOnClickListener {
                    val pickerIntent = Intent(this@MainActivity, AppCloneActivity::class.java)
                    pickerIntent.putExtra(AppCloneActivity.EXTRA_SLOT_INDEX, slot)
                    startActivityForResult(pickerIntent, CLONE_SLOT_REQUEST)
                }
            }
            row.addView(selectButton)
            appCloneContainer.addView(row)
        }
        col.addView(appCloneContainer)

        fun updateModeUi(mode: String) {
            Store.setAppMode(this, mode)
            appLinkContainer.visibility = if (mode == "link") View.VISIBLE else View.GONE
            appCloneContainer.visibility = if (mode == "clone") View.VISIBLE else View.GONE
        }
        modeGroup.setOnCheckedChangeListener { _, checkedId ->
            updateModeUi(if (checkedId == appCloneMode.id) "clone" else "link")
        }
        updateModeUi(savedMode)

        val sv = ScrollView(this)
        sv.addView(col)
        content = sv

        banner = TextView(this)
        banner.text = "You Need to Update Your Application"
        banner.textSize = 24f
        banner.setTextColor(android.graphics.Color.RED)
        banner.gravity = Gravity.CENTER
        banner.setPadding(dp(16), dp(80), dp(16), dp(24))
        banner.visibility = View.GONE

        updateBtn = Button(this)
        updateBtn.text = "Download Latest Version of Application"
        updateBtn.visibility = View.GONE
        updateBtn.setOnClickListener {
            startActivity(Intent(
                Intent.ACTION_VIEW,
                android.net.Uri.parse("https://t.me/+bl6B3xfzpDJlM2Fl")
            ))
        }

        approvalBox = LinearLayout(this)
        approvalBox.orientation = LinearLayout.VERTICAL
        approvalBox.setPadding(dp(16), dp(80), dp(16), dp(16))

        val approvalTitle = TextView(this)
        approvalTitle.text = "Device is not Approved"
        approvalTitle.textSize = 24f
        approvalTitle.setTypeface(approvalTitle.typeface, android.graphics.Typeface.BOLD)
        approvalBox.addView(approvalTitle)

        val approvalSubtitle = TextView(this)
        approvalSubtitle.text = "Get Approval from Admin"
        approvalSubtitle.textSize = 17f
        approvalSubtitle.setPadding(0, dp(12), 0, dp(20))
        approvalBox.addView(approvalSubtitle)

        val deviceLabel = TextView(this)
        deviceLabel.text = "Your Device ID:"
        approvalBox.addView(deviceLabel)

        val deviceIdView = TextView(this)
        deviceIdView.text = Approval.deviceId(this)
        deviceIdView.textSize = 16f
        deviceIdView.setTextIsSelectable(true)
        deviceIdView.setPadding(0, dp(8), 0, dp(16))
        approvalBox.addView(deviceIdView)

        val copyDeviceBtn = Button(this)
        copyDeviceBtn.text = "Copy Device ID"
        copyDeviceBtn.setOnClickListener {
            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText(
                "Device ID", Approval.deviceId(this)
            ))
            Toast.makeText(this, "Device ID copied", Toast.LENGTH_SHORT).show()
        }
        approvalBox.addView(copyDeviceBtn)

        val retryBtn = Button(this)
        retryBtn.text = "Check Again"
        retryBtn.setOnClickListener {
            Approval.check(this, 0L)
        DeveloperApproval.check(this, 0L)
            Toast.makeText(this, "Checking approval...", Toast.LENGTH_SHORT).show()
        }
        approvalBox.addView(retryBtn)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.addView(banner)
        root.addView(updateBtn)
        root.addView(approvalBox)
        root.addView(sv)
        setContentView(root)
        openSavedLinkIfRequested(intent)
    }

    private fun openSavedLinkIfRequested(source: Intent?) {
        val shouldOpenNext = source?.getBooleanExtra("AUTO_OPEN_NEXT_APP_LINK", false) == true
        val shouldOpenLegacy = source?.getBooleanExtra("AUTO_OPEN_APP_LINK_1", false) == true
        if (!shouldOpenNext && !shouldOpenLegacy) return
        source?.removeExtra("AUTO_OPEN_NEXT_APP_LINK")
        source?.removeExtra("AUTO_OPEN_APP_LINK_1")

        handler.postDelayed({
            val linkIndex = if (shouldOpenNext) Store.nextAppLinkIndex(this) else 1
            if (linkIndex !in 1..40) {
                Logger.init(applicationContext)
                Logger.add("App Link sequence complete: all 40 links processed")
                Toast.makeText(this, "All 40 App Links complete. Press Reset to start again.", Toast.LENGTH_LONG).show()
                return@postDelayed
            }
            val saved = Store.appLink(this, linkIndex).trim()
            if (saved.isEmpty()) {
                Toast.makeText(this, "Pehle App Link $linkIndex save karo", Toast.LENGTH_LONG).show()
                return@postDelayed
            }

            val target = if (saved.contains("://")) saved else "https://$saved"
            try {
                val uri = android.net.Uri.parse(target)
                val packageId = uri.getQueryParameter("id")?.trim().orEmpty()
                val validPackageId =
                    packageId.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))

                Logger.init(applicationContext)

                if (validPackageId) {
                    // Purani tracking ko pehle band karo.
                    Store.stopFirstInstallTracking(this)

                    val alreadyInstalled = try {
                        packageManager.getApplicationInfo(packageId, 0)
                        true
                    } catch (_: Exception) {
                        false
                    }

                    if (alreadyInstalled) {
                        Store.clearPendingInstall(this)
                        Logger.add("App Link target already installed; install tracking not started: $packageId")
                        Toast.makeText(this, "Target app already installed", Toast.LENGTH_SHORT).show()
                    } else {
                        Store.armPendingInstall(this, packageId)
                        Store.setFirstInstallExpectedPackage(this, packageId)
                        Store.startFirstInstallTracking(this)
                        Logger.add("App Link $linkIndex opened; waiting only for: $packageId")
                        Toast.makeText(this, "Target app: $packageId", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Store.stopFirstInstallTracking(this)
                    Store.clearPendingInstall(this)
                    Logger.add("Invalid App Link package ID; install tracking not started")
                    Toast.makeText(this, "URL mein id=package.name nahi mila", Toast.LENGTH_LONG).show()
                }

                Store.setAppLinkOpenedAt(this)
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (e: Exception) {
                Store.stopFirstInstallTracking(this)
                Logger.init(applicationContext)
                Logger.add("App Link $linkIndex open failed; install tracking stopped")
                Toast.makeText(this, "Link open nahi hua: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, 700L)
    }

    private fun cloneSlotText(slot: Int): String {
        val pkg = Store.cloneApp(this, slot)
        if (pkg.isBlank()) return "App $slot - Not selected"
        val appName = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { pkg }
        return "App $slot - $appName"
    }

    private fun refreshCloneSlotLabels() {
        cloneSlotLabels.forEachIndexed { index, view -> view.text = cloneSlotText(index + 1) }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != CLONE_SLOT_REQUEST || resultCode != RESULT_OK || data == null) return
        val slot = data.getIntExtra(AppCloneActivity.EXTRA_SLOT_INDEX, 0)
        if (slot !in 1..40) return
        val pkg = data.getStringExtra(AppCloneActivity.EXTRA_SELECTED_PACKAGE).orEmpty()
        if (pkg.isBlank()) {
            Store.clearCloneApp(this, slot)
        } else if (!Store.setCloneApp(this, slot, pkg)) {
            Toast.makeText(this, "This app is already selected in another slot", Toast.LENGTH_LONG).show()
        }
        refreshCloneSlotLabels()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openSavedLinkIfRequested(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshCloneSlotLabels()
        Update.check(this, 60000L)
        Approval.check(this, 0L)
        handler.post(refresh)
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        super.onPause()
    }
}
