package com.luminus.dsuloader

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.luminus.dsuloader.image.GsiImage
import com.luminus.dsuloader.image.GsiImageInspector
import com.luminus.dsuloader.image.ImageInspection
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.zip.GZIPOutputStream

class MainActivity : Activity() {
    private val inspectionExecutor = Executors.newSingleThreadExecutor()
    private lateinit var imageName: TextView
    private lateinit var imageDetails: TextView
    private lateinit var commandCard: LinearLayout
    private lateinit var commandText: TextView
    private lateinit var copyButton: Button
    private lateinit var chooseButton: Button
    private lateinit var palette: Palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette(this)
        window.statusBarColor = palette.background
        window.navigationBarColor = palette.background
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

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
        brandRow.addView(label("ANDROID 17  ·  API 37", 10f, palette.accent, true).apply {
            gravity = Gravity.CENTER
            background = pill(palette.accentSoft, 18)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        })
        page.addView(brandRow)

        page.addView(label("Seu sistema.\nSeu próximo passo.", 32f, palette.ink, true).apply {
            setPadding(0, dp(34), 0, dp(10))
        })
        page.addView(label("Prepare uma imagem GSI para iniciar uma instalação DSU.", 15f, palette.muted).apply {
            setPadding(0, 0, 0, dp(24))
        })

        val statusCard = card()
        statusCard.addView(sectionLabel("IMAGEM SELECIONADA"))
        imageName = label("Nenhuma imagem escolhida", 18f, palette.ink, true).apply { setPadding(0, dp(12), 0, dp(6)) }
        statusCard.addView(imageName)
        imageDetails = label("Escolha um arquivo .img, .raw ou compactado em gzip.", 13f, palette.muted)
        statusCard.addView(imageDetails)
        page.addView(statusCard)

        chooseButton = Button(this).apply {
            text = "  Escolher imagem GSI  ›"
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(palette.accent, 16)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setOnClickListener { selectImage() }
        }
        page.addView(chooseButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)).apply {
            topMargin = dp(16)
            bottomMargin = dp(20)
        })

        val stepsCard = card()
        stepsCard.addView(sectionLabel("COMO FUNCIONA"))
        stepsCard.addView(stepRow("01", "Validar imagem", "Verificamos o formato e a partição system."))
        stepsCard.addView(stepRow("02", "Preparar para ADB", "A imagem fica pronta no armazenamento do app."))
        stepsCard.addView(stepRow("03", "Iniciar DSU", "Copie o comando e execute em um computador com ADB."))
        page.addView(stepsCard)

        commandCard = card().apply { visibility = View.GONE }
        commandCard.addView(sectionLabel("COMANDO DE INSTALAÇÃO · ADB"))
        commandText = label("", 12f, palette.ink).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(0, dp(12), 0, dp(12))
        }
        commandCard.addView(commandText)
        copyButton = Button(this).apply {
            text = "Copiar comando"
            isAllCaps = false
            setTextColor(palette.accent)
            background = rounded(palette.accentSoft, 12)
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Comando DSU ADB", commandText.text))
                Toast.makeText(this@MainActivity, "Comando copiado", Toast.LENGTH_SHORT).show()
            }
        }
        commandCard.addView(copyButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        page.addView(commandCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(18)
        })

        page.addView(label("Feito por Sane Hyuke", 12f, palette.muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, 0)
        })
        setContentView(scroll)
    }

    private fun selectImage() {
        commandCard.visibility = View.GONE
        chooseButton.isEnabled = false
        imageName.text = "Verificando imagem…"
        imageDetails.text = "Preparando arquivo para uso com ADB."
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/octet-stream"))
        }
        startActivityForResult(intent, REQUEST_SELECT_IMAGE)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_SELECT_IMAGE || resultCode != RESULT_OK) {
            chooseButton.isEnabled = true
            return
        }
        val uri = data?.data ?: return
        inspectionExecutor.execute {
            val inspection = GsiImageInspector(contentResolver).inspect(uri)
            val prepared = if (inspection is ImageInspection.Valid && inspection.image.container != GsiImage.Container.DSU_ARCHIVE) {
                runCatching { prepareForAdb(inspection.image) }.getOrNull()
            } else null
            runOnUiThread {
                chooseButton.isEnabled = true
                when (inspection) {
                    is ImageInspection.Invalid -> {
                        imageName.text = "Imagem não reconhecida"
                        imageDetails.text = "${inspection.reason}. Escolha outra imagem e tente novamente."
                    }
                    is ImageInspection.Valid -> {
                        imageName.text = inspection.image.displayName
                        imageDetails.text = when {
                            inspection.image.container == GsiImage.Container.DSU_ARCHIVE ->
                                "ZIP reconhecido · ${inspection.image.partitions.joinToString()}\nPreparação de ZIP ainda não disponível."
                            prepared == null -> "Não foi possível preparar a imagem para ADB."
                            else -> "${inspection.image.partitions.joinToString()} · ${inspection.image.container.name}\nImagem pronta para instalação via ADB."
                        }
                        if (prepared != null) {
                            val (file, rawSize) = prepared
                            commandText.text = "adb shell am start-activity -n com.android.dynsystem/com.android.dynsystem.VerificationActivity -a android.os.image.action.START_INSTALL -d file://${file.absolutePath} --el KEY_SYSTEM_SIZE $rawSize --el KEY_USERDATA_SIZE 8589934592"
                            commandCard.visibility = View.VISIBLE
                        }
                    }
                }
            }
        }
    }

    private fun prepareForAdb(image: GsiImage): Pair<File, Long> {
        val directory = getExternalFilesDir("dsu") ?: filesDir.resolve("dsu")
        directory.mkdirs()
        val destination = File(directory, "system.raw.gz")
        var rawSize = 0L
        contentResolver.openInputStream(image.source)?.buffered()?.use { input ->
            FileOutputStream(destination).buffered().use { output ->
                when (image.container) {
                    GsiImage.Container.GZIP_IMAGE -> {
                        input.copyTo(output)
                        rawSize = image.systemImageSizeBytes ?: error("Tamanho da imagem desconhecido")
                    }
                    GsiImage.Container.RAW_IMAGE -> GZIPOutputStream(output).use { gzip ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            rawSize += count
                            gzip.write(buffer, 0, count)
                        }
                    }
                    GsiImage.Container.DSU_ARCHIVE -> error("Arquivo ZIP não suportado nesta preparação")
                }
            }
        } ?: error("Não foi possível abrir a imagem")
        return destination to rawSize
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(palette.surface, 22)
        setPadding(dp(18), dp(18), dp(18), dp(18))
    }

    private fun sectionLabel(value: String) = label(value, 10f, palette.muted, true).apply { letterSpacing = .12f }

    private fun stepRow(number: String, title: String, detail: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(14), 0, 0)
        addView(label(number, 12f, palette.accent, true).apply {
            gravity = Gravity.CENTER
            background = pill(palette.accentSoft, 12)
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

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun pill(color: Int, radius: Int) = rounded(color, radius)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        inspectionExecutor.shutdownNow()
        super.onDestroy()
    }

    private inner class Palette(context: Context) {
        val background = Color.rgb(246, 248, 252)
        val surface = Color.WHITE
        val ink = Color.rgb(21, 31, 49)
        val muted = Color.rgb(107, 120, 140)
        val accent = Color.rgb(50, 91, 232)
        val accentSoft = Color.rgb(232, 238, 255)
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
    }
}
