import app.cajscanne.core.CajExport
import app.cajscanne.core.CajRules
import app.cajscanne.core.Dossier
import app.cajscanne.core.Facture
import app.cajscanne.core.InvoiceReader
import app.cajscanne.core.InvoiceType
import app.cajscanne.core.Keys
import app.cajscanne.core.Money
import java.io.File
import java.math.BigDecimal
import kotlin.system.exitProcess

private var failures = 0

private fun check(name: String, ok: Boolean, detail: String = "") {
    println((if (ok) "OK   " else "FAIL ") + name + if (!ok && detail.isNotEmpty()) " -> $detail" else "")
    if (!ok) failures++
}

private fun d(s: String?) = s?.let { BigDecimal(it) }

private fun fa(
    id: String, type: InvoiceType, date: String, tiers: String, numero: String, mf: String = "",
    ht7: String? = null, ht13: String? = null, ht19: String? = null,
    tva7: String? = null, tva13: String? = null, tva19: String? = null,
    exonere: String? = null, timbre: String? = null, ttc: String? = null, fodec: String? = null,
    compte: String = "", propose: Boolean = false, export: String? = null, suspension: String? = null,
    sansTimbre: Boolean = false, note: String = "",
) = Facture(
    id = id, dossierId = "D", type = type, fichier = "scan_$id.pdf", date = date, tiers = tiers, numero = numero, mf = mf,
    ht7 = d(ht7), ht13 = d(ht13), ht19 = d(ht19), tva7 = d(tva7), tva13 = d(tva13), tva19 = d(tva19),
    exonere = d(exonere), timbre = d(timbre), ttc = d(ttc), fodec = d(fodec), compte = compte, comptePropose = propose,
    export = d(export), suspension = d(suspension), sansTimbre = sansTimbre, note = note,
)

private fun json(list: List<Facture>): String = list.joinToString(",\n", "[\n", "\n]") { f ->
    fun s(v: String) = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    fun n(v: BigDecimal?) = v?.toPlainString() ?: "null"
    listOf(
        "\"fichier\": ${s(f.fichier)}", "\"date\": ${s(f.date)}", "\"tiers\": ${s(f.tiers)}", "\"numero\": ${s(f.numero)}",
        "\"mf\": ${s(f.mf)}", "\"ht7\": ${n(f.ht7)}", "\"ht13\": ${n(f.ht13)}", "\"ht19\": ${n(f.ht19)}",
        "\"tva7\": ${n(f.tva7)}", "\"tva13\": ${n(f.tva13)}", "\"tva19\": ${n(f.tva19)}", "\"exonere\": ${n(f.exonere)}",
        "\"timbre\": ${n(f.timbre)}", "\"ttc\": ${n(f.ttc)}", "\"fodec\": ${n(f.fodec)}", "\"compte\": ${s(f.compte)}",
        "\"compte_propose\": ${f.comptePropose}", "\"export\": ${n(f.export)}", "\"suspension\": ${n(f.suspension)}",
        "\"sans_timbre\": ${f.sansTimbre}", "\"note\": ${s(f.note)}",
    ).joinToString(", ", "{", "}")
}

