package app.cajscanne.core

import java.io.OutputStream
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Fichiers produits pour CAJ COMPTA, identiques à build.py (skill factures-caj-compta) :
 *  - CAJ_Achats_<année>_<aaaammjj_hhmm>.xlsx / CAJ_Ventes_… : feuille « Export Achats » /
 *    « Export Ventes », ligne 1 = en-têtes (texte, gras), dates au format court (n° 14),
 *    montants « #,##0.000 », zéros laissés vides, colonne A vide comme dans le classeur ;
 *  - Controle_<Type>_<année>_<…>.xlsx : toutes les factures avec statut et remarques.
 */
object CajExport {

    private const val N3 = "#,##0.000"
    private const val DATEF = "mm-dd-yy"

    /** (en-tête exact, champ, format) — copie des feuilles Export du classeur. */
    data class Col(val header: String?, val field: String?, val fmt: String)

    data class Spec(val sheet: String, val prefix: String, val tiers: String, val cols: List<Col>)

    val ACHATS = Spec(
        "Export Achats", "CAJ_Achats", "Fournisseur", listOf(
            Col("Code fournisseur", null, "General"), Col("Date", "date", DATEF), Col("Fournisseur", "tiers", "General"),
            Col("N° Facture", "numero", "General"), Col("Compte charge", "compte", "@"),
            Col("HT 7%", "ht7", N3), Col("HT 13%", "ht13", N3), Col("HT 19%", "ht19", N3),
            Col("TVA 7%", "tva7", N3), Col("TVA 13%", "tva13", N3), Col("TVA 19%", "tva19", N3),
            Col("Exonéré", "exonere", N3), Col("Timbre", "timbre", N3), Col("TTC", "ttc", N3),
        ),
    )

    val VENTES = Spec(
        "Export Ventes", "CAJ_Ventes", "Client", listOf(
            Col(null, null, "General"), Col("Date", "date", DATEF), Col("Client", "tiers", "General"),
            Col("N° facture", "numero", "General"),
            Col("HT 7 %", "ht7", N3), Col("HT 13 %", "ht13", N3), Col("HT 19 %", "ht19", N3), Col("Fodec", "fodec", N3),
            Col("TVA 7 %", "tva7", N3), Col("TVA 13 %", "tva13", N3), Col("TVA 19 %", "tva19", N3),
            Col("Exonéré", "exonere", N3), Col("Export", "export", N3), Col("Suspension", "suspension", N3),
            Col("Timbre", "timbre", N3), Col("Total TTC", "ttc", N3),
        ),
    )

    fun spec(type: InvoiceType) = if (type == InvoiceType.ACHAT) ACHATS else VENTES

    fun cajFileName(type: InvoiceType, annee: Int, stamp: String) = "${spec(type).prefix}_${annee}_$stamp.xlsx"

    fun controlFileName(type: InvoiceType, annee: Int, stamp: String) =
        "Controle_${if (type == InvoiceType.ACHAT) "Achats" else "Ventes"}_${annee}_$stamp.xlsx"

    /** Fichier d'import CAJ COMPTA (lignes déjà filtrées et triées par CajRules.exportable). */
    fun writeCaj(rows: List<CajRules.Computed>, type: InvoiceType, out: OutputStream) {
        val sp = spec(type)
        val wb = XlsxWriter()
        val ws = wb.sheet(sp.sheet)
        val header = XlsxWriter.Style(bold = true, numFmt = "@")
        ws.add(sp.cols.map { c -> c.header?.let { XlsxWriter.Cell.Text(it, header) } ?: XlsxWriter.Cell.Blank(header) })
        for (o in rows) {
            ws.add(sp.cols.map { c ->
                val style = XlsxWriter.Style(numFmt = c.fmt)
                when (val v = c.field?.let { o.value(it) }) {
                    is BigDecimal -> if (v.signum() == 0) XlsxWriter.Cell.Blank(style) else XlsxWriter.Cell.Num(v, style)
                    is LocalDate -> XlsxWriter.Cell.Day(v, style)
                    is String -> if (v.isEmpty()) XlsxWriter.Cell.Blank(style) else XlsxWriter.Cell.Text(v, style)
                    else -> XlsxWriter.Cell.Blank(style)
                }
            })
        }
        autofit(ws)
        wb.write(out)
    }

