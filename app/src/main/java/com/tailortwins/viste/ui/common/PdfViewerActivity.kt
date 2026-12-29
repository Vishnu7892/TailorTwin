package com.tailortwins.viste.ui.common

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.databinding.ActivityPdfViewerBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PdfViewerActivity : BaseActivity() {

    private lateinit var binding: ActivityPdfViewerBinding
    private var pdfFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPdfViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val filePath = intent.getStringExtra(EXTRA_PDF_PATH).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "TailorTwin PDF"
        val publicPath = intent.getStringExtra(EXTRA_PUBLIC_PATH) ?: filePath

        binding.toolbar.title = title
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.tvSavedLocation.text = "Downloaded: $publicPath"

        val file = File(filePath)
        if (!file.exists()) {
            showToast("PDF file not found")
            finish()
            return
        }
        pdfFile = file

        binding.rvPdfPages.layoutManager = LinearLayoutManager(this)
        renderPdfPages(file)

        binding.btnSharePdf.setOnClickListener { sharePdf(file, title) }
        binding.btnOpenExternal.setOnClickListener { openExternally(file) }
    }

    private fun renderPdfPages(file: File) {
        showLoading("Rendering PDF…")
        lifecycleScope.launch {
            val pages = withContext(Dispatchers.IO) {
                val bitmaps = mutableListOf<Bitmap>()
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
                            renderer.openPage(i).use { page ->
                                val scale = 2
                                val bmp = Bitmap.createBitmap(
                                    page.width * scale,
                                    page.height * scale,
                                    Bitmap.Config.ARGB_8888
                                )
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bitmaps.add(bmp)
                            }
                        }
                    }
                }
                bitmaps
            }
            hideLoading()
            binding.rvPdfPages.adapter = PdfPageAdapter(pages)
        }
    }

    private fun sharePdf(file: File, title: String) {
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, "Share $title"))
    }

    private fun openExternally(file: File) {
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (viewIntent.resolveActivity(packageManager) != null) {
            startActivity(viewIntent)
        } else {
            showSnackbar("No external PDF app installed; use Share / Save PDF or view right here.")
        }
    }

    private class PdfPageAdapter(private val pages: List<Bitmap>) :
        RecyclerView.Adapter<PdfPageAdapter.PageHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val container = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, 28)
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val label = TextView(parent.context).apply {
                textSize = 12f
                setPadding(4, 0, 4, 8)
                setTextColor(Color.parseColor("#64748B"))
            }
            val image = ImageView(parent.context).apply {
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            container.addView(label)
            container.addView(image)
            return PageHolder(container, label, image)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            holder.label.text = "Page ${position + 1} of ${pages.size}"
            holder.image.setImageBitmap(pages[position])
        }

        override fun getItemCount(): Int = pages.size

        class PageHolder(
            val container: LinearLayout,
            val label: TextView,
            val image: ImageView
        ) : RecyclerView.ViewHolder(container)
    }

    companion object {
        private const val EXTRA_PDF_PATH = "extra_pdf_path"
        private const val EXTRA_PUBLIC_PATH = "extra_public_path"
        private const val EXTRA_TITLE = "extra_title"

        fun createIntent(
            context: Context,
            internalFile: File,
            publicDisplayPath: String,
            title: String
        ): Intent {
            return Intent(context, PdfViewerActivity::class.java).apply {
                putExtra(EXTRA_PDF_PATH, internalFile.absolutePath)
                putExtra(EXTRA_PUBLIC_PATH, publicDisplayPath)
                putExtra(EXTRA_TITLE, title)
            }
        }
    }
}
