package app.cajscanne.core

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Lecture d'une facture tunisienne à partir du texte OCR (une ligne par rangée visuelle).
 * Reprend les repères de extract.py (MF, dates, n°, totaux, TVA, FODEC, timbre) et en
 * déduit les champs de factures.json. Le résultat est une proposition : l'utilisateur
 * la vérifie dans la fiche, où les contrôles de CajRules s'affichent.
 */
object InvoiceReader {

    data class Result(
        val type: InvoiceType,
        val date: String,
        val tiers: String,
        val numero: String,
        val mf: String,
        val ht7: BigDecimal?, val ht13: BigDecimal?, val ht19: BigDecimal?,
        val tva7: BigDecimal?, val tva13: BigDecimal?, val tva19: BigDecimal?,
        val exonere: BigDecimal?,
        val timbre: BigDecimal?,
        val ttc: BigDecimal?,
        val fodec: BigDecimal?,
        val export: BigDecimal?,
        val suspension: BigDecimal?,
        val compte: String,
        val notes: List<String>,
    )

    // --- Repères (extract.py) ---
    val MF = Regex("\\b(\\d{6,7})\\s*([A-Z])\\s*[/\\-. ]?\\s*([ABDNP])\\s*[/\\-. ]?\\s*([CMNPE])\\s*[/\\-. ]?\\s*(\\d{3})\\b")
    private val DATE = Regex("\\b(\\d{1,2})\\s*[/\\-.]\\s*(\\d{1,2})\\s*[/\\-.]\\s*(\\d{2,4})\\b")
    private val NUM = Regex(
        "(?:facture|avoir|fact\\.?)\\s*(?:n[°o.]*|num[ée]ro)?\\s*[:#]?\\s*([A-Z0-9][A-Z0-9/\\-_.]{0,24}(?: \\d[A-Z0-9/\\-_.]{0,20})?)",
        RegexOption.IGNORE_CASE,
    )
    private val NUM_LABEL = Regex("\\bn[°o]\\s*(?:de\\s*)?(?:facture|fact\\.?|pi[eè]ce)?\\s*[:#]\\s*([A-Z0-9][A-Z0-9/\\-_.]{0,24})", RegexOption.IGNORE_CASE)

    /** Montant avec décimales : « 1 234,567 », « 1.234,567 », « 1234.567 », « 12,5 ». */
    private val AMOUNT = Regex(
        "(?<![\\d.,])-?(?:\\d{1,3}(?:[ \\u00a0\\u202f.]\\d{3})+|\\d+)[.,]\\d{1,3}(?![\\d])"
    )
    private val PERCENT = Regex("\\b\\d{1,2}(?:[.,]\\d{1,2})?\\s*%")
    private val RATE = Regex("(?<![\\d.,])(7|13|19)(?:[.,]0{1,3})?\\s*%")

