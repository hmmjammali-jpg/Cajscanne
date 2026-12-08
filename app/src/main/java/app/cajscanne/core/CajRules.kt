package app.cajscanne.core

import java.math.BigDecimal
import java.time.LocalDate

/**
 * Calcul et contrôles d'une facture, identiques à compute() du script build.py
 * (skill factures-caj-compta) et donc au classeur « suivis saisie » :
 *   TVA = ARRONDI(HT × taux ; 3)        (ventes : HT × (1 + FODEC appliqué) × taux)
 *   FODEC ventes = ARRONDI((HT7+HT13+HT19) × taux FODEC appliqué ; 3)
 *   Timbre ventes = droit de timbre, sauf « sans timbre »
 *   TTC = somme des colonnes HT … Timbre
 */
object CajRules {

    enum class TvaMode { CALCULEE, LUE }

    data class Params(
        val annee: Int,
        val tva7: BigDecimal,
        val tva13: BigDecimal,
        val tva19: BigDecimal,
        val fodecApplique: BigDecimal,
        val timbre: BigDecimal,
        val tol: BigDecimal = BigDecimal("0.010"),
        val tvaMode: TvaMode = TvaMode.CALCULEE,
    ) {
        companion object {
            fun of(d: Dossier, annee: Int = d.exercice) = Params(
                annee = annee,
                tva7 = d.tva7, tva13 = d.tva13, tva19 = d.tva19,
                fodecApplique = if (d.soumisFodec) d.tauxFodec else BigDecimal.ZERO,
                timbre = Money.r3(d.droitTimbre),
            )
        }
    }

    /** Résultat calculé : les colonnes du fichier CAJ, le statut et les remarques. */
    data class Computed(
        val facture: Facture,
        val date: LocalDate?,
        val tiers: String,
        val mf: String,
        val numero: String,
        val compte: String,
        val ht7: BigDecimal, val ht13: BigDecimal, val ht19: BigDecimal,
        val tva7: BigDecimal, val tva13: BigDecimal, val tva19: BigDecimal,
        val fodec: BigDecimal,
        val exonere: BigDecimal, val export: BigDecimal, val suspension: BigDecimal,
        val timbre: BigDecimal,
        val ttc: BigDecimal,
        val ttcLu: BigDecimal?,
        val ecart: BigDecimal?,
        /** 0 OK, 1 à vérifier, 2 erreur. */
        val st: Int,
        val notes: List<String>,
    ) {
        val statut: String get() = STATUTS[st]
        val ht: BigDecimal get() = ht7 + ht13 + ht19
        val tva: BigDecimal get() = tva7 + tva13 + tva19

        fun value(field: String): Any? = when (field) {
            "date" -> date
            "tiers" -> tiers
            "numero" -> numero
            "compte" -> compte
            "ht7" -> ht7; "ht13" -> ht13; "ht19" -> ht19
            "tva7" -> tva7; "tva13" -> tva13; "tva19" -> tva19
            "fodec" -> fodec
            "exonere" -> exonere; "export" -> export; "suspension" -> suspension
            "timbre" -> timbre
            "ttc" -> ttc
            else -> null
        }
    }

    val STATUTS = listOf("OK", "À VÉRIFIER", "ERREUR")

