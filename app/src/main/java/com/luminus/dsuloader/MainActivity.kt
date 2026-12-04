package com.luminus.dsuloader

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.luminus.dsuloader.image.GsiImage
import com.luminus.dsuloader.image.GsiImageInspector
import com.luminus.dsuloader.image.ImageInspection
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPOutputStream
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var selectedImage: TextView
    private lateinit var adbCommand: TextView
    private lateinit var copyCommandButton: Button
    private val inspectionExecutor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(32, 48, 32, 32)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }

        content.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 28f
            gravity = Gravity.CENTER
        })
        content.addView(TextView(this).apply {
            text = "Dynamic System Installer · Android 17 / API 37"
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 32)
        })

        selectedImage = TextView(this).apply {
            text = "Nenhuma imagem selecionada"
            textSize = 16f
            setPadding(0, 8, 0, 24)
        }
        content.addView(selectedImage)
        adbCommand = TextView(this).apply { textSize = 12f; setPadding(0, 8, 0, 16) }
        content.addView(adbCommand)
        copyCommandButton = Button(this).apply {
            text = "Copiar comando ADB"
            isEnabled = false
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Comando DSU ADB", adbCommand.text))
                Toast.makeText(this@MainActivity, "Comando copiado", Toast.LENGTH_SHORT).show()
            }
        }
        content.addView(copyCommandButton)

        content.addView(Button(this).apply {
            text = "Selecionar imagem GSI"
            setOnClickListener { selectImage() }
        })
        content.addView(TextView(this).apply {
            text = "Desenvolvido por Sane Hyuke"
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 0)
        })
        setContentView(content)
    }

    private fun selectImage() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/octet-stream"))
        }
        startActivityForResult(intent, REQUEST_SELECT_IMAGE)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_SELECT_IMAGE || resultCode != RESULT_OK) return

        val uri = data?.data ?: return
        selectedImage.text = "Validando imagem…"
        copyCommandButton.isEnabled = false
        inspectionExecutor.execute {
            val inspection = GsiImageInspector(contentResolver).inspect(uri)
            val prepared = if (inspection is ImageInspection.Valid && inspection.image.container != GsiImage.Container.DSU_ARCHIVE) {
                runCatching { prepareForAdb(inspection.image) }.getOrNull()
            } else null
            runOnUiThread {
                selectedImage.text = when (inspection) {
                    is ImageInspection.Valid -> buildString {
                        append(inspection.image.displayName)
                        append("\nPartições: ")
                        append(inspection.image.partitions.joinToString())
                        append("\nFormato: ")
                        append(inspection.image.container.name)
                        append(
                            when {
                                inspection.image.container == GsiImage.Container.DSU_ARCHIVE -> "\nPacote ZIP reconhecido; preparação ADB ainda não disponível."
                                prepared == null -> "\nFalha ao preparar arquivo para ADB."
                                else -> "\nArquivo pronto para ADB."
                            },
                        )
                    }
                    is ImageInspection.Invalid -> "Imagem não reconhecida: ${inspection.reason}"
                }
                adbCommand.text = prepared?.let { (file, rawSize) ->
                    "Comando ADB (system.raw.gz):\nadb shell am start-activity -n com.android.dynsystem/com.android.dynsystem.VerificationActivity -a android.os.image.action.START_INSTALL -d file://${file.absolutePath} --el KEY_SYSTEM_SIZE $rawSize --el KEY_USERDATA_SIZE 8589934592"
                }.orEmpty()
                copyCommandButton.isEnabled = prepared != null
            }
        }
    }

    private fun prepareForAdb(image: GsiImage): Pair<File, Long> {
        val destinationDir = getExternalFilesDir("dsu") ?: filesDir.resolve("dsu")
        destinationDir.mkdirs()
        val destination = File(destinationDir, "system.raw.gz")
        var rawSize = 0L
        contentResolver.openInputStream(image.source)?.buffered()?.use { input ->
            FileOutputStream(destination).buffered().use { output ->
                when (image.container) {
                    GsiImage.Container.GZIP_IMAGE -> {
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                        }
                        rawSize = image.systemImageSizeBytes ?: error("Tamanho da imagem desconhecido")
                    }
                    GsiImage.Container.RAW_IMAGE -> {
                        GZIPOutputStream(output).use { gzip ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                rawSize += count
                                gzip.write(buffer, 0, count)
                            }
                        }
                    }
                    GsiImage.Container.DSU_ARCHIVE ->
                        error("Preparação de ZIP DSU ainda não disponível")
                }
            }
        } ?: error("Não foi possível abrir a imagem")
        return destination to rawSize
    }

    override fun onDestroy() {
        inspectionExecutor.shutdownNow()
        super.onDestroy()
    }

    private companion object {
        const val REQUEST_SELECT_IMAGE = 1001
    }
}