fun main(args: Array<String>) {
    val out = File(args.getOrElse(0) { "/tmp/cajtest" }).apply { mkdirs() }
    val A = InvoiceType.ACHAT
    val V = InvoiceType.VENTE

    // ------------------------------------------------------------ basics
    check("parse 1 234,567", Money.parse("1 234,567") == BigDecimal("1234.567"))
    check("parse 1.234,567", Money.parse("1.234,567") == BigDecimal("1234.567"))
    check("parse 1,234.567", Money.parse("1,234.567") == BigDecimal("1234.567"))
    check("fmt", Money.fmt(BigDecimal("-1234.5")) == "-1 234,500", Money.fmt(BigDecimal("-1234.5")))
    check("norm", Keys.norm("Sté Alpha SARL") == Keys.norm("ALPHA"), Keys.norm("Sté Alpha SARL"))
    check("nnum", Keys.nnum("FA-2026-0042") == Keys.nnum("fa/2026/042"))

    // ------------------------------------------------------------ export vs build.py
    val achats = listOf(
        fa("a1", A, "15/03/2026", "STE ALPHA SARL", "FA-2026-0042", "1234567A/B/M/000", ht19 = "1000", tva19 = "190", timbre = "1", ttc = "1191", compte = "607", propose = true),
        fa("a2", A, "02/04/2026", "Société Électro Sahel", "E-118", ht7 = "200", ht19 = "500", tva7 = "14", tva19 = "95", timbre = "1", ttc = "810", compte = "606"),
        fa("a3", A, "05/04/2026", "BETA TRADING", "B 77", ht19 = "100", tva19 = "19", ttc = "125", compte = "607"),
        fa("a4", A, "16/03/2026", "Alpha", "FA 2026 42", ht19 = "50", tva19 = "9.5", ttc = "59.5", compte = "607"),
        fa("a5", A, "28/12/2025", "GAMMA", "G-9", ht13 = "300", tva13 = "39", ttc = "339", compte = "615"),
        fa("a6", A, "10/05/2026", "DELTA", "AV-3", ht19 = "-100", tva19 = "-19", ttc = "-119", compte = "607", note = "avoir"),
        fa("a7", A, "11/05/2026", "SOTUFODEC", "F-1", ht19 = "1010", tva19 = "191.9", fodec = "10", timbre = "1", ttc = "1202.9", compte = "601"),
        fa("a8", A, "", "SANS DATE", "X-1", ht19 = "10", tva19 = "1.9", ttc = "11.9", compte = "607"),
        fa("a9", A, "12/05/2026", "OMEGA", "", "12345", exonere = "250", ttc = "250"),
        fa("a10", A, "13/05/2026", "STEG", "2026-55", ht19 = "84.034", tva19 = "15.966", timbre = "1", ttc = "101", compte = "606", propose = true),
    )
    val ventes = listOf(
        fa("v1", V, "03/02/2026", "CLIENT UN", "V-001", "7654321B/A/M/000", ht19 = "1000", fodec = "10", tva19 = "191.9", ttc = "1202.9"),
        fa("v2", V, "04/02/2026", "CLIENT EXPORT", "V-002", export = "500", sansTimbre = true, ttc = "500"),
        fa("v3", V, "05/02/2026", "CLIENT TROIS", "V-003", ht7 = "100", suspension = "300", timbre = "0.6"),
        fa("v4", V, "06/02/2026", "CLIENT QUATRE", "V-004", ht13 = "200", tva13 = "26", ttc = "229"),
    )
    File(out, "achats.json").writeText(json(achats))
    File(out, "ventes.json").writeText(json(ventes))

    val dA = Dossier("D", "MA SOCIETE", "1111111A/A/M/000", 2026, soumisFodec = false)
    val dV = dA.copy(soumisFodec = true)
    for ((type, list, dossier) in listOf(Triple(A, achats, dA), Triple(V, ventes, dV))) {
        val p = CajRules.Params.of(dossier)
        val rows = CajRules.computeBatch(list, p, emptyMap())
        val kept = CajRules.exportable(rows)
        val tag = if (type == A) "achats" else "ventes"
        File(out, "kt_caj_$tag.xlsx").outputStream().use { CajExport.writeCaj(kept, type, it) }
        File(out, "kt_ctrl_$tag.xlsx").outputStream().use {
            CajExport.writeControl(rows, kept.map { k -> k.facture.id }.toSet(), type, p, "20260101_0000", it)
        }
        val t = CajExport.totals(kept)
        println("$tag : ${t.lignes} lignes, HT ${Money.fmt(t.ht)}, TVA ${Money.fmt(t.tva)}, TTC ${Money.fmt(t.ttc)}")
        rows.forEach { r -> if (r.st > 0 || r.notes.isNotEmpty()) println("  ${r.facture.id} ${r.statut} — ${r.notes.joinToString(" ; ")}") }
    }

    // ------------------------------------------------------------ lecture OCR
    val achatText = """
        STE ALPHA DISTRIBUTION SARL
        Route de Sfax km 4 - 3000 Sfax
        Tél : 74 123 456   Fax : 74 123 457
        MF : 1234567A/B/M/000   RC : B123456
        FACTURE N° : FA-2026/0042
        Date : 15/03/2026        Échéance : 15/04/2026
        Client : MA SOCIETE
        MF client : 1111111 A A M 000
        Désignation   Qté   P.U   Total HT
        Ciment 50kg   20   12,500   250,000
        Fer 12   10   75,000   750,000
        Total HT   1 000,000
        Base TVA 19%   1 000,000   TVA 19%   190,000
        Timbre fiscal   1,000
        Net à payer   1 191,000
    """.trimIndent()
    val r1 = InvoiceReader.read(achatText, dA, A)
    check("achat type", r1.type == A, r1.type.toString())
    check("achat date", r1.date == "15/03/2026", r1.date)
    check("achat tiers", r1.tiers == "STE ALPHA DISTRIBUTION SARL", r1.tiers)
    check("achat numero", r1.numero == "FA-2026/0042", r1.numero)
    check("achat mf", r1.mf == "1234567A/B/M/000", r1.mf)
    check("achat ht19", r1.ht19 == BigDecimal("1000.000"), r1.ht19.toString())
    check("achat tva19", r1.tva19 == BigDecimal("190.000"), r1.tva19.toString())
    check("achat timbre", r1.timbre == BigDecimal("1.000"), r1.timbre.toString())
    check("achat ttc", r1.ttc == BigDecimal("1191.000"), r1.ttc.toString())
    check("achat compte", r1.compte == "607", r1.compte)

    val steg = """
        STEG
        Société Tunisienne de l'Electricité et du Gaz
        Facture N° 2026 0315 8841
        Date facture 02/04/2026
        Montant HT   84,034
        TVA   15,966
        Timbre   1,000
        Total TTC   101,000
    """.trimIndent()
    val r2 = InvoiceReader.read(steg, dA, A)
    check("steg tiers", r2.tiers == "STEG", r2.tiers)
    check("steg ht19 par rapport", r2.ht19 == BigDecimal("84.034"), "${r2.ht19} ${r2.notes}")
    check("steg compte 606", r2.compte == "606", r2.compte)
    check("steg ttc", r2.ttc == BigDecimal("101.000"), r2.ttc.toString())

    val vente = """
        MA SOCIETE SARL
        MF : 1111111A/A/M/000
        Facture N° V-2026-015 du 03/02/2026
        Client : SOCIETE BETA
        MF : 7654321B/A/M/000
        Total HT 1.000,000
        FODEC 1% 10,000
        TVA 19% 191,900
        Timbre 1,000
        Net à payer 1.202,900
    """.trimIndent()
    val r3 = InvoiceReader.read(vente, dV, A)
    check("vente type déduit", r3.type == V, "${r3.type} ${r3.notes}")
    check("vente client", r3.tiers == "SOCIETE BETA", r3.tiers)
    check("vente mf client", r3.mf == "7654321B/A/M/000", r3.mf)
    check("vente numero", r3.numero == "V-2026-015", r3.numero)
    check("vente ht19 hors fodec", r3.ht19 == BigDecimal("1000.000"), "${r3.ht19} ${r3.notes}")
    check("vente fodec lu", r3.fodec == BigDecimal("10.000"), r3.fodec.toString())
    check("vente ttc", r3.ttc == BigDecimal("1202.900"), r3.ttc.toString())

    val fodecAchat = """
        SOTUFER SA
        MF 7777777B/A/M/000
        FACTURE 8812
        Date: 11/05/2026
        Total HT 1 000,000
        FODEC 10,000
        TVA 19% 191,900
        Timbre 1,000
        Total TTC 1 202,900
    """.trimIndent()
    val r4 = InvoiceReader.read(fodecAchat, dA, A)
    check("fodec achat base", r4.ht19 == BigDecimal("1010.000"), "${r4.ht19} ${r4.notes}")
    check("fodec achat numero", r4.numero == "8812", r4.numero)

    if (failures > 0) {
        println("$failures échec(s)")
        exitProcess(1)
    }
    println("Tous les tests Kotlin passent.")
}