    fun compute(f: Facture, p: Params, mapping: Map<String, String>): Computed {
        var st = 0
        val notes = mutableListOf<String>()
        fun flag(level: Int, msg: String) {
            st = maxOf(st, level)
            notes.add(msg)
        }

        val vente = f.type == InvoiceType.VENTE
        val date = Dates.parse(f.date)
        val tiers = f.tiers.trim()
        val mf = Keys.cleanMf(f.mf)
        val numero = f.numero.trim()
        val z = BigDecimal.ZERO
        val ht7 = r(f.ht7); val ht13 = r(f.ht13); val ht19 = r(f.ht19)
        val exonere = r(f.exonere); val export = r(f.export); val suspension = r(f.suspension)
        val fod = if (vente) p.fodecApplique else z

        fun tvaOf(rate: String, ht: BigDecimal, taux: BigDecimal, lue: BigDecimal?): BigDecimal {
            val calc = Money.r3(ht * (BigDecimal.ONE + fod) * taux)
            val l = lue?.let { Money.r3(it) }
            if (l != null && (l - calc).abs() > p.tol) {
                flag(1, "TVA $rate% lue ${Money.fmt(l)} / calculée ${Money.fmt(calc)}")
            }
            return if (p.tvaMode == TvaMode.LUE && l != null) l else calc
        }
        val tva7 = tvaOf("7", ht7, p.tva7, f.tva7)
        val tva13 = tvaOf("13", ht13, p.tva13, f.tva13)
        val tva19 = tvaOf("19", ht19, p.tva19, f.tva19)

        val fodec: BigDecimal
        val timbre: BigDecimal
        var compte = ""
        val ttc: BigDecimal
        if (vente) {
            fodec = Money.r3((ht7 + ht13 + ht19) * fod)
            val fl = f.fodec?.let { Money.r3(it) }
            if (fl != null && (fl - fodec).abs() > p.tol) {
                flag(1, "FODEC lu ${Money.fmt(fl)} / calculé ${Money.fmt(fodec)} (paramètre FODEC : ${if (fod.signum() != 0) "oui" else "non"})")
            }
            val tl = f.timbre?.let { Money.r3(it) }
            val sans = f.sansTimbre || (tl != null && tl.signum() == 0)
            timbre = if (sans || date == null) z else p.timbre
            if (tl != null && tl.signum() != 0 && tl.compareTo(p.timbre) != 0) {
                flag(1, "timbre lu ${Money.fmt(tl)} ≠ droit ${Money.fmt(p.timbre)}")
            }
            ttc = listOf(ht7, ht13, ht19, fodec, tva7, tva13, tva19, exonere, export, suspension, timbre)
                .fold(z) { a, b -> a + b }
        } else {
            fodec = z
            timbre = r(f.timbre)
            val fl = f.fodec?.let { Money.r3(it) }
            if (fl != null && fl.signum() != 0) notes.add("FODEC ${Money.fmt(fl)} inclus dans la base HT")
            var c = f.compte.trim()
            val known = mapping[Keys.norm(tiers)]
            if (!known.isNullOrEmpty()) {
                if (c.isNotEmpty() && c != known) notes.add("compte $c remplacé par $known (habituel pour ce fournisseur)")
                c = known
            } else if (c.isNotEmpty() && f.comptePropose) {
                flag(1, "compte $c proposé, à valider")
            } else if (c.isEmpty()) {
                flag(1, "compte de charge manquant")
            }
            compte = c
            ttc = listOf(ht7, ht13, ht19, tva7, tva13, tva19, exonere, timbre).fold(z) { a, b -> a + b }
        }
        val ttcLu = f.ttc?.let { Money.r3(it) }
        val ecart = ttcLu?.let { ttc - it }

        if (date == null) {
            flag(2, "date illisible : ligne non exportée")
        } else if (date.year != p.annee) {
            flag(1, "date hors exercice ${p.annee}")
        }
        if (tiers.isEmpty()) flag(2, "tiers manquant")
        if (numero.isEmpty()) flag(1, "n° de facture manquant")
        if (ttc.signum() == 0) flag(2, "aucun montant")
        if (ecart != null && ecart.abs() > p.tol) flag(2, "TTC lu ${Money.fmt(ttcLu)} ≠ calculé ${Money.fmt(ttc)}")
        if (mf.isNotEmpty() && !Keys.MF_RE.matches(mf)) flag(1, "MF « $mf » au format inattendu")
        if (ttc.signum() < 0) notes.add("avoir (montants négatifs)")
        if (f.note.isNotBlank()) notes.add(f.note.trim())

        return Computed(
            facture = f, date = date, tiers = tiers, mf = mf, numero = numero, compte = compte,
            ht7 = ht7, ht13 = ht13, ht19 = ht19, tva7 = tva7, tva13 = tva13, tva19 = tva19,
            fodec = fodec, exonere = exonere, export = export, suspension = suspension,
            timbre = timbre, ttc = ttc, ttcLu = ttcLu, ecart = ecart, st = st, notes = notes,
        )
    }

    /**
     * Calcule un lot et marque les doublons (même tiers et même n°) :
     * dans le lot, ou déjà exportés auparavant ([seen] : clé → origine).
     */
    fun computeBatch(
        factures: List<Facture>,
        p: Params,
        mapping: Map<String, String>,
        seen: Map<Pair<String, String>, String> = emptyMap(),
    ): List<Computed> {
        val batch = mutableMapOf<Pair<String, String>, String>()
        return factures.map { f ->
            var c = compute(f, p, mapping)
            if (c.tiers.isNotEmpty() && c.numero.isNotEmpty()) {
                val key = Keys.norm(c.tiers) to Keys.nnum(c.numero)
                val extra = when {
                    key in seen -> "doublon : déjà dans ${seen.getValue(key)}"
                    key in batch -> "doublon dans ce lot (${batch.getValue(key)})"
                    else -> null
                }
                if (extra != null) c = c.copy(st = 2, notes = c.notes + extra)
                batch.putIfAbsent(key, f.fichier)
            }
            c
        }
    }

    /** Lignes du fichier CAJ : datées, sans erreur (sauf [tout]), triées par date, tiers, n°. */
    fun exportable(rows: List<Computed>, tout: Boolean = false): List<Computed> =
        rows.filter { it.date != null && (tout || it.st < 2) }
            .sortedWith(compareBy<Computed>({ it.date }, { Keys.norm(it.tiers) }, { it.numero }))

    private fun r(v: BigDecimal?): BigDecimal = v?.let { Money.r3(it) } ?: BigDecimal.ZERO.setScale(3)
}
