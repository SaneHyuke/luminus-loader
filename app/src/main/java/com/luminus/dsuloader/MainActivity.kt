package com.luminus.dsuloader

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.luminus.dsuloader.image.GsiImageInspector
import com.luminus.dsuloader.image.ImageInspection
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var selectedImage: TextView
    private var selectedUri: Uri? = null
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

        selectedUri = data?.data ?: return
        val uri = selectedUri ?: return
        selectedImage.text = "Validando imagem…"
        inspectionExecutor.execute {
            val inspection = GsiImageInspector(contentResolver).inspect(uri)
            runOnUiThread {
                selectedImage.text = when (inspection) {
                    is ImageInspection.Valid -> buildString {
                        append(inspection.image.displayName)
                        append("\nPartições: ")
                        append(inspection.image.partitions.joinToString())
                        append("\nFormato: ")
                        append(inspection.image.container.name)
                    }
                    is ImageInspection.Invalid -> "Imagem não reconhecida: ${inspection.reason}"
                }
            }
        }
    }

    override fun onDestroy() {
        inspectionExecutor.shutdownNow()
        super.onDestroy()
    }

    private companion object {
        const val REQUEST_SELECT_IMAGE = 1001
    }
}