    private val K_TTC = Regex("net\\s*[àa]\\s*pay|total\\s*[àa]\\s*pay|t\\.?\\s?t\\.?\\s?c\\b|toutes\\s*taxes", RegexOption.IGNORE_CASE)
    private val K_NET = Regex("net\\s*[àa]\\s*pay|total\\s*[àa]\\s*pay", RegexOption.IGNORE_CASE)
    private val K_HT = Regex("(total|montant|net)\\s*(net\\s*)?h\\.?\\s?t\\b|hors\\s*tax|\\bh\\.?\\s?t\\.?\\s*net", RegexOption.IGNORE_CASE)
    private val K_HT_NET = Regex("net\\s*h\\.?\\s?t|h\\.?\\s?t\\.?\\s*net|apr[eè]s\\s*remise", RegexOption.IGNORE_CASE)
    private val K_TVA = Regex("t\\.?\\s?v\\.?\\s?a", RegexOption.IGNORE_CASE)
    private val K_TVA_TOTAL = Regex("(total|montant)\\s*(de\\s*la\\s*)?t\\.?\\s?v\\.?\\s?a", RegexOption.IGNORE_CASE)
    private val K_BASE = Regex("\\bbase|assiette|h\\.?\\s?t\\b", RegexOption.IGNORE_CASE)
    private val K_FODEC = Regex("fodec|f\\.o\\.d\\.e\\.c", RegexOption.IGNORE_CASE)
    private val K_TIMBRE = Regex("timbre", RegexOption.IGNORE_CASE)
    private val K_EXO = Regex("exon[ée]r|non\\s*soumis|non\\s*assujet", RegexOption.IGNORE_CASE)
    private val K_SUSP = Regex("suspens", RegexOption.IGNORE_CASE)
    private val K_EXPORT = Regex("\\bexport", RegexOption.IGNORE_CASE)
    private val K_DATE = Regex("\\bdate\\b", RegexOption.IGNORE_CASE)
    private val K_ECHEANCE = Regex("[ée]ch[ée]ance|livraison|\\bbl\\b|bon\\s*de|r[èe]glement|paiement", RegexOption.IGNORE_CASE)
    private val K_CLIENT = Regex("\\b(client|doit|factur[ée]\\s*[àa]|destinataire|adress[ée]\\s*[àa])\\b", RegexOption.IGNORE_CASE)
    private val K_NOT_NAME = Regex(
        "factur|\\bavoir\\b|\\bdate\\b|\\bt[ée]l\\b|t[ée]l[ée]phone|\\bfax\\b|\\bgsm\\b|mobile|e-?mail|@|www\\.|http|matricule|" +
            "\\bm\\.?\\s?f\\b|code\\s*tva|\\br\\.?\\s?c\\b|registre|adresse|\\brue\\b|avenue|\\bav\\.|\\bbp\\b|b\\.p\\.|\\broute\\b|" +
            "\\bpage\\b|\\bclient\\b|\\bn[°o]|capital|\\brib\\b|\\biban\\b|\\bbanque\\b|\\btotal\\b|\\bht\\b|\\btva\\b|t\\.v\\.a|\\bttc\\b|" +
            "quantit|\\bqt[ée]\\b|d[ée]signation|r[ée]f[ée]rence|\\bcode\\b|\\d{4,}",
        RegexOption.IGNORE_CASE,
    )
    private val K_LEGAL = Regex("\\b(ST[ÉE]|SOCI[ÉE]T[ÉE]|S\\.?A\\.?R\\.?L|SUARL|S\\.?A\\.?|SAS|ETS|[ÉE]TABLISSEMENTS?|CIE|GROUPE)\\b", RegexOption.IGNORE_CASE)

    fun read(
        rawText: String,
        dossier: Dossier,
        hint: InvoiceType,
    ): Result {
        val lines = rawText.lines().map { it.replace(Regex("[ \\t\\u00a0]{3,}"), "   ").trim() }.filter { it.isNotEmpty() }
        val notes = mutableListOf<String>()
        val upper = rawText.uppercase()

        // --- Matricules fiscaux ---
        val ownMf = Keys.mfKey(dossier.mf)
        val mfs = MF.findAll(upper).map { m ->
            val (a, b, c, d, e) = m.destructured
            "$a$b/$c/$d/$e" to m.range.first
        }.distinctBy { Keys.mfKey(it.first) }.toList()
        val ownAt = mfs.firstOrNull { ownMf.isNotEmpty() && Keys.mfKey(it.first) == ownMf }
        val others = mfs.filter { ownMf.isEmpty() || Keys.mfKey(it.first) != ownMf }

        // --- Achat ou vente : le MF (ou le nom) du dossier en en-tête = facture émise ---
        val headerEnd = rawText.length * 35 / 100
        val ownName = Keys.norm(dossier.raison)
        val ownInHeader = (ownAt != null && ownAt.second <= headerEnd) ||
            (ownName.length >= 4 && lines.take(6).any { Keys.norm(it).contains(ownName) })
        val type = when {
            ownInHeader -> InvoiceType.VENTE
            ownAt != null -> InvoiceType.ACHAT
            else -> hint
        }
        if (type != hint) notes.add("type déduit : ${type.label.lowercase()} (MF ou nom du dossier ${if (type == InvoiceType.VENTE) "en en-tête" else "côté client"})")
        val mf = others.firstOrNull()?.first.orEmpty()

        // --- Date : ligne « date » (hors échéance), sinon première date ---
        val date = findDate(lines)

        // --- N° de facture ---
        val numero = findNumero(rawText)

        // --- Tiers ---
        val tiers = if (type == InvoiceType.ACHAT) findIssuer(lines, dossier) else findClient(lines, dossier)

        // --- Montants ---
        val am = readAmounts(lines, type, dossier, notes)

        val compte = if (type == InvoiceType.ACHAT) ChargeAccounts.propose(tiers, rawText) else ""
        return Result(
            type = type, date = date, tiers = tiers, numero = numero, mf = mf,
            ht7 = am.ht[7], ht13 = am.ht[13], ht19 = am.ht[19],
            tva7 = am.tva[7], tva13 = am.tva[13], tva19 = am.tva[19],
            exonere = am.exonere, timbre = am.timbre, ttc = am.ttc, fodec = am.fodec,
            export = am.export, suspension = am.suspension,
            compte = compte, notes = notes,
        )
    }

