package app.cajscanne.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream

/** Pièces : copie des pages, PDF à partir de photos, pages d'un PDF en images. */
object Pieces {

    /** Plus grand côté des pages enregistrées (lisible à l'écran et pour l'OCR). */
    private const val MAX_SIDE = 2400

    fun copy(resolver: ContentResolver, uri: Uri, dest: File): File {
        dest.parentFile?.mkdirs()
        resolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "fichier illisible" }
            FileOutputStream(dest).use { input.copyTo(it) }
        }
        return dest
    }

    /** Copie une photo en JPEG redressé (orientation EXIF) et réduit si besoin. */
    fun copyImage(context: Context, uri: Uri, dest: File): File {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val bmp = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("image illisible")
        val rotation = try {
            resolver.openInputStream(uri)?.use { s ->
                when (ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (e: Exception) {
            0f
        }
        val upright = if (rotation != 0f) {
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation) }, true)
        } else bmp
        saveJpeg(upright, dest)
        if (upright !== bmp) upright.recycle()
        bmp.recycle()
        return dest
    }

    /** Pages d'un PDF en JPEG (pour l'aperçu et la lecture). */
    fun renderPdf(pdf: File, outDir: File): List<File> {
        outDir.mkdirs()
        val pages = mutableListOf<File>()
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        val scale = MAX_SIDE.toFloat() / maxOf(page.width, page.height)
                        val w = (page.width * scale).toInt().coerceAtLeast(1)
                        val h = (page.height * scale).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val f = File(outDir, "page_${i + 1}.jpg")
                        saveJpeg(bmp, f)
                        bmp.recycle()
                        pages.add(f)
                    }
                }
            }
        }
        return pages
    }

    /** PDF à partir des pages JPEG (format de la page = format de l'image, 150 dpi). */
    fun pdfFromImages(images: List<File>, dest: File): File {
        val doc = PdfDocument()
        try {
            images.forEachIndexed { i, img ->
                val bmp = BitmapFactory.decodeFile(img.absolutePath) ?: return@forEachIndexed
                val k = 72f / 150f
                val w = (bmp.width * k).toInt().coerceAtLeast(1)
                val h = (bmp.height * k).toInt().coerceAtLeast(1)
                val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
                page.canvas.scale(k, k)
                page.canvas.drawBitmap(bmp, 0f, 0f, null)
                doc.finishPage(page)
                bmp.recycle()
            }
            dest.parentFile?.mkdirs()
            FileOutputStream(dest).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
        return dest
    }

    /** Miniature légère pour les listes et la fiche. */
    fun thumbnail(file: File, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun saveJpeg(bmp: Bitmap, dest: File) {
        dest.parentFile?.mkdirs()
        FileOutputStream(dest).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    }
}
