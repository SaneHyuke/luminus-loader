package com.luminus.dsuloader

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.content.res.Configuration
import com.luminus.dsuloader.compat.DeviceCompatibilityChecker
import com.luminus.dsuloader.config.AppTheme
import com.luminus.dsuloader.config.Preferences
import com.luminus.dsuloader.config.SizeConfiguration
import com.luminus.dsuloader.history.DownloadHistory
import com.luminus.dsuloader.history.HistoryEntry
import com.luminus.dsuloader.install.CleanupCommand
import com.luminus.dsuloader.image.GsiImage
import com.luminus.dsuloader.image.GsiImageInspector
import com.luminus.dsuloader.image.ImageInspection
import com.luminus.dsuloader.image.ImagePreparer
import com.luminus.dsuloader.image.GsiMetadataInspector
import com.luminus.dsuloader.image.PreparationProgress
import com.luminus.dsuloader.install.InstallCommand
import com.luminus.dsuloader.install.InstallMode
import com.luminus.dsuloader.install.ShizukuExecutor
import com.luminus.dsuloader.localization.AppLanguage
import com.luminus.dsuloader.localization.AppText
import com.luminus.dsuloader.localization.LanguageResolver
import com.luminus.dsuloader.storage.CacheStorageManager
import com.luminus.dsuloader.download.UrlImageDownloader
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import rikka.shizuku.Shizuku
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var text: AppText
    private lateinit var imageName: TextView
    private lateinit var imageDetails: TextView
    private lateinit var sizeHelp: TextView
    private lateinit var sizeStatus: TextView
    private lateinit var systemSizeInput: EditText
    private lateinit var userdataSizeInput: EditText
    private lateinit var modeGroup: RadioGroup
    private lateinit var rootStatus: TextView
    private lateinit var rootPermissionButton: Button
    private lateinit var shizukuStatus: TextView
    private lateinit var shizukuPermissionButton: Button
    private lateinit var commandCard: LinearLayout
    private lateinit var commandText: TextView
    private lateinit var copyButton: Button
    private lateinit var chooseButton: Button
    private lateinit var startButton: Button
    private lateinit var rebootButton: Button
    private lateinit var progressStatus: TextView
    private lateinit var preparationBar: ProgressBar
    private lateinit var preparationText: TextView
    private lateinit var preparationRow: LinearLayout
    private lateinit var cancelPrepareButton: Button
    private lateinit var postInstallCard: LinearLayout
    private lateinit var diagStatus: TextView
    private lateinit var cacheStatus: TextView
    private lateinit var gsiInfoStatus: TextView
    private lateinit var gsiInfoCard: LinearLayout
    private lateinit var cleanupCard: LinearLayout
    private lateinit var palette: Palette

    private var preparedImage: File? = null
    private var systemImageBytes: Long? = null
    private var rootDetected = false
    private var rootGranted = false
    private var checkingRoot = true
    private var checkingShizuku = true
    private var shizukuInstalled = false
    private var shizukuRunning = false
    private var shizukuGranted = false
    private var updatingFields = false
    private var installMode = InstallMode.SHIZUKU
    private var preparationJob: Job? = null
    private var directZipMode = false
    private var isDarkTheme = false
    private var themePreference = AppTheme.SYSTEM
    private var dsuPartitions: List<String> = emptyList()

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == ShizukuExecutor.PERMISSION_REQUEST_CODE) {
            runOnUiThread {
                shizukuGranted = grantResult == PackageManager.PERMISSION_GRANTED
                refreshShizukuState()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(Preferences.NAME, MODE_PRIVATE)
        val languagePreference = prefs.getString(Preferences.KEY_LANGUAGE, AppLanguage.AUTO.preferenceValue)
        text = AppText(LanguageResolver.resolve(languagePreference))
        applyTheme(prefs.getString(Preferences.KEY_THEME, AppTheme.SYSTEM.preferenceValue))
        palette = Palette()
        window.statusBarColor = palette.surface
        window.navigationBarColor = palette.surface
        window.decorView.systemUiVisibility = lightSystemBarsFlag()

        try {
            rikka.shizuku.Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        } catch (_: Throwable) { }

        buildScreen()
        updateSizes()
        detectRoot()
        refreshShizukuState()
        refreshDiagnostics()
        checkActiveDsu()
    }

    private fun applyTheme(preference: String?) {
        themePreference = Preferences.resolveTheme(preference)
        isDarkTheme = when (themePreference) {
            AppTheme.DARK -> true
            AppTheme.LIGHT -> false
            AppTheme.SYSTEM -> resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        setTheme(if (isDarkTheme) R.style.AppTheme_Dark else R.style.AppTheme)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (themePreference == AppTheme.SYSTEM) recreate()
    }

    private fun lightSystemBarsFlag(): Int =
        if (isDarkTheme) 0
        else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

    private fun buildScreen() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(palette.surface)
            isFillViewport = true
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(32))
        }
        scroll.addView(page)

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        brandRow.addView(LogoView(this), LinearLayout.LayoutParams(dp(60), dp(60)))
        val brandCopy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        brandCopy.addView(label("LUMINUS", 20f, palette.onSurface, true))
        brandCopy.addView(label("DSU LOADER", 11f, palette.onSurfaceVariant, true).apply {
            letterSpacing = .18f
        })
        brandRow.addView(brandCopy, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val settingsButton = tonalButton(text.get("settings")) { showSettings() }
        brandRow.addView(settingsButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(40),
        ).apply { gravity = Gravity.CENTER_VERTICAL })
        page.addView(brandRow)

        page.addView(label(text.get("tagline"), 34f, palette.onSurface, true).apply {
            setPadding(dp(4), dp(28), dp(4), dp(10))
            setLineSpacing(dp(2).toFloat(), 1f)
        })
        page.addView(label(text.get("intro"), 15f, palette.onSurfaceVariant).apply {
            setPadding(dp(4), 0, dp(4), dp(24))
            setLineSpacing(dp(3).toFloat(), 1f)
        })

        // Diagnostics card
        val diagCard = card()
        diagCard.addView(sectionLabel(text.get("diag_title")))
        diagStatus = label("", 13f, palette.onSurfaceVariant).apply {
            setPadding(0, dp(12), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        diagCard.addView(diagStatus)
        page.addView(diagCard)

        // Selected image card
        val statusCard = card().apply { }
        statusCard.addView(sectionLabel(text.get("selected_image")))
        imageName = label(text.get("no_image"), 20f, palette.onSurface, true).apply {
            setPadding(0, dp(14), 0, dp(6))
        }
        statusCard.addView(imageName)
        imageDetails = label(text.get("choose_hint"), 13f, palette.onSurfaceVariant).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        statusCard.addView(imageDetails)

        // Progress row
        preparationRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(12), 0, 0)
        }
        preparationText = label("", 12f, palette.onSurfaceVariant)
        preparationRow.addView(preparationText)
        preparationBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            progress = 0
        }
        preparationRow.addView(preparationBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(8)
        ).apply { topMargin = dp(8) })
        cancelPrepareButton = tonalButton(text.get("cancel")) { cancelPreparation() }
        preparationRow.addView(cancelPrepareButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)
        ).apply { topMargin = dp(8) })
        statusCard.addView(preparationRow)

        page.addView(statusCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(16) })

        gsiInfoCard = card().apply { visibility = View.GONE }
        gsiInfoCard.addView(sectionLabel(text.get("gsi_info_title")))
        gsiInfoStatus = label("", 13f, palette.onSurfaceVariant).apply {
            setPadding(0, dp(12), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        gsiInfoCard.addView(gsiInfoStatus)
        page.addView(gsiInfoCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(16) })

        val historyButton = tonalButton(text.get("history_title")) { showDownloadHistoryDialog() }
        page.addView(historyButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48),
        ).apply { bottomMargin = dp(8) })

        chooseButton = primaryButton(text.get("choose_image")) { selectImage() }
        page.addView(chooseButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(56),
        ).apply {
            topMargin = dp(14)
            bottomMargin = dp(10)
        })
        val urlButton = tonalButton(text.get("download_url")) { showDownloadUrlDialog() }
        page.addView(urlButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48),
        ).apply { bottomMargin = dp(8) })
        val sourcesButton = tonalButton(text.get("sources_title")) { showGsiSourcesDialog() }
        page.addView(sourcesButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48),
        ).apply { bottomMargin = dp(20) })
        val pasteButton = tonalButton(text.get("paste_url")) { pasteDownloadUrl() }
        page.addView(pasteButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48),
        ).apply { bottomMargin = dp(20) })

        // Sizes card
        val sizeCard = card()
        sizeCard.addView(sectionLabel(text.get("sizes_title")))
        systemSizeInput = sizeInput(text.get("system_size"))
        userdataSizeInput = sizeInput(text.get("userdata_size")).apply { setText("8") }
        sizeCard.addView(space(dp(14)))
        sizeCard.addView(systemSizeInput)
        sizeCard.addView(userdataSizeInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(56),
        ).apply { topMargin = dp(12) })
        val presetsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        listOf("2", "4", "8", "16").forEachIndexed { index, value ->
            val preset = tonalButton("${value}G") {
                userdataSizeInput.setText(value)
            }
            presetsRow.addView(preset, LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                marginStart = if (index == 0) 0 else dp(8)
            })
        }
        sizeCard.addView(presetsRow)
        sizeHelp = label(text.get("size_waiting"), 12f, palette.onSurfaceVariant).apply {
            setPadding(dp(2), dp(14), dp(2), 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        sizeCard.addView(sizeHelp)
        sizeStatus = label("", 12f, palette.onSurfaceVariant).apply {
            setPadding(dp(2), dp(6), dp(2), 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        sizeCard.addView(sizeStatus)
        page.addView(sizeCard)
        val sizeWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = updateSizes()
            override fun afterTextChanged(s: Editable?) = Unit
        }
        systemSizeInput.addTextChangedListener(sizeWatcher)
        userdataSizeInput.addTextChangedListener(sizeWatcher)

        // Install mode card
        val modeCard = card()
        modeCard.addView(sectionLabel(text.get("install_mode")))
        modeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        val shizukuRadio = radioButton(MODE_SHIZUKU_ID, text.get("mode_shizuku"))
        val rootRadio = radioButton(MODE_ROOT_ID, text.get("mode_root"))
        val adbRadio = radioButton(MODE_ADB_ID, text.get("mode_adb"))
        modeGroup.addView(shizukuRadio)
        modeGroup.addView(rootRadio)
        modeGroup.addView(adbRadio)
        modeGroup.check(MODE_SHIZUKU_ID)
        modeGroup.setOnCheckedChangeListener { _, checkedId ->
            installMode = when (checkedId) {
                MODE_ROOT_ID -> InstallMode.ROOT
                MODE_ADB_ID -> InstallMode.ADB
                else -> InstallMode.SHIZUKU
            }
            updateInstallMode()
        }
        modeCard.addView(modeGroup)

        shizukuStatus = label(text.get("shizuku_status_checking"), 12f, palette.onSurfaceVariant).apply {
            setPadding(dp(2), dp(8), dp(2), dp(4))
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        modeCard.addView(shizukuStatus)
        shizukuPermissionButton = tonalButton(text.get("request_shizuku")) { requestShizukuPermission() }
        modeCard.addView(shizukuPermissionButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { topMargin = dp(8) })

        rootStatus = label(text.get("root_status_checking"), 12f, palette.onSurfaceVariant).apply {
            setPadding(dp(2), dp(8), dp(2), dp(4))
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        modeCard.addView(rootStatus)
        rootPermissionButton = tonalButton(text.get("request_root")) { requestRootPermission() }
        modeCard.addView(rootPermissionButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48),
        ).apply { topMargin = dp(8) })

        modeCard.addView(infoLine(text.get("shizuku_help")).apply { setPadding(0, dp(14), 0, 0) })
        modeCard.addView(infoLine(text.get("root_help")).apply { setPadding(0, dp(8), 0, 0) })
        modeCard.addView(infoLine(text.get("adb_help")).apply { setPadding(0, dp(8), 0, 0) })
        page.addView(modeCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(16) })

        // Steps card
        val stepsCard = card()
        stepsCard.addView(sectionLabel(text.get("steps")))
        stepsCard.addView(stepRow("1", text.get("step_validate"), text.get("step_validate_detail")))
        stepsCard.addView(stepRow("2", text.get("step_configure"), text.get("step_configure_detail")))
        stepsCard.addView(stepRow("3", text.get("step_install"), text.get("step_install_detail")))
        page.addView(stepsCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(16) })

        // Warning card
        val warningCard = card(palette.warningContainer, palette.warningOutline)
        warningCard.addView(label(text.get("about_warning"), 15f, palette.onWarningContainer, true))
        warningCard.addView(infoLine(text.get("temporary_warning"), palette.onWarningContainer).apply { setPadding(0, dp(10), 0, 0) })
        warningCard.addView(infoLine(text.get("backup_warning"), palette.onWarningContainer).apply { setPadding(0, dp(8), 0, 0) })
        warningCard.addView(infoLine(text.get("risk_warning"), palette.onWarningContainer).apply { setPadding(0, dp(8), 0, 0) })
        page.addView(warningCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(16) })

        startButton = primaryButton(text.get("start_dsu")) { startDsu() }
        page.addView(startButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(56),
        ).apply {
            topMargin = dp(22)
            bottomMargin = dp(10)
        })
        progressStatus = label("", 13f, palette.onSurfaceVariant).apply {
            setPadding(dp(4), 0, dp(4), 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        page.addView(progressStatus)

        // Post-install panel
        postInstallCard = card(palette.primaryContainer, palette.outlineVariant).apply { visibility = View.GONE }
        postInstallCard.addView(sectionLabel(text.get("post_install_title")))
        postInstallCard.addView(label(text.get("post_install_body"), 13f, palette.onPrimaryContainer).apply {
            setPadding(0, dp(10), 0, dp(14))
            setLineSpacing(dp(2).toFloat(), 1f)
        })
        rebootButton = primaryButton(text.get("reboot_dsu")) { confirmReboot() }
        postInstallCard.addView(rebootButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ))
        page.addView(postInstallCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(16) })

        // Command card
        commandCard = card(palette.surfaceContainerHigh, palette.outlineVariant).apply { visibility = View.GONE }
        commandCard.addView(sectionLabel(text.get("command_title")))
        commandText = label("", 12f, palette.onSurface).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(palette.surfaceContainer, 16)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        val commandWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, dp(14))
            addView(commandText)
        }
        commandCard.addView(commandWrap)
        copyButton = tonalButton(text.get("copy_command")) { copyAdbCommand() }
        commandCard.addView(copyButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48),
        ))
        page.addView(commandCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(18) })

        // Cache card
        val cacheCard = card()
        cacheCard.addView(sectionLabel(text.get("cache_title")))
        cacheStatus = label("", 13f, palette.onSurfaceVariant).apply {
            setPadding(0, dp(12), 0, dp(12))
        }
        cacheCard.addView(cacheStatus)
        val clearCacheButton = tonalButton(text.get("clear_cache")) { confirmClearCache() }
        cacheCard.addView(clearCacheButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
        ))
        page.addView(cacheCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(16) })

        // DSU cleanup card (remove active DSU installation)
        cleanupCard = card(palette.warningContainer, palette.warningOutline).apply { visibility = View.GONE }
        cleanupCard.addView(sectionLabel(text.get("cleanup_title")))
        val cleanupStatus = label("", 13f, palette.onWarningContainer).apply {
            setPadding(0, dp(12), 0, dp(12))
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        cleanupCard.addView(cleanupStatus)
        val cleanupButton = tonalButton(text.get("cleanup_button")) { confirmCleanupDsu() }
        cleanupCard.addView(cleanupButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
        ))
        page.addView(cleanupCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(16) })

        page.addView(label(text.get("made_by"), 12f, palette.onSurfaceVariant).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, dp(4))
        })
        setContentView(scroll)
        updateInstallMode()
        refreshCacheStatus()
    }

    private fun selectImage() {
        cancelPreparation()
        commandCard.visibility = View.GONE
        postInstallCard.visibility = View.GONE
        chooseButton.isEnabled = false
        preparedImage = null
        systemImageBytes = null
        directZipMode = false
        if (::gsiInfoCard.isInitialized) gsiInfoCard.visibility = View.GONE
        imageName.text = text.get("verifying_image")
        imageDetails.text = text.get("preparing_image")
        updateSizes()
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "application/zip",
                    "application/gzip",
                    "application/x-gzip",
                    "application/x-xz",
                    "application/octet-stream",
                ),
            )
        }
        runCatching { startActivityForResult(intent, REQUEST_SELECT_IMAGE) }
            .onFailure {
                chooseButton.isEnabled = true
                imageName.text = text.get("no_image")
                imageDetails.text = text.get("picker_error")
                progressStatus.text = text.get("picker_error")
                updateSizes()
            }
    }

    @Deprecated("Retained for compatibility with the current minimum Android version")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_SELECT_IMAGE) return
        chooseButton.isEnabled = true
        if (resultCode != RESULT_OK) {
            imageName.text = text.get("no_image")
            imageDetails.text = text.get("choose_hint")
            updateSizes()
            return
        }
        val uri = data?.data ?: run {
            imageName.text = text.get("no_image")
            imageDetails.text = text.get("choose_hint")
            updateSizes()
            return
        }
        worker.execute {
            val inspection = runCatching { GsiImageInspector(contentResolver).inspect(uri) }
                .getOrElse { ImageInspection.Invalid(ImageInspection.Reason.UNSUPPORTED_FORMAT) }
            runOnUiThread { handleInspection(inspection) }
        }
    }

    private fun handleInspection(inspection: ImageInspection) {
        when (inspection) {
            is ImageInspection.Invalid -> {
                preparedImage = null
                systemImageBytes = null
                directZipMode = false
                if (::gsiInfoCard.isInitialized) gsiInfoCard.visibility = View.GONE
                imageName.text = text.get("invalid_image")
                imageDetails.text = text.get("image_invalid_detail").format(
                    text.get(
                        when (inspection.reason) {
                            ImageInspection.Reason.UNSUPPORTED_FORMAT -> "reason_unsupported_format"
                            ImageInspection.Reason.EMPTY_FILE -> "reason_empty_file"
                            ImageInspection.Reason.INVALID_ARCHIVE -> "reason_invalid_archive"
                            ImageInspection.Reason.MISSING_SYSTEM_PARTITION -> "reason_missing_system_partition"
                            ImageInspection.Reason.UNSAFE_ARCHIVE_ENTRY -> "reason_unsafe_archive_entry"
                        },
                    ),
                )
                chooseButton.isEnabled = true
                updateSizes()
            }
            is ImageInspection.Valid -> {
                val image = inspection.image
                systemImageBytes = image.systemImageSizeBytes
                imageName.text = image.displayName
                // Prefill recommended size if known now
                SizeConfiguration.recommendedSystemSize(systemImageBytes ?: 0L)?.let { recommended ->
                    updatingFields = true
                    systemSizeInput.setText(SizeConfiguration.gbFromBytes(recommended))
                    updatingFields = false
                }
                updateSizes()
                if (image.container == GsiImage.Container.DSU_ARCHIVE) {
                    imageDetails.text = text.get("zip_dsu_detected")
                    AlertDialog.Builder(this)
                        .setTitle(text.get("zip_mode_title"))
                        .setMessage(text.get("zip_mode_message"))
                        .setPositiveButton(text.get("zip_mode_extract")) { _, _ ->
                            startPreparation(image, forceExtractZip = true)
                        }
                        .setNegativeButton(text.get("zip_mode_direct")) { _, _ ->
                            startPreparation(image, forceExtractZip = false)
                        }
                        .setNeutralButton(text.get("cancel"), null)
                        .show()
                } else {
                    imageDetails.text = text.get("preparing_image")
                    startPreparation(image, forceExtractZip = false)
                }
            }
        }
    }

    private fun startPreparation(image: GsiImage, forceExtractZip: Boolean = false) {
        cancelPreparation()
        preparationRow.visibility = View.VISIBLE
        preparationBar.isIndeterminate = true
        preparationBar.progress = 0
        preparationText.text = text.get("preparing_image")
        chooseButton.isEnabled = false
        startButton.isEnabled = false

        val directory = getExternalFilesDir("dsu") ?: filesDir.resolve("dsu")
        if (!directory.exists()) directory.mkdirs()
        val isDirectZip = image.container == GsiImage.Container.DSU_ARCHIVE && !forceExtractZip
        directZipMode = isDirectZip
        val destination = if (isDirectZip) File(directory, "dsu_package.zip") else File(directory, "system.raw.gz")
        val extractZip = when {
            image.container == GsiImage.Container.DSU_ARCHIVE -> forceExtractZip
            image.container == GsiImage.Container.ZIP_IMAGE -> true
            else -> false
        }
        val preparer = ImagePreparer(contentResolver)

        val job = uiScope.launch {
            val collector = launch {
                preparer.progress.collect { p -> updatePreparationUi(p) }
            }
            try {
                val result = withContext(Dispatchers.IO) {
                    preparer.prepare(image, destination, extractZipEntry = extractZip)
                }
                preparedImage = result.file
                // Update size from actual extracted bytes (important for ZIP/XZ where size was unknown)
                if (result.rawSizeBytes > 0L) {
                    systemImageBytes = result.rawSizeBytes
                    val recommended = SizeConfiguration.recommendedSystemSize(result.rawSizeBytes)
                    if (recommended != null) {
                        updatingFields = true
                        systemSizeInput.setText(SizeConfiguration.gbFromBytes(recommended))
                        updatingFields = false
                    }
                }
                preparationRow.visibility = View.GONE
                val baseReady = text.get("image_ready").format(image.partitions.joinToString())
                imageDetails.text = if (result.wasSparse) "$baseReady\n${text.get("sparse_converted")}" else baseReady
                progressStatus.text = text.get("preparation_done")
                inspectPreparedImage(result.file)
            } catch (_: kotlinx.coroutines.CancellationException) {
                preparedImage = null
                preparationRow.visibility = View.GONE
                imageDetails.text = text.get("preparation_cancelled")
                progressStatus.text = text.get("preparation_cancelled")
            } catch (_: Throwable) {
                preparedImage = null
                preparationRow.visibility = View.GONE
                imageDetails.text = text.get("prepare_error")
                progressStatus.text = text.get("prepare_error")
            } finally {
                collector.cancel()
                chooseButton.isEnabled = true
                updateSizes()
                refreshCacheStatus()
            }
        }
        preparationJob = job
    }

    private fun updatePreparationUi(p: PreparationProgress) {
        when (p.phase) {
            PreparationProgress.Phase.PREPARING -> {
                preparationRow.visibility = View.VISIBLE
                val pct = p.percent
                if (pct != null) {
                    preparationBar.isIndeterminate = false
                    preparationBar.progress = pct
                    preparationText.text = text.get("extracting_image").format(pct.toString())
                } else {
                    preparationBar.isIndeterminate = true
                    val mb = p.bytesProcessed / (1024 * 1024)
                    preparationText.text = text.get("extracting_image_bytes").format("${mb} MB")
                }
            }
            PreparationProgress.Phase.DONE -> {
                preparationBar.isIndeterminate = false
                preparationBar.progress = 100
            }
            PreparationProgress.Phase.ERROR,
            PreparationProgress.Phase.CANCELLED,
            PreparationProgress.Phase.IDLE -> { /* handled by caller */ }
        }
    }

    private fun cancelPreparation() {
        preparationJob?.cancel()
        preparationJob = null
        preparationRow.visibility = View.GONE
        chooseButton.isEnabled = true
    }

    private fun updateSizes() {
        if (!::sizeStatus.isInitialized || updatingFields) return
        val imageSize = systemImageBytes
        val minimum = when {
            imageSize != null -> SizeConfiguration.minimumSystemSize(imageSize)
            directZipMode && preparedImage != null -> SizeConfiguration.bytesFromGb(systemSizeInput.text.toString()) // trust manual entry
            else -> null
        }
        val recommended = imageSize?.let { SizeConfiguration.recommendedSystemSize(it) }
        when {
            minimum != null && recommended != null -> {
                sizeHelp.text = text.get("minimum_system").format(
                    SizeConfiguration.gbFromBytes(minimum),
                    SizeConfiguration.gbFromBytes(recommended),
                )
            }
            directZipMode && preparedImage != null -> {
                sizeHelp.text = text.get("size_waiting")
            }
            else -> {
                sizeHelp.text = text.get("size_waiting")
            }
        }

        val available = availableSpaceBytes()
        val systemBytes = SizeConfiguration.bytesFromGb(systemSizeInput.text.toString())
        val userdataBytes = SizeConfiguration.bytesFromGb(userdataSizeInput.text.toString())
        val validation = SizeConfiguration.validate(systemBytes, userdataBytes, minimum, available)
        sizeStatus.text = text.get("available_space").format(SizeConfiguration.gbFromBytes(available))
        when (validation) {
            is SizeConfiguration.Validation.Invalid -> {
                sizeStatus.text = "${sizeStatus.text}\n${validation.problem.localizedMessage()}"
                val waitingForImage = systemImageBytes == null
                sizeStatus.setTextColor(if (waitingForImage) palette.onSurfaceVariant else palette.error)
                startButton.isEnabled = false
            }
            is SizeConfiguration.Validation.Valid -> {
                sizeStatus.text = "${sizeStatus.text}\n${text.get("size_valid").format(
                    SizeConfiguration.gbFromBytes(validation.requiredBytes),
                )}"
                sizeStatus.setTextColor(palette.success)
                startButton.isEnabled = preparedImage != null
            }
        }
        updateInstallMode()
        updateCommand()
    }

    private fun SizeConfiguration.Problem.localizedMessage(): String = text.get(
        when (this) {
            SizeConfiguration.Problem.INVALID_SIZE -> "err_invalid_size"
            SizeConfiguration.Problem.IMAGE_SIZE_UNKNOWN -> "err_image_size_unknown"
            SizeConfiguration.Problem.SYSTEM_TOO_SMALL -> "err_system_small"
            SizeConfiguration.Problem.NOT_ENOUGH_SPACE -> "err_not_enough_space"
        },
    )

    private fun availableSpaceBytes(): Long {
        val storageDirectory = getExternalFilesDir("dsu") ?: filesDir
        return storageDirectory.usableSpace.coerceAtLeast(0L)
    }

    private fun refreshDiagnostics() {
        if (!::diagStatus.isInitialized) return
        worker.execute {
            val report = runCatching { DeviceCompatibilityChecker.check(this) }.getOrNull()
            runOnUiThread {
                val sb = StringBuilder()
                fun line(name: String, value: String) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(name).append(": ").append(value)
                }
                val dyn = when (report?.dynamicPartitions) {
                    true -> text.get("diag_yes")
                    false -> text.get("diag_no")
                    null -> text.get("diag_unknown")
                }
                val dsu = if (report?.dsuActivityAvailable == true) text.get("diag_yes") else text.get("diag_no")
                line(text.get("diag_dynamic"), dyn)
                line(text.get("diag_dsu_activity"), dsu)
                line(text.get("diag_root"), rootStateLabel())
                line(text.get("diag_shizuku"), shizukuStateLabel())
                report?.notes?.forEach { note ->
                    sb.append("\n• ").append(text.get(note.key))
                }
                diagStatus.text = sb.toString()
            }
        }
    }

    private fun rootStateLabel(): String = when {
        checkingRoot -> text.get("root_status_checking")
        rootGranted -> text.get("diag_yes")
        rootDetected -> text.get("root_status_unverified")
        else -> text.get("diag_no")
    }

    private fun shizukuStateLabel(): String = when {
        checkingShizuku -> text.get("shizuku_status_checking")
        shizukuGranted -> text.get("diag_yes")
        shizukuRunning -> text.get("shizuku_status_denied")
        shizukuInstalled -> text.get("shizuku_status_not_running")
        else -> text.get("diag_no")
    }

    private fun refreshShizukuState() {
        checkingShizuku = false
        shizukuInstalled = ShizukuExecutor.isInstalled(this)
        shizukuRunning = ShizukuExecutor.isRunning()
        shizukuGranted = ShizukuExecutor.hasPermission()
        if (::shizukuStatus.isInitialized) updateInstallMode()
        if (::diagStatus.isInitialized) refreshDiagnostics()
    }

    private fun requestShizukuPermission() {
        if (!shizukuRunning) {
            refreshShizukuState()
            Toast.makeText(this, text.get(if (!shizukuInstalled) "shizuku_status_missing" else "shizuku_status_not_running"), Toast.LENGTH_LONG).show()
            return
        }
        if (shizukuGranted) {
            refreshShizukuState()
            return
        }
        val requested = ShizukuExecutor.requestPermission()
        if (!requested) {
            Toast.makeText(this, text.get("shizuku_status_denied"), Toast.LENGTH_LONG).show()
        }
        refreshShizukuState()
    }

    private fun updateInstallMode() {
        if (!::rootPermissionButton.isInitialized) return
        val isShizuku = installMode == InstallMode.SHIZUKU
        val isRoot = installMode == InstallMode.ROOT

        shizukuStatus.visibility = if (isShizuku) View.VISIBLE else View.GONE
        shizukuPermissionButton.visibility = if (isShizuku) View.VISIBLE else View.GONE
        rootStatus.visibility = if (isRoot) View.VISIBLE else View.GONE
        rootPermissionButton.visibility = if (isRoot) View.VISIBLE else View.GONE

        shizukuStatus.text = when {
            shizukuGranted -> text.get("shizuku_status_granted")
            shizukuRunning -> text.get("shizuku_status_denied")
            shizukuInstalled -> text.get("shizuku_status_not_running")
            else -> text.get("shizuku_status_missing")
        }
        shizukuStatus.setTextColor(if (shizukuGranted) palette.success else palette.onSurfaceVariant)
        shizukuPermissionButton.isEnabled = shizukuRunning && !shizukuGranted

        rootStatus.text = when {
            checkingRoot -> text.get("root_status_checking")
            rootGranted -> text.get("root_status_granted")
            rootDetected -> text.get("root_status_unverified")
            else -> text.get("root_status_missing")
        }
        rootStatus.setTextColor(if (rootGranted) palette.success else palette.onSurfaceVariant)
        rootPermissionButton.isEnabled = rootDetected && !checkingRoot

        if (::commandCard.isInitialized) {
            commandCard.visibility = if (
                installMode == InstallMode.ADB &&
                preparedImage != null &&
                startButton.isEnabled
            ) View.VISIBLE else View.GONE
        }
        updateRebootAvailability()
    }

    private fun updateRebootAvailability() {
        if (!::rebootButton.isInitialized) return
        val canReboot = rootGranted || shizukuGranted
        rebootButton.isEnabled = canReboot
    }

    private fun updateCommand() {
        val file = preparedImage ?: return
        val systemBytes = SizeConfiguration.bytesFromGb(systemSizeInput.text.toString()) ?: return
        val userdataBytes = SizeConfiguration.bytesFromGb(userdataSizeInput.text.toString()) ?: return
        commandText.text = InstallCommand.adb(file.absolutePath, systemBytes, userdataBytes)
    }

    private fun detectRoot() {
        checkingRoot = true
        updateInstallMode()
        worker.execute {
            val detectedInPath = try {
                val process = ProcessBuilder("sh", "-c", "command -v su")
                    .redirectErrorStream(true)
                    .start()
                val completed = process.waitFor(5, TimeUnit.SECONDS)
                if (!completed) process.destroyForcibly()
                completed && process.exitValue() == 0
            } catch (_: Exception) {
                false
            }
            val detected = detectedInPath || listOf("/system/bin/su", "/system/xbin/su", "/sbin/su")
                .any { File(it).exists() }
            runOnUiThread {
                rootDetected = detected
                checkingRoot = false
                updateInstallMode()
                refreshDiagnostics()
            }
        }
    }

    private fun requestRootPermission() {
        if (!rootDetected || checkingRoot) return
        rootStatus.text = text.get("root_prompting")
        rootPermissionButton.isEnabled = false
        worker.execute {
            val output = runCatching {
                val process = ProcessBuilder("su", "-c", "id")
                    .redirectErrorStream(true)
                    .start()
                val completed = process.waitFor(60, TimeUnit.SECONDS)
                if (!completed) {
                    process.destroyForcibly()
                    null
                } else {
                    val result = process.inputStream.bufferedReader().use { it.readText() }
                    result to process.exitValue()
                }
            }.getOrNull()
            val granted = output?.let { it.second == 0 && it.first.contains("uid=0") } == true
            runOnUiThread {
                rootGranted = granted
                rootStatus.text = text.get(if (granted) "root_status_granted" else "root_status_denied")
                rootStatus.setTextColor(if (granted) palette.success else palette.error)
                rootPermissionButton.isEnabled = rootDetected
                if (!granted) Toast.makeText(this, text.get("root_status_denied"), Toast.LENGTH_LONG).show()
                updateInstallMode()
                refreshDiagnostics()
            }
        }
    }

    private fun startDsu() {
        if (!startButton.isEnabled || preparedImage == null) return
        when (installMode) {
            InstallMode.SHIZUKU -> {
                if (!shizukuRunning) {
                    progressStatus.text = text.get(if (!shizukuInstalled) "shizuku_status_missing" else "shizuku_status_not_running")
                    refreshShizukuState()
                    return
                }
                if (!shizukuGranted) {
                    progressStatus.text = text.get("shizuku_required")
                    requestShizukuPermission()
                    return
                }
            }
            InstallMode.ROOT -> {
                if (!rootGranted) {
                    if (!rootDetected) {
                        progressStatus.text = text.get("root_status_missing")
                        Toast.makeText(this, text.get("root_status_missing"), Toast.LENGTH_LONG).show()
                    } else {
                        progressStatus.text = text.get("root_required")
                        requestRootPermission()
                    }
                    return
                }
            }
            InstallMode.ADB -> { /* no preflight */ }
        }
        AlertDialog.Builder(this)
            .setTitle(text.get("confirm_title"))
            .setMessage("${text.get("confirm_message")}\n\n${text.get("confirm_backup")}")
            .setNegativeButton(text.get("cancel"), null)
            .setPositiveButton(text.get("continue")) { _, _ ->
                when (installMode) {
                    InstallMode.ADB -> copyAdbCommand()
                    InstallMode.ROOT -> installWithRoot()
                    InstallMode.SHIZUKU -> installWithShizuku()
                }
            }
            .show()
    }

    private fun copyAdbCommand() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val command = commandText.text.toString()
        if (command.isBlank()) return
        runCatching {
            clipboard.setPrimaryClip(ClipData.newPlainText("LUMINUS DSU ADB", command))
        }.onSuccess {
            Toast.makeText(this, text.get("copied"), Toast.LENGTH_SHORT).show()
            progressStatus.text = text.get("adb_copied_detail")
        }.onFailure {
            progressStatus.text = text.get("command_error")
            Toast.makeText(this, text.get("command_error"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun installWithRoot() {
        val file = preparedImage ?: return
        val systemBytes = SizeConfiguration.bytesFromGb(systemSizeInput.text.toString()) ?: return
        val userdataBytes = SizeConfiguration.bytesFromGb(userdataSizeInput.text.toString()) ?: return
        progressStatus.text = text.get("root_command_running")
        startButton.isEnabled = false
        worker.execute {
            val result = runCatching {
                val process = ProcessBuilder(*InstallCommand.root(
                    file.absolutePath,
                    systemBytes,
                    userdataBytes,
                )).redirectErrorStream(true).start()
                val completed = process.waitFor(90, TimeUnit.SECONDS)
                if (!completed) {
                    process.destroyForcibly()
                    error("Timed out")
                }
                val output = process.inputStream.bufferedReader().use { it.readText() }
                if (process.exitValue() != 0) error(output.ifBlank { "exit ${process.exitValue()}" })
                output
            }
            runOnUiThread {
                startButton.isEnabled = true
                result.onSuccess {
                    progressStatus.text = text.get("install_started")
                    postInstallCard.visibility = View.VISIBLE
                }.onFailure {
                    progressStatus.text = text.get("install_error").format(
                        it.message?.takeIf { message -> message.isNotBlank() }
                            ?: text.get("install_unavailable"),
                    )
                }
                updateSizes()
                updateRebootAvailability()
            }
        }
    }

    private fun installWithShizuku() {
        val file = preparedImage ?: return
        val systemBytes = SizeConfiguration.bytesFromGb(systemSizeInput.text.toString()) ?: return
        val userdataBytes = SizeConfiguration.bytesFromGb(userdataSizeInput.text.toString()) ?: return
        progressStatus.text = text.get("shizuku_command_running")
        startButton.isEnabled = false
        worker.execute {
            val result = ShizukuExecutor.run(
                InstallCommand.shizuku(file.absolutePath, systemBytes, userdataBytes),
            )
            runOnUiThread {
                startButton.isEnabled = true
                result.onSuccess {
                    progressStatus.text = text.get("install_started")
                    postInstallCard.visibility = View.VISIBLE
                }.onFailure {
                    progressStatus.text = text.get("install_error").format(
                        it.message?.takeIf { message -> message.isNotBlank() }
                            ?: text.get("install_unavailable"),
                    )
                }
                updateSizes()
                updateRebootAvailability()
            }
        }
    }

    private fun confirmReboot() {
        if (!rootGranted && !shizukuGranted) return
        AlertDialog.Builder(this)
            .setTitle(text.get("reboot_confirm_title"))
            .setMessage(text.get("reboot_confirm_message"))
            .setNegativeButton(text.get("cancel"), null)
            .setPositiveButton(text.get("continue")) { _, _ -> rebootIntoDsu() }
            .show()
    }

    private fun rebootIntoDsu() {
        progressStatus.text = text.get("reboot_running")
        rebootButton.isEnabled = false
        worker.execute {
            val result: Result<String> = when {
                shizukuGranted -> ShizukuExecutor.run(InstallCommand.rebootShizuku())
                rootGranted -> runCatching {
                    val process = ProcessBuilder(*InstallCommand.rebootRoot())
                        .redirectErrorStream(true)
                        .start()
                    val completed = process.waitFor(30, TimeUnit.SECONDS)
                    if (!completed) {
                        process.destroyForcibly()
                        error("Timed out")
                    }
                    val output = process.inputStream.bufferedReader().use { it.readText() }
                    if (process.exitValue() != 0) error(output.ifBlank { "exit ${process.exitValue()}" })
                    output
                }
                else -> Result.failure(IllegalStateException("No privileged executor available"))
            }
            runOnUiThread {
                rebootButton.isEnabled = true
                result.onFailure {
                    progressStatus.text = text.get("reboot_error").format(it.message ?: "")
                    Toast.makeText(this, text.get("reboot_error").format(it.message ?: ""), Toast.LENGTH_LONG).show()
                }
                updateRebootAvailability()
            }
        }
    }

    private fun inspectPreparedImage(file: File) {
        if (!::gsiInfoCard.isInitialized) return
        gsiInfoCard.visibility = View.VISIBLE
        gsiInfoStatus.text = text.get("gsi_info_scanning")
        worker.execute {
            val meta = GsiMetadataInspector.inspectPreparedImage(file)
            runOnUiThread {
                if (meta.isEmpty()) {
                    gsiInfoStatus.text = text.get("gsi_info_unknown")
                    return@runOnUiThread
                }
                val lines = mutableListOf<String>()
                meta.androidVersion?.let { lines += "${text.get("gsi_info_version")}: $it" }
                meta.cpuAbi?.let { lines += "${text.get("gsi_info_arch")}: $it" }
                meta.securityPatch?.let { lines += "${text.get("gsi_info_patch")}: $it" }
                val build = meta.displayId ?: meta.buildId
                build?.let { lines += "${text.get("gsi_info_build")}: $it" }
                val compat = GsiMetadataInspector.isAbiCompatible(meta.cpuAbi, android.os.Build.SUPPORTED_ABIS.toList())
                if (compat == false) {
                    lines += ""
                    lines += text.get("gsi_info_abi_mismatch").format(meta.cpuAbi ?: "?", android.os.Build.SUPPORTED_ABIS.joinToString())
                }
                gsiInfoStatus.text = if (lines.isEmpty()) text.get("gsi_info_unknown") else lines.joinToString("\n")
            }
        }
    }

    private fun refreshCacheStatus() {
        if (!::cacheStatus.isInitialized) return
        val used = CacheStorageManager.usedBytes(this)
        cacheStatus.text = text.get("cache_used").format(CacheStorageManager.formatSize(used))
    }

    private fun confirmClearCache() {
        AlertDialog.Builder(this)
            .setTitle(text.get("clear_cache"))
            .setMessage(text.get("clear_cache_confirm"))
            .setNegativeButton(text.get("cancel"), null)
            .setPositiveButton(text.get("continue")) { _, _ ->
                CacheStorageManager.clear(this)
                // reset prepared image if it was in cache
                preparedImage = null
                directZipMode = false
                imageName.text = text.get("no_image")
                imageDetails.text = text.get("choose_hint")
                progressStatus.text = text.get("cache_cleared")
                if (::gsiInfoCard.isInitialized) gsiInfoCard.visibility = View.GONE
                updateSizes()
                refreshCacheStatus()
            }
            .show()
    }

    private fun showDownloadUrlDialog() {
        val input = EditText(this).apply {
            hint = this@MainActivity.text.get("download_url_hint")
            setSingleLine(true)
            setTextColor(palette.onSurface)
            setHintTextColor(palette.onSurfaceVariant)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(text.get("download_url_title"))
            .setView(container)
            .setNegativeButton(text.get("cancel"), null)
            .setPositiveButton(text.get("download_start")) { _, _ ->
                val url = input.text?.toString()?.trim().orEmpty()
                if (!UrlImageDownloader.isSupportedImageUrl(url)) {
                    Toast.makeText(this, text.get("download_invalid_url"), Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                startDownload(url)
            }
            .show()
    }

    private fun startDownload(url: String) {
        recordDownloadHistory(url)
        cancelPreparation()
        commandCard.visibility = View.GONE
        postInstallCard.visibility = View.GONE
        if (::gsiInfoCard.isInitialized) gsiInfoCard.visibility = View.GONE
        preparedImage = null
        systemImageBytes = null
        directZipMode = false
        chooseButton.isEnabled = false
        preparationRow.visibility = View.VISIBLE
        preparationBar.isIndeterminate = true
        preparationBar.progress = 0
        preparationText.text = text.get("preparing_image")
        imageName.text = UrlImageDownloader.guessFileName(url)
        imageDetails.text = text.get("preparing_image")
        updateSizes()

        val directory = getExternalFilesDir("dsu") ?: filesDir.resolve("dsu")
        if (!directory.exists()) directory.mkdirs()
        val dest = File(directory, UrlImageDownloader.guessFileName(url))

        val job = uiScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val ctx = currentCoroutineContext()
                    UrlImageDownloader.download(
                        url = url,
                        destination = dest,
                        shouldCancel = { !ctx.isActive },
                        onProgress = { p ->
                            runOnUiThread { updateDownloadUi(p) }
                        },
                    )
                }
                preparationRow.visibility = View.GONE
                chooseButton.isEnabled = true
                progressStatus.text = text.get("preparation_done")
                // Feed into normal inspection/preparation flow
                val uri = Uri.fromFile(result)
                worker.execute {
                    val inspection = runCatching { GsiImageInspector(contentResolver).inspect(uri) }
                        .getOrElse { ImageInspection.Invalid(ImageInspection.Reason.UNSUPPORTED_FORMAT) }
                    runOnUiThread { handleInspection(inspection) }
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                preparationRow.visibility = View.GONE
                chooseButton.isEnabled = true
                progressStatus.text = text.get("preparation_cancelled")
                imageDetails.text = text.get("preparation_cancelled")
            } catch (t: Throwable) {
                preparationRow.visibility = View.GONE
                chooseButton.isEnabled = true
                progressStatus.text = text.get("download_error").format(t.message ?: "")
                imageDetails.text = text.get("download_error").format(t.message ?: "")
            } finally {
                refreshCacheStatus()
            }
        }
        preparationJob = job
    }

    private fun updateDownloadUi(p: com.luminus.dsuloader.download.DownloadProgress) {
        preparationRow.visibility = View.VISIBLE
        val pct = p.percent
        if (pct != null) {
            preparationBar.isIndeterminate = false
            preparationBar.progress = pct
            preparationText.text = text.get("downloading").format(pct.toString())
        } else {
            preparationBar.isIndeterminate = true
            val mb = p.bytesRead / (1024 * 1024)
            preparationText.text = text.get("downloading_bytes").format("${mb} MB")
        }
    }

    private fun showGsiSourcesDialog() {
        val sources = arrayOf(
            "TrebleDroid / phhusson (GitHub)",
            "LineageOS GSI (AndyYan)",
            "PixelOS GSI",
            "Evolution X GSI",
        )
        val urls = arrayOf(
            "https://github.com/phhusson/treble_experimentations/releases",
            "https://sourceforge.net/projects/andyyan-gsi/files/",
            "https://github.com/MisterZtr/PixelOS_gsi/releases",
            "https://github.com/ahnet-69/EvolutionX-GSI/releases",
        )
        AlertDialog.Builder(this)
            .setTitle(text.get("sources_title"))
            .setItems(sources) { _, which ->
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(urls[which]))
                runCatching { startActivity(intent) }
            }
            .setNeutralButton("OK", null)
            .setMessage(text.get("sources_tip"))
            .setNegativeButton(text.get("cancel"), null)
            .show()
    }

    private fun recordDownloadHistory(url: String) {
        val prefs = getSharedPreferences(Preferences.NAME, MODE_PRIVATE)
        val existing = DownloadHistory.decode(prefs.getString(Preferences.KEY_DOWNLOAD_HISTORY, null))
        val entry = HistoryEntry(
            url = url,
            fileName = UrlImageDownloader.guessFileName(url),
            timestampMillis = System.currentTimeMillis(),
        )
        val updated = DownloadHistory.record(existing, entry)
        prefs.edit().putString(Preferences.KEY_DOWNLOAD_HISTORY, DownloadHistory.encode(updated)).apply()
    }

    private fun showDownloadHistoryDialog() {
        val prefs = getSharedPreferences(Preferences.NAME, MODE_PRIVATE)
        val entries = DownloadHistory.decode(prefs.getString(Preferences.KEY_DOWNLOAD_HISTORY, null))
        if (entries.isEmpty()) {
            Toast.makeText(this, text.get("history_empty"), Toast.LENGTH_SHORT).show()
            return
        }
        val labels = entries.map { "${it.fileName}\n${it.url}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(text.get("history_title"))
            .setItems(labels) { _, which ->
                val selected = entries[which]
                AlertDialog.Builder(this)
                    .setTitle(selected.fileName)
                    .setMessage(selected.url)
                    .setPositiveButton(text.get("download_start")) { _, _ -> startDownload(selected.url) }
                    .setNeutralButton(text.get("copy_url")) { _, _ ->
                        copyToClipboard("LUMINUS URL", selected.url)
                    }
                    .setNegativeButton(text.get("history_remove")) { _, _ ->
                        val remaining = DownloadHistory.remove(entries, selected.url)
                        prefs.edit()
                            .putString(Preferences.KEY_DOWNLOAD_HISTORY, DownloadHistory.encode(remaining))
                            .apply()
                        Toast.makeText(this, text.get("history_removed"), Toast.LENGTH_SHORT).show()
                    }
                    .show()
            }
            .setNeutralButton(text.get("history_clear")) { _, _ ->
                prefs.edit().remove(Preferences.KEY_DOWNLOAD_HISTORY).apply()
                Toast.makeText(this, text.get("history_cleared"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(text.get("cancel"), null)
            .show()
    }

    private fun pasteDownloadUrl() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val pasted = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
        if (pasted.isBlank()) {
            Toast.makeText(this, text.get("paste_empty"), Toast.LENGTH_SHORT).show()
            return
        }
        if (!UrlImageDownloader.isSupportedImageUrl(pasted)) {
            Toast.makeText(this, text.get("download_invalid_url"), Toast.LENGTH_LONG).show()
            return
        }
        startDownload(pasted)
    }

    private fun copyToClipboard(label: String, value: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        runCatching { clipboard.setPrimaryClip(ClipData.newPlainText(label, value)) }
            .onSuccess { Toast.makeText(this, text.get("copied"), Toast.LENGTH_SHORT).show() }
            .onFailure { Toast.makeText(this, text.get("command_error"), Toast.LENGTH_SHORT).show() }
    }

    private fun checkActiveDsu() {
        if (!::cleanupCard.isInitialized) return
        val canQuery = shizukuGranted || rootGranted
        if (!canQuery) {
            dsuPartitions = emptyList()
            cleanupCard.visibility = View.GONE
            return
        }
        worker.execute {
            val output = when {
                shizukuGranted -> ShizukuExecutor.run(CleanupCommand.listShizuku).getOrNull()
                else -> runCatching {
                    val process = ProcessBuilder(*CleanupCommand.listRoot)
                        .redirectErrorStream(true)
                        .start()
                    val completed = process.waitFor(15, TimeUnit.SECONDS)
                    if (!completed) {
                        process.destroyForcibly()
                        null
                    } else {
                        process.inputStream.bufferedReader().use { it.readText() }
                    }
                }.getOrNull()
            }
            val partitions = CleanupCommand.parseDsuPartitions(output)
            runOnUiThread {
                if (!::cleanupCard.isInitialized) return@runOnUiThread
                dsuPartitions = partitions
                cleanupCard.visibility = if (partitions.isNotEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun confirmCleanupDsu() {
        if (dsuPartitions.isEmpty()) return
        if (!shizukuGranted && !rootGranted) {
            Toast.makeText(this, text.get("cleanup_requires_privilege"), Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(text.get("cleanup_confirm_title"))
            .setMessage(text.get("cleanup_confirm_message").format(dsuPartitions.joinToString(", ")))
            .setNegativeButton(text.get("cancel"), null)
            .setPositiveButton(text.get("continue")) { _, _ -> cleanupDsu() }
            .show()
    }

    private fun cleanupDsu() {
        progressStatus.text = text.get("cleanup_running")
        worker.execute {
            val result = when {
                shizukuGranted -> ShizukuExecutor.run(CleanupCommand.removeShizuku)
                else -> runCatching {
                    val process = ProcessBuilder(*CleanupCommand.removeRoot)
                        .redirectErrorStream(true)
                        .start()
                    val completed = process.waitFor(60, TimeUnit.SECONDS)
                    if (!completed) {
                        process.destroyForcibly()
                        error("Timed out")
                    }
                    val output = process.inputStream.bufferedReader().use { it.readText() }
                    if (process.exitValue() != 0) error(output.ifBlank { "exit ${process.exitValue()}" })
                    output
                }
            }
            runOnUiThread {
                result.onSuccess {
                    progressStatus.text = text.get("cleanup_done")
                    dsuPartitions = emptyList()
                    if (::cleanupCard.isInitialized) cleanupCard.visibility = View.GONE
                    postInstallCard.visibility = View.VISIBLE
                    refreshDiagnostics()
                }.onFailure {
                    progressStatus.text = text.get("cleanup_error").format(it.message ?: "")
                }
            }
        }
    }

    private fun showSettings() {
        val prefs = getSharedPreferences(Preferences.NAME, MODE_PRIVATE)
        val languages = arrayOf(
            text.get("language_auto"),
            text.get("language_pt"),
            text.get("language_en"),
            text.get("language_es"),
        )
        val savedLanguage = prefs.getString(Preferences.KEY_LANGUAGE, AppLanguage.AUTO.preferenceValue)
        val selectedLanguage = when (savedLanguage) {
            AppLanguage.PORTUGUESE.preferenceValue -> 1
            AppLanguage.ENGLISH.preferenceValue -> 2
            AppLanguage.SPANISH.preferenceValue -> 3
            else -> 0
        }
        val themes = arrayOf(
            text.get("theme_system"),
            text.get("theme_light"),
            text.get("theme_dark"),
        )
        val selectedTheme = when (Preferences.resolveTheme(prefs.getString(Preferences.KEY_THEME, null))) {
            AppTheme.LIGHT -> 1
            AppTheme.DARK -> 2
            AppTheme.SYSTEM -> 0
        }
        AlertDialog.Builder(this)
            .setTitle(text.get("settings_title"))
            .setSingleChoiceItems(languages, selectedLanguage) { _, which ->
                val preference = when (which) {
                    1 -> AppLanguage.PORTUGUESE.preferenceValue
                    2 -> AppLanguage.ENGLISH.preferenceValue
                    3 -> AppLanguage.SPANISH.preferenceValue
                    else -> AppLanguage.AUTO.preferenceValue
                }
                prefs.edit().putString(Preferences.KEY_LANGUAGE, preference).apply()
            }
            .setNeutralButton(text.get("theme_title")) { _, _ -> showThemeDialog() }
            .setPositiveButton(text.get("continue")) { dialog, _ ->
                dialog.dismiss()
                recreate()
            }
            .setNegativeButton(text.get("cancel"), null)
            .show()
    }

    private fun showThemeDialog() {
        val prefs = getSharedPreferences(Preferences.NAME, MODE_PRIVATE)
        val themes = arrayOf(
            text.get("theme_system"),
            text.get("theme_light"),
            text.get("theme_dark"),
        )
        val selectedTheme = when (Preferences.resolveTheme(prefs.getString(Preferences.KEY_THEME, null))) {
            AppTheme.LIGHT -> 1
            AppTheme.DARK -> 2
            AppTheme.SYSTEM -> 0
        }
        AlertDialog.Builder(this)
            .setTitle(text.get("theme_title"))
            .setSingleChoiceItems(themes, selectedTheme) { dialog, which ->
                val preference = when (which) {
                    1 -> AppTheme.LIGHT.preferenceValue
                    2 -> AppTheme.DARK.preferenceValue
                    else -> AppTheme.SYSTEM.preferenceValue
                }
                prefs.edit().putString(Preferences.KEY_THEME, preference).apply()
                dialog.dismiss()
                recreate()
            }
            .setNegativeButton(text.get("cancel"), null)
            .show()
    }

    private fun sizeInput(hint: String) = EditText(this).apply {
        this.hint = hint
        textSize = 15f
        setTextColor(palette.onSurface)
        setHintTextColor(palette.onSurfaceVariant)
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        setSingleLine(true)
        minHeight = dp(56)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = rounded(palette.surfaceContainerLowest, 16).apply {
            setStroke(dp(1), palette.outline)
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }

    private fun primaryButton(title: String, onClick: () -> Unit) = object : Button(this) {
        override fun setEnabled(enabled: Boolean) {
            super.setEnabled(enabled)
            alpha = if (enabled) 1f else 0.45f
        }
    }.apply {
        text = title
        textSize = 15f
        isAllCaps = false
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(palette.onPrimary)
        background = rounded(palette.primary, 28)
        stateListAnimator = null
        elevation = 0f
        setPadding(dp(20), dp(10), dp(20), dp(10))
        setOnClickListener { onClick() }
    }

    private fun tonalButton(title: String, onClick: () -> Unit) = object : Button(this) {
        override fun setEnabled(enabled: Boolean) {
            super.setEnabled(enabled)
            alpha = if (enabled) 1f else 0.45f
        }
    }.apply {
        text = title
        textSize = 14f
        isAllCaps = false
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(palette.onSecondaryContainer)
        background = rounded(palette.secondaryContainer, 20)
        stateListAnimator = null
        elevation = 0f
        minHeight = 0
        minimumHeight = 0
        setPadding(dp(16), dp(10), dp(16), dp(10))
        setOnClickListener { onClick() }
    }

    private fun radioButton(id: Int, title: String) = RadioButton(this).apply {
        this.id = id
        text = title
        textSize = 15f
        setTextColor(palette.onSurface)
        setPadding(dp(8), dp(10), dp(8), dp(10))
        buttonTintList = ColorStateList(
            arrayOf(
                intArrayOf(android.R.attr.state_checked),
                intArrayOf(-android.R.attr.state_checked),
            ),
            intArrayOf(palette.primary, palette.outline),
        )
    }

    private fun card(
        backgroundColor: Int = palette.surfaceContainerLow,
        strokeColor: Int = palette.outlineVariant,
    ) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(backgroundColor, 28).apply {
            setStroke(dp(1), strokeColor)
        }
        setPadding(dp(20), dp(20), dp(20), dp(20))
    }

    private fun sectionLabel(value: String) = label(value, 12f, palette.primary, true).apply {
        letterSpacing = .10f
    }

    private fun infoLine(value: String, color: Int = palette.onSurfaceVariant) =
        label(value, 12f, color).apply { setLineSpacing(dp(2).toFloat(), 1f) }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)
    }

    private fun stepRow(number: String, title: String, detail: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.TOP
        setPadding(0, dp(16), 0, 0)
        addView(TextView(this@MainActivity).apply {
            text = number
            textSize = 13f
            setTextColor(palette.onPrimaryContainer)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            background = rounded(palette.primaryContainer, 16)
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
        })
        val copy = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(1), 0, 0)
            addView(label(title, 15f, palette.onSurface, true))
            addView(label(detail, 13f, palette.onSurfaceVariant).apply {
                setPadding(0, dp(4), 0, 0)
                setLineSpacing(dp(2).toFloat(), 1f)
            })
        }
        addView(copy, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create(typeface, Typeface.BOLD)
        }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onResume() {
        super.onResume()
        if (::diagStatus.isInitialized) {
            refreshShizukuState()
            refreshDiagnostics()
            refreshCacheStatus()
        }
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        } catch (_: Throwable) { }
        preparationJob?.cancel()
        uiScope.cancel()
        worker.shutdownNow()
        super.onDestroy()
    }

    private inner class LogoView(context: Context) : View(context) {
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w * .5f
            val cy = h * .5f
            val radius = w * .5f

            paint.style = android.graphics.Paint.Style.FILL
            paint.color = Color.rgb(18, 26, 46)
            canvas.drawRoundRect(android.graphics.RectF(0f, 0f, w, h), radius * .42f, radius * .42f, paint)

            paint.color = Color.rgb(28, 40, 68)
            val inset = w * .08f
            canvas.drawRoundRect(android.graphics.RectF(inset, inset, w - inset, h - inset), radius * .34f, radius * .34f, paint)

            val r = w * .30f
            fun hex(scale: Float): android.graphics.Path = android.graphics.Path().apply {
                val rr = r * scale
                moveTo(cx, cy - rr)
                lineTo(cx + rr * .866f, cy - rr * .5f)
                lineTo(cx + rr * .866f, cy + rr * .5f)
                lineTo(cx, cy + rr)
                lineTo(cx - rr * .866f, cy + rr * .5f)
                lineTo(cx - rr * .866f, cy - rr * .5f)
                close()
            }
            paint.color = Color.rgb(58, 88, 170)
            paint.alpha = 90
            canvas.drawPath(hex(1.08f), paint)

            paint.alpha = 255
            paint.color = Color.rgb(78, 114, 240)
            canvas.drawPath(hex(1f), paint)

            paint.color = Color.rgb(138, 167, 255)
            paint.alpha = 70
            canvas.drawPath(hex(0.72f), paint)
            paint.alpha = 255

            paint.color = Color.rgb(220, 232, 255)
            canvas.drawCircle(cx, cy, r * .46f, paint)

            paint.color = Color.WHITE
            canvas.drawCircle(cx, cy, r * .30f, paint)

            fun sparkle(sx: Float, sy: Float, size: Float, color: Int) {
                paint.color = color
                val p = android.graphics.Path().apply {
                    moveTo(sx, sy - size)
                    lineTo(sx + size * .28f, sy - size * .28f)
                    lineTo(sx + size, sy)
                    lineTo(sx + size * .28f, sy + size * .28f)
                    lineTo(sx, sy + size)
                    lineTo(sx - size * .28f, sy + size * .28f)
                    lineTo(sx - size, sy)
                    lineTo(sx - size * .28f, sy - size * .28f)
                    close()
                }
                canvas.drawPath(p, paint)
            }
            sparkle(cx + r * .72f, cy - r * .78f, r * .24f, Color.rgb(127, 227, 255))
            sparkle(cx - r * .70f, cy + r * .68f, r * .13f, Color.rgb(189, 239, 255))
        }
    }

    private inner class Palette {
        val surface = Color.rgb(247, 249, 255)
        val surfaceContainerLowest = Color.rgb(255, 255, 255)
        val surfaceContainerLow = Color.rgb(242, 245, 252)
        val surfaceContainer = Color.rgb(236, 240, 249)
        val surfaceContainerHigh = Color.rgb(230, 235, 246)

        val primary = Color.rgb(74, 99, 214)
        val onPrimary = Color.WHITE
        val primaryContainer = Color.rgb(220, 228, 255)
        val onPrimaryContainer = Color.rgb(16, 34, 88)

        val secondaryContainer = Color.rgb(223, 229, 248)
        val onSecondaryContainer = Color.rgb(35, 45, 72)

        val onSurface = Color.rgb(25, 28, 36)
        val onSurfaceVariant = Color.rgb(69, 75, 92)

        val outline = Color.rgb(120, 128, 146)
        val outlineVariant = Color.rgb(199, 206, 222)

        val error = Color.rgb(186, 26, 26)
        val success = Color.rgb(30, 122, 78)

        val warningContainer = Color.rgb(255, 242, 219)
        val onWarningContainer = Color.rgb(82, 55, 8)
        val warningOutline = Color.rgb(236, 214, 170)
    }

    private companion object {
        const val REQUEST_SELECT_IMAGE = 1001
        const val MODE_SHIZUKU_ID = 1002
        const val MODE_ROOT_ID = 1003
        const val MODE_ADB_ID = 1004
        const val PREFERENCES = "luminus_settings"
        const val KEY_LANGUAGE = "language"
    }
}