    /**
     * Date de facture : la date qui suit le mot « date » (sans « échéance » ou « livraison »
     * entre les deux), sinon la date qui suit « facture … du », sinon la première date
     * d'une ligne sans échéance.
     */
    fun findDate(lines: List<String>): String {
        fun dateAt(m: MatchResult) = m.destructured.let { (d, mo, y) ->
            Dates.parse("$d/$mo/${if (y.length == 4) y else "20$y"}")?.takeIf { it.year in 2000..2099 }
        }
        fun firstDateAfter(line: String, from: Int): String? {
            for (m in DATE.findAll(line, from)) {
                val between = line.substring(from, m.range.first)
                if (K_ECHEANCE.containsMatchIn(between)) return null
                dateAt(m)?.let { return Dates.fmt(it) }
            }
            return null
        }
        for (l in lines) {
            val k = K_DATE.find(l) ?: continue
            val before = l.substring(0, k.range.first)
            if (K_ECHEANCE.containsMatchIn(before.takeLast(20))) continue
            firstDateAfter(l, k.range.last + 1)?.let { return it }
        }
        for (l in lines) {
            val k = Regex("factur\\w*.*?\\bdu\\b", RegexOption.IGNORE_CASE).find(l) ?: continue
            firstDateAfter(l, k.range.last + 1)?.let { return it }
        }
        for (l in lines) {
            if (K_ECHEANCE.containsMatchIn(l)) continue
            DATE.findAll(l).firstNotNullOfOrNull { dateAt(it) }?.let { return Dates.fmt(it) }
        }
        return ""
    }

    fun findNumero(text: String): String {
        val cands = NUM.findAll(text).map { it.groupValues[1].trim().trimEnd('.', '-', '/') } +
            NUM_LABEL.findAll(text).map { it.groupValues[1].trim().trimEnd('.', '-', '/') }
        return cands.firstOrNull { c -> c.any { it.isDigit() } && !Regex("^\\d{1,2}[/.\\-]\\d{1,2}[/.\\-]\\d{2,4}$").matches(c) }
            .orEmpty()
    }

    private fun nameScore(line: String): Int {
        val letters = line.count { it.isLetter() }
        if (letters < 3) return -1
        if (K_NOT_NAME.containsMatchIn(line)) return -1
        var score = 1
        if (K_LEGAL.containsMatchIn(line)) score += 3
        if (line == line.uppercase()) score += 1
        return score
    }

    private fun cleanName(s: String): String =
        s.replace(Regex("^[\\W_]+|[\\W_]+$"), "").replace(Regex("\\s{2,}"), " ").trim().take(60)

