package app.cajscanne.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import app.cajscanne.core.Facture
import app.cajscanne.core.InvoiceReader
import app.cajscanne.core.InvoiceType
import app.cajscanne.core.Keys
import app.cajscanne.core.OcrRows
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Traitement des pièces : copie des pages scannées ou importées, PDF de la pièce,
 * lecture OCR sur le téléphone (ML Kit, modèle intégré, sans connexion), puis
 * lecture des champs de la facture (InvoiceReader).
 */
object Processor {

    private const val TAG = "CajScanne"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ocrLock = Mutex()
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    private fun label(prefix: String) =
        prefix + " " + SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date())

    /**
     * Pages issues du scanner. [onePerPage] : chaque page est une facture distincte ;
     * sinon toutes les pages forment une seule facture (le PDF du scanner est repris).
     */
    fun importScan(
        context: Context,
        dossierId: String,
        type: InvoiceType,
        pages: List<Uri>,
        pdf: Uri?,
        onePerPage: Boolean,
    ) {
        val app = context.applicationContext
        scope.launch {
            val store = Store.get(app)
            val groups = if (onePerPage) pages.map { listOf(it) } else listOf(pages)
            groups.forEachIndexed { gi, group ->
                val id = store.newId()
                val dir = store.pieceDir(dossierId, id)
                try {
                    val files = group.mapIndexed { i, uri -> Pieces.copyImage(app, uri, File(dir, "page_${i + 1}.jpg")) }
                    val pdfFile = if (!onePerPage && pdf != null) {
                        Pieces.copy(app.contentResolver, pdf, File(dir, "piece.pdf"))
                    } else {
                        Pieces.pdfFromImages(files, File(dir, "piece.pdf"))
                    }
                    val name = label("Scan du") + if (groups.size > 1) " (${gi + 1}/${groups.size})" else ""
                    val f = Facture(
                        id = id, dossierId = dossierId, type = type, fichier = name,
                        pages = files.map { it.absolutePath }, pdf = pdfFile.absolutePath, reading = true,
                    )
                    store.saveFacture(f)
                    read(app, dossierId, id)
                } catch (e: Exception) {
                    Log.w(TAG, "Pièce non enregistrée", e)
                    dir.deleteRecursively()
                }
            }
        }
    }

    /** Fichiers choisis dans le téléphone : un PDF = une facture, une image = une facture. */
    fun importFiles(context: Context, dossierId: String, type: InvoiceType, uris: List<Uri>) {
        val app = context.applicationContext
        scope.launch {
            val store = Store.get(app)
            for (uri in uris) {
                val id = store.newId()
                val dir = store.pieceDir(dossierId, id)
                try {
                    val name = displayName(app, uri)
                    val mime = app.contentResolver.getType(uri).orEmpty()
                    val isPdf = mime == "application/pdf" || name.lowercase().endsWith(".pdf")
                    val pdfFile: File
                    val pages: List<File>
                    if (isPdf) {
                        pdfFile = Pieces.copy(app.contentResolver, uri, File(dir, "piece.pdf"))
                        pages = Pieces.renderPdf(pdfFile, dir)
                    } else {
                        pages = listOf(Pieces.copyImage(app, uri, File(dir, "page_1.jpg")))
                        pdfFile = Pieces.pdfFromImages(pages, File(dir, "piece.pdf"))
                    }
                    store.saveFacture(
                        Facture(
                            id = id, dossierId = dossierId, type = type, fichier = name,
                            pages = pages.map { it.absolutePath }, pdf = pdfFile.absolutePath, reading = true,
                        )
                    )
                    read(app, dossierId, id)
                } catch (e: Exception) {
                    Log.w(TAG, "Import impossible : $uri", e)
                    dir.deleteRecursively()
                }
            }
        }
    }

    /** Relance la lecture (bouton « Relire », ou pièces interrompues au démarrage). */
    fun reread(context: Context, dossierId: String, factureId: String) {
        val app = context.applicationContext
        val store = Store.get(app)
        store.facture(dossierId, factureId)?.let { store.saveFacture(it.copy(reading = true)) }
        scope.launch { read(app, dossierId, factureId) }
    }

    fun resumePending(context: Context) {
        val app = context.applicationContext
        scope.launch {
            Store.get(app).allFactures().filter { it.reading }.forEach { read(app, it.dossierId, it.id) }
        }
    }

    private suspend fun read(app: Context, dossierId: String, factureId: String) = ocrLock.withLock {
        val store = Store.get(app)
        val f = store.facture(dossierId, factureId) ?: return@withLock
        val dossier = store.dossier(dossierId) ?: return@withLock
        val texts = f.pages.mapIndexed { i, p ->
            val t = try {
                ocr(app, File(p))
            } catch (e: Exception) {
                Log.w(TAG, "OCR impossible page ${i + 1}", e)
                ""
            }
            if (f.pages.size > 1) "--- page ${i + 1} ---\n$t" else t
        }
        val text = texts.joinToString("\n")
        if (text.isBlank()) {
            store.saveFacture(
                f.copy(reading = false, ocrText = "", readNotes = listOf("aucun texte reconnu : saisissez les champs à la main"))
            )
            return@withLock
        }
        val r = InvoiceReader.read(text, dossier, f.type)
        val known = dossier.comptes[Keys.norm(r.tiers)]
        val compte = if (r.type == InvoiceType.ACHAT) known ?: r.compte else ""
        val current = store.facture(dossierId, factureId) ?: return@withLock
        store.saveFacture(
            current.copy(
                type = r.type, date = r.date, tiers = r.tiers, numero = r.numero, mf = r.mf,
                ht7 = r.ht7, ht13 = r.ht13, ht19 = r.ht19, tva7 = r.tva7, tva13 = r.tva13, tva19 = r.tva19,
                exonere = r.exonere, timbre = r.timbre, ttc = r.ttc, fodec = r.fodec,
                export = r.export, suspension = r.suspension,
                compte = compte, comptePropose = r.type == InvoiceType.ACHAT && known == null && compte.isNotEmpty(),
                ocrText = text, readNotes = r.notes, reading = false,
            )
        )
    }

    private suspend fun ocr(app: Context, file: File): String {
        val image = InputImage.fromFilePath(app, Uri.fromFile(file))
        val result = recognizer.process(image).await()
        val boxes = result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            line.boundingBox?.let { b -> OcrRows.Box(line.text, b.left, b.top, b.right, b.bottom) }
        }
        return OcrRows.build(boxes)
    }

    private fun displayName(app: Context, uri: Uri): String = try {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) {
        null
    } ?: uri.lastPathSegment ?: "Pièce importée"

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }
}