    /** Fichier de contrôle : toutes les factures, statut, remarques, montants lus et calculés. */
    fun writeControl(
        all: List<CajRules.Computed>,
        kept: Set<String>,
        type: InvoiceType,
        p: CajRules.Params,
        stamp: String,
        out: OutputStream,
    ) {
        val sp = spec(type)
        val amounts = sp.cols.subList(if (type == InvoiceType.ACHAT) 5 else 4, sp.cols.size - 1)
        val head = listOf("Statut", "Remarques", "Fichier", "Date", sp.tiers, "MF", "N° facture") +
            (if (type == InvoiceType.ACHAT) listOf("Compte charge") else emptyList()) +
            amounts.map { it.header!! } + listOf("TTC calculé", "TTC lu", "Écart TTC", "Dans le fichier CAJ")
        val wb = XlsxWriter()
        val ws = wb.sheet("Contrôle")
        val hs = XlsxWriter.Style(bold = true, fontColor = "FFFFFF", fill = "1F4E5F", wrap = true, vCenter = true)
        ws.add(head.map { XlsxWriter.Cell.Text(it, hs) })
        val fills = mapOf(2 to "F8CBAD", 1 to "FFE699")
        val orange = "F4B183"
        for (o in all) {
            var fill = fills[o.st]
            if (o.date != null && o.date.year != p.annee) fill = orange
            fun st(fmt: String = "General") = XlsxWriter.Style(fill = fill, numFmt = fmt)
            fun text(v: String?) = if (v.isNullOrEmpty()) XlsxWriter.Cell.Blank(st()) else XlsxWriter.Cell.Text(v, st())
            fun num(v: BigDecimal?) = if (v == null || v.signum() == 0) XlsxWriter.Cell.Blank(st(N3)) else XlsxWriter.Cell.Num(v, st(N3))
            val line = mutableListOf<XlsxWriter.Cell>(
                text(o.statut), text(o.notes.joinToString(" ; ")), text(o.facture.fichier),
                o.date?.let { XlsxWriter.Cell.Day(it, st("dd/mm/yyyy")) } ?: XlsxWriter.Cell.Blank(st("dd/mm/yyyy")),
                text(o.tiers), text(o.mf), text(o.numero),
            )
            if (type == InvoiceType.ACHAT) line.add(text(o.compte))
            amounts.forEach { c -> line.add(num(o.value(c.field!!) as BigDecimal?)) }
            line.add(XlsxWriter.Cell.Num(o.ttc, st(N3)))
            line.add(o.ttcLu?.let { XlsxWriter.Cell.Num(it, st(N3)) } ?: XlsxWriter.Cell.Blank(st(N3)))
            line.add(o.ecart?.let { XlsxWriter.Cell.Num(it, st(N3)) } ?: XlsxWriter.Cell.Blank(st(N3)))
            line.add(text(if (o.facture.id in kept) "Oui" else "Non"))
            ws.add(line)
        }
        ws.freeze = "C2"
        ws.autoFilter = true
        autofit(ws)
        ws.widths[2] = 60.0

        val p2 = wb.sheet("Paramètres")
        val rates = listOf(p.tva7, p.tva13, p.tva19).joinToString(" / ") { it.stripTrailingZeros().toPlainString() }
        listOf(
            "Type" to (if (type == InvoiceType.ACHAT) "achats" else "ventes"),
            "Exercice" to p.annee.toString(),
            "TVA 7 / 13 / 19 %" to rates,
            "FODEC appliqué (ventes)" to p.fodecApplique.stripTrailingZeros().toPlainString(),
            "Droit de timbre (ventes)" to Money.r3(p.timbre).toPlainString(),
            "TVA utilisée" to (if (p.tvaMode == CajRules.TvaMode.CALCULEE) "calculée comme le classeur" else "lue sur la facture si présente"),
            "Tolérance" to p.tol.toPlainString(),
            "Lignes en erreur dans le fichier CAJ" to "non",
            "Références" to "dossier CajScanne",
            "Généré le" to stamp,
        ).forEach { (k, v) ->
            p2.add(listOf(XlsxWriter.Cell.Text(k), if (k == "Exercice") XlsxWriter.Cell.Num(BigDecimal(v)) else XlsxWriter.Cell.Text(v)))
        }
        p2.widths[1] = 34.0
        p2.widths[2] = 50.0
        wb.write(out)
    }

    /** Largeur des colonnes comme autofit() de build.py : max(8, min(60, texte + 2)). */
    private fun autofit(ws: XlsxWriter.Sheet) {
        val ncol = ws.rows.maxOfOrNull { it.size } ?: return
        for (j in 0 until ncol) {
            var w = 0
            for (row in ws.rows) {
                val len = when (val c = row.getOrNull(j)) {
                    is XlsxWriter.Cell.Text -> c.value.length
                    is XlsxWriter.Cell.Day -> 10
                    is XlsxWriter.Cell.Num -> pyThousands(c.value).length
                    else -> 0
                }
                w = maxOf(w, len)
            }
            ws.widths[j + 1] = maxOf(8, minOf(60, w + 2)).toDouble()
        }
    }

    /** f"{v:,.3f}" de Python. */
    private fun pyThousands(v: BigDecimal): String {
        val s = Money.r3(v.abs()).toPlainString()
        val (ent, dec) = s.split('.').let { it[0] to it.getOrElse(1) { "000" } }
        return (if (v.signum() < 0) "-" else "") + ent.reversed().chunked(3).joinToString(",").reversed() + "." + dec
    }

    data class Totals(val lignes: Int, val ht: BigDecimal, val tva: BigDecimal, val ttc: BigDecimal)

    fun totals(kept: List<CajRules.Computed>): Totals = Totals(
        lignes = kept.size,
        ht = kept.fold(BigDecimal.ZERO) { a, o -> a + o.ht },
        tva = kept.fold(BigDecimal.ZERO) { a, o -> a + o.tva },
        ttc = kept.fold(BigDecimal.ZERO) { a, o -> a + o.ttc },
    )
}