    /** Fournisseur = émetteur : nom en tête de page (forme juridique favorisée). */
    fun findIssuer(lines: List<String>, dossier: Dossier): String {
        val own = Keys.norm(dossier.raison)
        val head = lines.take(10).map { it.split("   ").first() }
        val best = head.withIndex()
            .filter { (_, l) -> own.isEmpty() || !Keys.norm(l).contains(own) }
            .map { (i, l) -> Triple(i, l, nameScore(l)) }
            .filter { it.third > 0 }
            .maxWithOrNull(compareBy<Triple<Int, String, Int>> { it.third }.thenByDescending { it.first })
        return best?.second?.let(::cleanName).orEmpty()
    }

    /** Client = nom suivant « Client : », « Doit », « Facturé à ». */
    fun findClient(lines: List<String>, dossier: Dossier): String {
        val own = Keys.norm(dossier.raison)
        for ((i, l) in lines.withIndex()) {
            val m = K_CLIENT.find(l) ?: continue
            val after = l.substring(m.range.last + 1).trimStart(' ', ':', '-', '.').split("   ").first()
            val cands = listOf(after) + lines.drop(i + 1).take(2).map { it.split("   ").first() }
            for (c in cands) {
                val name = cleanName(c)
                if (name.count { it.isLetter() } >= 3 && !K_NOT_NAME.containsMatchIn(name) &&
                    (own.isEmpty() || !Keys.norm(name).contains(own))
                ) return name
            }
        }
        return ""
    }

    // ------------------------------------------------------------------ montants

    private class Amounts {
        val ht = mutableMapOf<Int, BigDecimal>()
        val tva = mutableMapOf<Int, BigDecimal>()
        var exonere: BigDecimal? = null
        var timbre: BigDecimal? = null
        var ttc: BigDecimal? = null
        var fodec: BigDecimal? = null
        var export: BigDecimal? = null
        var suspension: BigDecimal? = null
    }

    /** Montants d'une ligne, sans les dates, taux et matricules. */
    fun amountsIn(line: String): List<BigDecimal> {
        val cleaned = line.uppercase()
            .replace(DATE, " ")
            .replace(MF, " ")
            .replace(PERCENT, " ")
        return AMOUNT.findAll(cleaned).mapNotNull { parseAmount(it.value) }.toList()
    }

    /** « 1 234,567 » → 1234.567 ; « 1.234,567 » → 1234.567 ; « 1,234.567 » → 1234.567. */
    fun parseAmount(raw: String): BigDecimal? {
        var s = raw.replace(Regex("[\\s\\u00a0\\u202f]"), "")
        val lastSep = maxOf(s.lastIndexOf(','), s.lastIndexOf('.'))
        if (lastSep < 0) return null
        val intPart = s.substring(0, lastSep).replace(",", "").replace(".", "")
        val dec = s.substring(lastSep + 1)
        s = "$intPart.$dec"
        return try {
            Money.r3(BigDecimal(s))
        } catch (e: NumberFormatException) {
            null
        }
    }

    private fun rateOf(r: Int, d: Dossier): BigDecimal = when (r) {
        7 -> d.tva7
        13 -> d.tva13
        else -> d.tva19
    }

    private fun near(a: BigDecimal, b: BigDecimal): Boolean =
        (a - b).abs() <= BigDecimal("0.011").max(b.abs() * BigDecimal("0.0005"))

