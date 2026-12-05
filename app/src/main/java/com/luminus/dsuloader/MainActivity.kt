package com.luminus.dsuloader

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.luminus.dsuloader.config.SizeConfiguration
import com.luminus.dsuloader.install.InstallCommand
import com.luminus.dsuloader.install.InstallMode
import com.luminus.dsuloader.install.WirelessAdbPairing
import com.luminus.dsuloader.image.GsiImage
import com.luminus.dsuloader.image.GsiImageInspector
import com.luminus.dsuloader.image.ImageInspection
import com.luminus.dsuloader.localization.AppLanguage
import com.luminus.dsuloader.localization.AppText
import com.luminus.dsuloader.localization.LanguageResolver
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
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
    private lateinit var commandCard: LinearLayout
    private lateinit var commandText: TextView
    private lateinit var copyButton: Button
    private lateinit var wirelessPairingPanel: LinearLayout
    private lateinit var pairingAddressInput: EditText
    private lateinit var pairingPortInput: EditText
    private lateinit var pairingCodeInput: EditText
    private lateinit var pairingStatus: TextView
    private lateinit var pairingButton: Button
    private lateinit var chooseButton: Button
    private lateinit var startButton: Button
    private lateinit var progressStatus: TextView
    private lateinit var palette: Palette

    private var preparedImage: File? = null
    private var systemImageBytes: Long? = null
    private var rootDetected = false
    private var rootGranted = false
    private var checkingRoot = true
    private var updatingFields = false
    private var installMode = InstallMode.ADB

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val languagePreference = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
            .getString(KEY_LANGUAGE, AppLanguage.AUTO.preferenceValue)
        text = AppText(LanguageResolver.resolve(languagePreference))
        palette = Palette()
        window.statusBarColor = palette.background
        window.navigationBarColor = palette.background
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        buildScreen()
        updateSizes()
        detectRoot()
    }

    private fun updateWirelessPairing(copied: Boolean = false) {
        if (!::pairingStatus.isInitialized) return
        val address = pairingAddressInput.text.toString()
        val port = pairingPortInput.text.toString()
        val code = pairingCodeInput.text.toString()
        val empty = address.isBlank() && port.isBlank() && code.isBlank()
        val error = if (empty) null else WirelessAdbPairing.validate(address, port, code)
        val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        pairingButton.isEnabled = supported && !empty && error == null
        pairingStatus.text = when {
            !supported -> text.get("wireless_pairing_unavailable")
            empty -> text.get("wireless_pairing_enter_details")
            error != null -> text.get(
                when (error) {
                    WirelessAdbPairing.ValidationError.INVALID_IP_ADDRESS -> "wireless_pairing_invalid_ip"
                    WirelessAdbPairing.ValidationError.INVALID_PORT -> "wireless_pairing_invalid_port"
                    WirelessAdbPairing.ValidationError.INVALID_PAIRING_CODE -> "wireless_pairing_invalid_code"
                },
            )
            copied -> text.get("wireless_pairing_copied")
            else -> text.get("wireless_pairing_ready")
        }
        pairingStatus.setTextColor(
            when {
                !supported -> palette.error
                empty -> palette.muted
                error != null -> palette.error
                copied -> palette.success
                else -> palette.muted
            },
        )
    }

    private fun copyWirelessPairingCommand() {
        if (!pairingButton.isEnabled) {
            updateWirelessPairing()
            return
        }
        val command = WirelessAdbPairing.buildCommand(
            pairingAddressInput.text.toString(),
            pairingPortInput.text.toString(),
            pairingCodeInput.text.toString(),
        )
        runCatching {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("LUMINUS ADB pairing", command))
        }.onSuccess {
            updateWirelessPairing(copied = true)
        }.onFailure {
            pairingStatus.text = text.get("wireless_pairing_copy_error")
            pairingStatus.setTextColor(palette.error)
        }
    }

    private fun buildScreen() {
        val scroll = ScrollView(this).apply { setBackgroundColor(palette.background) }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(30))
        }

        scroll.addView(page)

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brandRow.addView(LogoView(this), LinearLayout.LayoutParams(dp(54), dp(54)))
        val brandCopy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        brandCopy.addView(label("LUMINUS", 19f, palette.ink, true))
        brandCopy.addView(label("DSU LOADER", 12f, palette.muted, true).apply { letterSpacing = .16f })
        brandRow.addView(brandCopy)
        val settingsButton = button(text.get("settings"), palette.accentSoft, palette.accent) {
            showSettings()
        }
        brandRow.addView(settingsButton, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        })
        page.addView(brandRow)

        page.addView(label(text.get("tagline"), 32f, palette.ink, true).apply {
            setPadding(0, dp(30), 0, dp(10))
        })
        page.addView(label(text.get("intro"), 15f, palette.muted).apply {
            setPadding(0, 0, 0, dp(20))
        })

        val statusCard = card()
        statusCard.addView(sectionLabel(text.get("selected_image")))
        imageName = label(text.get("no_image"), 18f, palette.ink, true).apply {
            setPadding(0, dp(12), 0, dp(6))
        }
        statusCard.addView(imageName)
        imageDetails = label(text.get("choose_hint"), 13f, palette.muted)
        statusCard.addView(imageDetails)
        page.addView(statusCard)

        chooseButton = button(text.get("choose_image"), palette.accent, Color.WHITE) { selectImage() }
        page.addView(chooseButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(56),
        ).apply {
            topMargin = dp(14)
            bottomMargin = dp(18)
        })

        val sizeCard = card()
        sizeCard.addView(sectionLabel(text.get("sizes_title")))
        systemSizeInput = sizeInput(text.get("system_size"))
        userdataSizeInput = sizeInput(text.get("userdata_size")).apply { setText("8") }
        sizeCard.addView(systemSizeInput)
        sizeCard.addView(userdataSizeInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(52),
        ).apply { topMargin = dp(10) })
        sizeHelp = label(text.get("size_waiting"), 12f, palette.muted).apply {
            setPadding(0, dp(10), 0, 0)
        }
        sizeCard.addView(sizeHelp)
        sizeStatus = label("", 12f, palette.muted).apply { setPadding(0, dp(6), 0, 0) }
        sizeCard.addView(sizeStatus)
        page.addView(sizeCard)
        val sizeWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = updateSizes()
            override fun afterTextChanged(s: Editable?) = Unit
        }
        systemSizeInput.addTextChangedListener(sizeWatcher)
        userdataSizeInput.addTextChangedListener(sizeWatcher)
        val modeCard = card().apply { setPadding(dp(18), dp(16), dp(18), dp(16)) }
        modeCard.addView(sectionLabel(text.get("install_mode")))
        modeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val adbRadio = RadioButton(this).apply {
            id = MODE_ADB_ID
            text = this@MainActivity.text.get("mode_adb")
            textSize = 14f
            setTextColor(palette.ink)
        }
        val rootRadio = RadioButton(this).apply {
            id = MODE_ROOT_ID
            text = this@MainActivity.text.get("mode_root")
            textSize = 14f
            setTextColor(palette.ink)
        }
        modeGroup.addView(adbRadio)
        modeGroup.addView(rootRadio)
        modeGroup.check(MODE_ADB_ID)
        modeGroup.setOnCheckedChangeListener { _, checkedId ->
            installMode = if (checkedId == MODE_ROOT_ID) InstallMode.ROOT else InstallMode.ADB
            updateInstallMode()
        }
        modeCard.addView(modeGroup)
        rootStatus = label(text.get("root_status_checking"), 12f, palette.muted).apply {
            setPadding(0, dp(4), 0, dp(4))
        }
        modeCard.addView(rootStatus)
        rootPermissionButton = button(text.get("request_root"), palette.accentSoft, palette.accent) {
            requestRootPermission()
        }
        modeCard.addView(rootPermissionButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(46),
        ).apply { topMargin = dp(6) })
        modeCard.addView(label(text.get("adb_help"), 12f, palette.muted).apply {
            setPadding(0, dp(12), 0, 0)
        })
        wirelessPairingPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(16), 0, 0)
        }
        wirelessPairingPanel.addView(sectionLabel(text.get("wireless_pairing_title")))
        wirelessPairingPanel.addView(label(text.get("wireless_pairing_setup"), 12f, palette.muted).apply {
            setPadding(0, dp(8), 0, dp(10))
        })
        pairingAddressInput = textInput(text.get("wireless_pairing_ip"))
        wirelessPairingPanel.addView(pairingAddressInput)
        val pairingFields = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        pairingPortInput = numberInput(text.get("wireless_pairing_port"), 5)
        pairingCodeInput = numberInput(text.get("wireless_pairing_code"), 6)
        pairingFields.addView(pairingPortInput, LinearLayout.LayoutParams(0, dp(52), 1f))
        pairingFields.addView(pairingCodeInput, LinearLayout.LayoutParams(0, dp(52), 1f).apply {
            marginStart = dp(8)
        })
        wirelessPairingPanel.addView(pairingFields, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(52),
        ).apply { topMargin = dp(8) })
        pairingStatus = label(text.get("wireless_pairing_enter_details"), 12f, palette.muted).apply {
            setPadding(0, dp(10), 0, dp(8))
        }
        wirelessPairingPanel.addView(pairingStatus)
        pairingButton = button(
            text.get("wireless_pairing_copy"),
            palette.accentSoft,
            palette.accent,
        ) { copyWirelessPairingCommand() }
        wirelessPairingPanel.addView(pairingButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(46),
        ))
        val pairingWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) =
                updateWirelessPairing()
            override fun afterTextChanged(s: Editable?) = Unit
        }
        pairingAddressInput.addTextChangedListener(pairingWatcher)
        pairingPortInput.addTextChangedListener(pairingWatcher)
        pairingCodeInput.addTextChangedListener(pairingWatcher)
        modeCard.addView(wirelessPairingPanel)
        modeCard.addView(label(text.get("root_help"), 12f, palette.muted).apply {
            setPadding(0, dp(6), 0, 0)
        })
        page.addView(modeCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(16) })

        val stepsCard = card()
        stepsCard.addView(sectionLabel(text.get("steps")))
        stepsCard.addView(stepRow("01", text.get("step_validate"), text.get("step_validate_detail")))
        stepsCard.addView(stepRow("02", text.get("step_configure"), text.get("step_configure_detail")))
        stepsCard.addView(stepRow("03", text.get("step_install"), text.get("step_install_detail")))
        page.addView(stepsCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(16) })

        val warningCard = card().apply {
            setBackgroundColor(palette.warningBackground)
        }
        warningCard.addView(label(text.get("about_warning"), 14f, palette.warningInk, true))
        warningCard.addView(label(text.get("temporary_warning"), 12f, palette.warningInk).apply {
            setPadding(0, dp(8), 0, 0)
        })
        warningCard.addView(label(text.get("backup_warning"), 12f, palette.warningInk).apply {
            setPadding(0, dp(6), 0, 0)
        })
        warningCard.addView(label(text.get("risk_warning"), 12f, palette.warningInk).apply {
            setPadding(0, dp(6), 0, 0)
        })
        page.addView(warningCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(16) })

        startButton = button(text.get("start_dsu"), palette.accent, Color.WHITE) { startDsu() }
        page.addView(startButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(56),
        ).apply {
            topMargin = dp(18)
            bottomMargin = dp(8)
        })
        progressStatus = label("", 13f, palette.muted)
        page.addView(progressStatus)

        commandCard = card().apply { visibility = View.GONE }
        commandCard.addView(sectionLabel(text.get("command_title")))
        commandText = label("", 12f, palette.ink).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(0, dp(12), 0, dp(12))
        }
        commandCard.addView(commandText)
        copyButton = button(text.get("copy_command"), palette.accentSoft, palette.accent) {
            copyAdbCommand()
        }
        commandCard.addView(copyButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48),
        ))
        page.addView(commandCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(18) })

        page.addView(label(text.get("made_by"), 12f, palette.muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, 0)
        })
        setContentView(scroll)
        updateInstallMode()
    }

    private fun selectImage() {
        commandCard.visibility = View.GONE
        chooseButton.isEnabled = false
        preparedImage = null
        systemImageBytes = null
        imageName.text = text.get("verifying_image")
        imageDetails.text = text.get("preparing_image")
        updateSizes()
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/octet-stream"))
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
            val prepared = if (
                inspection is ImageInspection.Valid &&
                inspection.image.container != GsiImage.Container.DSU_ARCHIVE
            ) {
                runCatching { prepareForAdb(inspection.image) }.getOrNull()
            } else {
                null
            }
            runOnUiThread {
                when (inspection) {
                    is ImageInspection.Invalid -> {
                        preparedImage = null
                        systemImageBytes = null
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
                    }
                    is ImageInspection.Valid -> {
                        systemImageBytes = inspection.image.systemImageSizeBytes
                        preparedImage = prepared?.first
                        imageName.text = inspection.image.displayName
                        imageDetails.text = when {
                            inspection.image.container == GsiImage.Container.DSU_ARCHIVE ->
                                text.get("archive_unsupported")
                            prepared == null -> text.get("prepare_error")
                            else -> text.get("image_ready").format(
                                inspection.image.partitions.joinToString(),
                            )
                        }
                        SizeConfiguration.recommendedSystemSize(systemImageBytes ?: 0L)?.let { recommended ->
                            updatingFields = true
                            systemSizeInput.setText(SizeConfiguration.gbFromBytes(recommended))
                            updatingFields = false
                        }
                    }
                }
                updateSizes()
            }
        }
    }

    private fun prepareForAdb(image: GsiImage): Pair<File, Long> {
        require(image.container != GsiImage.Container.DSU_ARCHIVE) {
            "ZIP"
        }
        val directory = getExternalFilesDir("dsu") ?: filesDir.resolve("dsu")
        if (!directory.exists() && !directory.mkdirs()) error("Storage unavailable")
        val destination = File(directory, "system.raw.gz")
        var rawSize = 0L
        contentResolver.openInputStream(image.source)?.buffered()?.use { input ->
            FileOutputStream(destination).buffered().use { output ->
                when (image.container) {
                    GsiImage.Container.GZIP_IMAGE -> {
                        input.copyTo(output)
                        rawSize = image.systemImageSizeBytes ?: error("Unknown image size")
                    }
                    GsiImage.Container.RAW_IMAGE -> GZIPOutputStream(output).use { gzip ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            rawSize = Math.addExact(rawSize, count.toLong())
                            gzip.write(buffer, 0, count)
                        }
                    }
                    GsiImage.Container.DSU_ARCHIVE -> error("Unsupported ZIP image")
                }
            }
        } ?: error("Unable to open image")
        return destination to rawSize
    }

    private fun updateSizes() {
        if (!::sizeStatus.isInitialized || updatingFields) return
        val imageSize = systemImageBytes
        val minimum = imageSize?.let { SizeConfiguration.minimumSystemSize(it) }
        val recommended = imageSize?.let { SizeConfiguration.recommendedSystemSize(it) }
        if (minimum != null && recommended != null) {
            sizeHelp.text = text.get("minimum_system").format(
                SizeConfiguration.gbFromBytes(minimum),
                SizeConfiguration.gbFromBytes(recommended),
            )
        } else {
            sizeHelp.text = text.get("size_waiting")
        }

        val available = availableSpaceBytes()
        val systemBytes = SizeConfiguration.bytesFromGb(systemSizeInput.text.toString())
        val userdataBytes = SizeConfiguration.bytesFromGb(userdataSizeInput.text.toString())
        val validation = SizeConfiguration.validate(systemBytes, userdataBytes, minimum, available)
        sizeStatus.text = text.get("available_space").format(SizeConfiguration.gbFromBytes(available))
        when (validation) {
            is SizeConfiguration.Validation.Invalid -> {
                sizeStatus.text = "${sizeStatus.text}\n${validation.problem.localizedMessage()}"
                sizeStatus.setTextColor(palette.error)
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

    private fun updateInstallMode() {
        if (!::rootPermissionButton.isInitialized) return
        val isRootMode = installMode == InstallMode.ROOT
        rootStatus.visibility = if (isRootMode) View.VISIBLE else View.GONE
        rootPermissionButton.visibility = if (isRootMode) View.VISIBLE else View.GONE
        rootStatus.text = when {
            checkingRoot -> text.get("root_status_checking")
            rootGranted -> text.get("root_status_granted")
            rootDetected -> text.get("root_status_unverified")
            else -> text.get("root_status_missing")
        }
        rootStatus.setTextColor(if (rootGranted) palette.success else palette.muted)
        rootPermissionButton.isEnabled = rootDetected && !checkingRoot
        wirelessPairingPanel.visibility = if (isRootMode) View.GONE else View.VISIBLE
        updateWirelessPairing()
        if (::commandCard.isInitialized) {
            commandCard.visibility = if (
                installMode == InstallMode.ADB &&
                preparedImage != null &&
                startButton.isEnabled
            ) View.VISIBLE else View.GONE
        }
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
                if (!granted) Toast.makeText(
                    this,
                    text.get("root_status_denied"),
                    Toast.LENGTH_LONG,
                ).show()
                updateInstallMode()
            }
        }
    }

    private fun startDsu() {
        if (!startButton.isEnabled || preparedImage == null) return
        if (installMode == InstallMode.ROOT && !rootGranted) {
            if (!rootDetected) {
                progressStatus.text = text.get("root_status_missing")
                Toast.makeText(this, text.get("root_status_missing"), Toast.LENGTH_LONG).show()
            } else {
                progressStatus.text = text.get("root_required")
                requestRootPermission()
            }
            return
        }
        AlertDialog.Builder(this)
            .setTitle(text.get("confirm_title"))
            .setMessage("${text.get("confirm_message")}\n\n${text.get("confirm_backup")}")
            .setNegativeButton(text.get("cancel"), null)
            .setPositiveButton(text.get("continue")) { _, _ ->
                if (installMode == InstallMode.ADB) copyAdbCommand() else installWithRoot()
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
                }.onFailure {
                    progressStatus.text = text.get("install_error").format(
                        it.message?.takeIf { message -> message.isNotBlank() }
                            ?: text.get("install_unavailable"),
                    )
                }
                updateSizes()
            }
        }
    }

    private fun showSettings() {
        val languages = arrayOf(
            text.get("language_auto"),
            text.get("language_pt"),
            text.get("language_en"),
            text.get("language_es"),
        )
        val savedLanguage = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
            .getString(KEY_LANGUAGE, AppLanguage.AUTO.preferenceValue)
        val selectedLanguage = when (savedLanguage) {
            AppLanguage.PORTUGUESE.preferenceValue -> 1
            AppLanguage.ENGLISH.preferenceValue -> 2
            AppLanguage.SPANISH.preferenceValue -> 3
            else -> 0
        }
        AlertDialog.Builder(this)
            .setTitle("${text.get("settings_title")} · ${text.get("language")}")
            .setSingleChoiceItems(languages, selectedLanguage) { dialog, which ->
                val preference = when (which) {
                    1 -> AppLanguage.PORTUGUESE.preferenceValue
                    2 -> AppLanguage.ENGLISH.preferenceValue
                    3 -> AppLanguage.SPANISH.preferenceValue
                    else -> AppLanguage.AUTO.preferenceValue
                }
                getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                    .putString(KEY_LANGUAGE, preference)
                    .apply()
                dialog.dismiss()
                recreate()
            }
            .setNegativeButton(text.get("cancel"), null)
            .show()
    }

    private fun sizeInput(hint: String) = EditText(this).apply {
        this.hint = hint
        textSize = 14f
        setTextColor(palette.ink)
        setHintTextColor(palette.muted)
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        setSingleLine(true)
        setPadding(dp(12), 0, dp(12), 0)
        background = rounded(Color.WHITE, 12).apply {
            setStroke(dp(1), palette.border)
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(52),
        )
    }

    private fun textInput(hint: String) = EditText(this).apply {
        this.hint = hint
        textSize = 14f
        setTextColor(palette.ink)
        setHintTextColor(palette.muted)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        singleLine = true
        setPadding(dp(12), 0, dp(12), 0)
        background = rounded(Color.WHITE, 12).apply { setStroke(dp(1), palette.border) }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(52),
        )
    }

    private fun numberInput(hint: String, maxLength: Int) = EditText(this).apply {
        this.hint = hint
        textSize = 14f
        setTextColor(palette.ink)
        setHintTextColor(palette.muted)
        inputType = InputType.TYPE_CLASS_NUMBER or (
            if (maxLength == 6) InputType.TYPE_NUMBER_VARIATION_PASSWORD else 0
        )
        filters = arrayOf(InputFilter.LengthFilter(maxLength))
        singleLine = true
        setPadding(dp(12), 0, dp(12), 0)
        background = rounded(Color.WHITE, 12).apply { setStroke(dp(1), palette.border) }
    }

    private fun button(
        title: String,
        backgroundColor: Int,
        textColor: Int,
        onClick: () -> Unit,
    ) = Button(this).apply {
        text = title
        textSize = 14f
        isAllCaps = false
        setTextColor(textColor)
        background = rounded(backgroundColor, 14)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        setOnClickListener { onClick() }
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(palette.surface, 22)
        setPadding(dp(18), dp(18), dp(18), dp(18))
    }

    private fun sectionLabel(value: String) = label(value, 10f, palette.muted, true).apply {
        letterSpacing = .12f
    }

    private fun stepRow(number: String, title: String, detail: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(14), 0, 0)
        addView(label(number, 12f, palette.accent, true).apply {
            gravity = Gravity.CENTER
            background = rounded(palette.accentSoft, 12)
            setPadding(dp(9), dp(8), dp(9), dp(8))
        })
        val copy = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            addView(label(title, 14f, palette.ink, true))
            addView(label(detail, 12f, palette.muted).apply { setPadding(0, dp(3), 0, 0) })
        }
        addView(copy)
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private inner class Palette {
        val background = Color.rgb(246, 248, 252)
        val surface = Color.WHITE
        val ink = Color.rgb(21, 31, 49)
        val muted = Color.rgb(107, 120, 140)
        val accent = Color.rgb(50, 91, 232)
        val accentSoft = Color.rgb(232, 238, 255)
        val border = Color.rgb(218, 225, 238)
        val error = Color.rgb(176, 44, 44)
        val success = Color.rgb(28, 124, 80)
        val warningInk = Color.rgb(115, 77, 12)
        val warningBackground = Color.rgb(255, 247, 226)
    }

    private inner class LogoView(context: Context) : View(context) {
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val bounds = android.graphics.RectF(0f, 0f, w, h)
            paint.color = palette.ink
            canvas.drawRoundRect(bounds, dp(17).toFloat(), dp(17).toFloat(), paint)
            paint.color = palette.accent
            val cx = w * .5f
            val cy = h * .49f
            val r = w * .29f
            val path = android.graphics.Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r * .83f, cy - r * .48f)
                lineTo(cx + r * .83f, cy + r * .48f)
                lineTo(cx, cy + r)
                lineTo(cx - r * .83f, cy + r * .48f)
                lineTo(cx - r * .83f, cy - r * .48f)
                close()
            }
            canvas.drawPath(path, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(cx, cy, r * .31f, paint)
            paint.color = Color.rgb(135, 226, 255)
            canvas.drawCircle(cx + r * .62f, cy - r * .72f, r * .16f, paint)
        }
    }

    private companion object {
        const val REQUEST_SELECT_IMAGE = 1001
        const val MODE_ADB_ID = 1002
        const val MODE_ROOT_ID = 1003
        const val PREFERENCES = "luminus_settings"
        const val KEY_LANGUAGE = "language"
    }
}
