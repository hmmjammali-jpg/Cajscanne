package app.cajscanne.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import app.cajscanne.core.CajExport
import app.cajscanne.core.CajRules
import app.cajscanne.core.Dates
import app.cajscanne.core.Dossier
import app.cajscanne.core.Facture
import app.cajscanne.core.InvoiceType
import app.cajscanne.core.Keys
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/** Préparation et écriture des fichiers pour CAJ COMPTA. */
object Exporter {

    data class Plan(
        val dossier: Dossier,
        val type: InvoiceType,
        val params: CajRules.Params,
        val rows: List<CajRules.Computed>,
        val kept: List<CajRules.Computed>,
    ) {
        val totals get() = CajExport.totals(kept)
        val ok get() = rows.count { it.st == 0 }
        val aVerifier get() = rows.count { it.st == 1 }
        val erreurs get() = rows.count { it.st == 2 }
    }

    /**
     * Factures à exporter : type, mois (null = tout l'exercice), seulement celles pas
     * encore exportées. Les factures déjà exportées servent à détecter les doublons.
     */
    fun plan(store: Store, dossier: Dossier, type: InvoiceType, month: Int?, onlyNew: Boolean): Plan {
        val all = store.factures(dossier.id).filter { it.type == type && !it.reading }
        val selection = all.filter { f ->
            (!onlyNew || f.exportedAt == null) &&
                (month == null || Dates.parse(f.date)?.let { it.monthValue == month && it.year == dossier.exercice } == true)
        }
        val ids = selection.map { it.id }.toSet()
        val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE)
        val seen = all.filter { it.exportedAt != null && it.id !in ids && it.tiers.isNotBlank() && it.numero.isNotBlank() }
            .associate { (Keys.norm(it.tiers) to Keys.nnum(it.numero)) to "l'export du ${fmt.format(Date(it.exportedAt!!))}" }
        val p = CajRules.Params.of(dossier)
        val rows = CajRules.computeBatch(selection.sortedBy { it.createdAt }, p, dossier.comptes, seen)
        return Plan(dossier, type, p, rows, CajRules.exportable(rows))
    }

    data class Output(val dir: File, val files: List<File>, val caj: File?, val control: File)

    /** Écrit le fichier CAJ, le contrôle et (option) les pièces PDF dans le cache de partage. */
    fun write(context: Context, plan: Plan, withPieces: Boolean): Output {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))
        val dir = File(context.cacheDir, "exports/$stamp").apply { deleteRecursively(); mkdirs() }
        val annee = plan.params.annee
        val caj = if (plan.kept.isNotEmpty()) {
            File(dir, CajExport.cajFileName(plan.type, annee, stamp)).also { f ->
                f.outputStream().use { CajExport.writeCaj(plan.kept, plan.type, it) }
            }
        } else null
        val control = File(dir, CajExport.controlFileName(plan.type, annee, stamp)).also { f ->
            f.outputStream().use {
                CajExport.writeControl(plan.rows, plan.kept.map { k -> k.facture.id }.toSet(), plan.type, plan.params, stamp, it)
            }
        }
        val files = mutableListOf<File>()
        caj?.let { files.add(it) }
        files.add(control)
        if (withPieces) {
            val used = mutableSetOf<String>()
            for (c in plan.kept) {
                val src = c.facture.pdf?.let { File(it) }?.takeIf { it.exists() } ?: continue
                val base = pieceName(c).removeSuffix(".pdf")
                var name = "$base.pdf"
                var i = 2
                while (!used.add(name)) {
                    name = "${base}_$i.pdf"
                    i++
                }
                files.add(src.copyTo(File(dir, name), overwrite = true))
            }
        }
        return Output(dir, files, caj, control)
    }

    /** « 2026-03-15_ALPHA_FA-2026-0042.pdf » */
    fun pieceName(c: CajRules.Computed): String {
        val date = c.date?.toString() ?: "sans-date"
        val tiers = Keys.norm(c.tiers).replace(' ', '-').take(30).ifEmpty { "TIERS" }
        val num = c.numero.replace(Regex("[^A-Za-z0-9-]+"), "-").trim('-').take(25)
        return listOf(date, tiers, num).filter { it.isNotEmpty() }.joinToString("_") + ".pdf"
    }

    /** Marque comme exportées les factures écrites dans le fichier CAJ. */
    fun markExported(store: Store, plan: Plan) {
        val now = System.currentTimeMillis()
        val ids = plan.kept.map { it.facture.id }.toSet()
        val updated: List<Facture> = store.factures(plan.dossier.id).filter { it.id in ids }.map { it.copy(exportedAt = now) }
        store.saveFactures(plan.dossier.id, updated)
    }

    /** Copie dans Téléchargements/CajScanne/<dossier> (Android 10 et plus). Renvoie le dossier. */
    fun saveToDownloads(context: Context, out: Output, dossier: Dossier): String? {
        if (Build.VERSION.SDK_INT < 29) return null
        val folder = Environment.DIRECTORY_DOWNLOADS + "/CajScanne/" +
            dossier.raison.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "Dossier" }
        val resolver = context.contentResolver
        for (f in out.files) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime(f))
                put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: continue
            resolver.openOutputStream(uri)?.use { o -> f.inputStream().use { it.copyTo(o) } }
        }
        return folder
    }

    fun mime(f: File): String = when (f.extension.lowercase()) {
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "pdf" -> "application/pdf"
        else -> "application/octet-stream"
    }
}