    private fun readAmounts(lines: List<String>, type: InvoiceType, d: Dossier, notes: MutableList<String>): Amounts {
        val a = Amounts()
        var htTotal: BigDecimal? = null
        var htNet: BigDecimal? = null
        var tvaTotal: BigDecimal? = null
        var netAPayer: BigDecimal? = null
        var totalTtc: BigDecimal? = null

        for (l in lines) {
            val nums = amountsIn(l)
            if (nums.isEmpty()) continue
            val last = nums.last()
            val rate = RATE.findAll(l).map { it.groupValues[1].toInt() }.distinct().toList()

            when {
                K_FODEC.containsMatchIn(l) && !K_TVA.containsMatchIn(l) -> a.fodec = last
                K_TIMBRE.containsMatchIn(l) -> if (last <= BigDecimal("10")) a.timbre = last
                K_NET.containsMatchIn(l) -> netAPayer = last
                K_TTC.containsMatchIn(l) && !K_TVA_TOTAL.containsMatchIn(l) -> totalTtc = last
                rate.size == 1 && (K_TVA.containsMatchIn(l) || K_BASE.containsMatchIn(l)) -> {
                    val r = rate.first()
                    val taux = rateOf(r, d)
                    var matched = false
                    loop@ for (i in nums.indices) for (j in i + 1 until nums.size) {
                        if (nums[i].signum() != 0 && near(Money.r3(nums[i] * taux), nums[j])) {
                            a.ht[r] = nums[i]; a.tva[r] = nums[j]; matched = true
                            break@loop
                        }
                    }
                    if (!matched) {
                        if (K_TVA.containsMatchIn(l) && !K_BASE.containsMatchIn(l)) a.tva[r] = last
                        else if (nums.size == 1) a.ht[r] = last
                        else { a.ht[r] = nums[0]; a.tva[r] = last }
                    }
                }
                K_TVA_TOTAL.containsMatchIn(l) || (K_TVA.containsMatchIn(l) && rate.isEmpty() && !K_HT.containsMatchIn(l)) ->
                    tvaTotal = last
                K_HT_NET.containsMatchIn(l) -> htNet = last
                K_HT.containsMatchIn(l) -> htTotal = last
                K_SUSP.containsMatchIn(l) -> a.suspension = last
                K_EXPORT.containsMatchIn(l) && type == InvoiceType.VENTE -> a.export = last
                K_EXO.containsMatchIn(l) -> a.exonere = last
            }
        }

        a.ttc = netAPayer ?: totalTtc
        val ht = htNet ?: htTotal
        val fodecVente = type == InvoiceType.VENTE && d.soumisFodec

        // Bases absentes : déduites de la TVA lue.
        for (r in listOf(7, 13, 19)) {
            val t = a.tva[r] ?: continue
            if (a.ht[r] == null && t.signum() != 0) {
                val taux = rateOf(r, d) * (if (fodecVente) BigDecimal.ONE + d.tauxFodec else BigDecimal.ONE)
                a.ht[r] = t.divide(taux, 3, RoundingMode.HALF_UP)
                notes.add("base HT $r % déduite de la TVA lue")
            }
        }

        // Aucun taux lisible : rapport TVA / HT.
        if (a.ht.isEmpty() && ht != null && ht.signum() != 0) {
            val tva = tvaTotal ?: a.ttc?.let { it - ht - (a.timbre ?: BigDecimal.ZERO) - (a.fodec ?: BigDecimal.ZERO) }
            if (tva == null || tva.signum() == 0) {
                if (a.ttc != null) {
                    a.exonere = ht
                    notes.add("aucune TVA lue : montant classé en exonéré")
                }
            } else {
                // Achat : la base TVA comprend le FODEC (HT + FODEC).
                val base = if (type == InvoiceType.ACHAT && a.fodec != null) ht + a.fodec!! else ht
                val ratio = tva.divide(base, 4, RoundingMode.HALF_UP)
                val r = listOf(7, 13, 19).minByOrNull { (rateOf(it, d) - ratio).abs() }!!
                if ((rateOf(r, d) - ratio).abs() <= BigDecimal("0.006")) {
                    a.ht[r] = base
                    a.tva[r] = tva
                    notes.add("taux ${r} % déduit du rapport TVA / HT")
                } else {
                    notes.add("TVA à répartir entre les taux (rapport ${ratio.multiply(BigDecimal(100)).setScale(1, RoundingMode.HALF_UP)} %)")
                }
            }
        } else if (type == InvoiceType.ACHAT && a.fodec != null && a.ht.size == 1 && ht != null) {
            // Achat avec FODEC : si la base lue est le HT seul, ajouter le FODEC.
            val r = a.ht.keys.first()
            if (near(a.ht[r]!!, ht) && a.tva[r] != null && near(Money.r3((ht + a.fodec!!) * rateOf(r, d)), a.tva[r]!!)) {
                a.ht[r] = ht + a.fodec!!
                notes.add("FODEC ajouté à la base HT $r %")
            }
        } else if (type == InvoiceType.VENTE && fodecVente) {
            // Vente : le classeur attend le HT hors FODEC.
            for (r in a.ht.keys.toList()) {
                val b = a.ht[r]!!
                if (ht != null && a.ht.size == 1 && b > ht && near(b, Money.r3(ht * (BigDecimal.ONE + d.tauxFodec)))) a.ht[r] = ht
            }
        }

        if (a.ttc == null && ht != null) {
            notes.add("total TTC non trouvé")
        }
        if (type == InvoiceType.VENTE && a.timbre == null && a.ttc != null) {
            // Pas de timbre lu : rien à signaler, CajRules applique le droit du dossier.
        }
        return a
    }
}

/** Compte de charge proposé selon la nature (règles du skill factures-caj-compta). */
object ChargeAccounts {
    private val RULES: List<Pair<Regex, String>> = listOf(
        "steg|sonede|[ée]lectricit|\\beau\\b|gaz\\b" to "606",
        "carburant|gasoil|essence|station|agil|shell|totalenergies|\\bolia\\b|ola energy|staroil" to "606",
        "papeterie|fournitures?\\s*de\\s*bureau|librairie|consommable|toner|cartouche" to "606",
        "tunisie\\s*telecom|ooredoo|orange\\s*tunisie|t[ée]l[ée]com|internet|topnet|globalnet|hexabyte|poste\\s*tunisienne|rapid.?poste" to "626",
        "assurance|\\bstar\\b|\\bgat\\b|comar|maghrebia|lloyd|ami\\s*assur|astree|carte\\s*assur|biat\\s*assur" to "616",
        "banque|bank|\\bbiat\\b|\\bstb\\b|\\bbna\\b|attijari|amen\\s*bank|\\bbh\\b|\\bubci\\b|\\buib\\b|zitouna|agios|commission" to "627",
        "transport|transit|fret|livraison|messagerie|aramex|dhl|fedex" to "624",
        "loyer|location|bail\\b" to "613",
        "honoraire|avocat|expert|comptable|notaire|huissier|conseil" to "622",
        "entretien|r[ée]paration|maintenance|d[ée]pannage" to "615",
        "publicit|impression|imprimerie|affiche|marketing|sponsor" to "623",
        "h[ôo]tel|restaurant|r[ée]ception|mission|voyage|billet|tunisair|nouvelair" to "625",
        "sous.?traitan|fa[çc]on" to "611",
        "[ée]tude|prestation|formation|logiciel|informatique|d[ée]veloppement" to "604",
        "mati[èe]re\\s*premi[èe]re" to "601",
        "emballage|pi[èe]ces?\\s*de\\s*rechange|approvisionnement" to "602",
        "mat[ée]riel|travaux|chantier|[ée]quipement" to "605",
    ).map { (re, c) -> Regex(re, RegexOption.IGNORE_CASE) to c }

    /** Compte proposé : nature lue dans le nom du fournisseur, puis dans le texte ; sinon 607 marchandises. */
    fun propose(tiers: String, text: String): String =
        RULES.firstOrNull { it.first.containsMatchIn(tiers) }?.second
            ?: RULES.firstOrNull { it.first.containsMatchIn(text.take(1500)) }?.second
            ?: "607"

    val LABELS = linkedMapOf(
        "601" to "Matières premières",
        "602" to "Autres approvisionnements",
        "604" to "Études et prestations",
        "605" to "Matériel et travaux",
        "606" to "Achats non stockés (eau, électricité, carburant, bureau)",
        "607" to "Marchandises",
        "611" to "Sous-traitance",
        "613" to "Locations",
        "615" to "Entretien et réparations",
        "616" to "Assurances",
        "622" to "Honoraires",
        "623" to "Publicité",
        "624" to "Transports",
        "625" to "Déplacements, missions, réceptions",
        "626" to "Poste et télécom",
        "627" to "Services bancaires",
    )
}
