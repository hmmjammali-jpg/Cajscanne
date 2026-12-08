package app.cajscanne.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.time.LocalDate

/** Montants en dinars, arrondis au millime (comme ARRONDI(x ; 3) du classeur). */
object Money {
    val ZERO: BigDecimal = BigDecimal.ZERO

    fun r3(x: BigDecimal): BigDecimal = x.setScale(3, RoundingMode.HALF_UP)

    /** Comme amt() de build.py : accepte 1234.567, "1 234,567", "1.234,567". */
    fun parse(v: String?): BigDecimal? {
        if (v == null) return null
        var s = v.replace(Regex("[\\s  ]|TND|DT", RegexOption.IGNORE_CASE), "")
        if (s.isEmpty()) return null
        s = if (s.contains(',') && s.contains('.')) {
            if (s.lastIndexOf(',') > s.lastIndexOf('.')) s.replace(".", "").replace(',', '.') else s.replace(",", "")
        } else {
            s.replace(',', '.')
        }
        return try {
            r3(BigDecimal(s))
        } catch (e: NumberFormatException) {
            null
        }
    }

    /** 1234.5 → « 1 234,500 » (comme fmt() de build.py). */
    fun fmt(d: BigDecimal?): String {
        if (d == null) return ""
        val neg = d.signum() < 0
        val plain = r3(d.abs()).toPlainString()
        val (ent, dec) = plain.split('.').let { it[0] to (it.getOrNull(1) ?: "000") }
        val grouped = ent.reversed().chunked(3).joinToString(" ").reversed()
        return (if (neg) "-" else "") + grouped + "," + dec.padEnd(3, '0')
    }

    /** Saisie utilisateur : vide → null. */
    fun parseInput(v: String): BigDecimal? = if (v.isBlank()) null else parse(v)

    /** Valeur pour un champ de saisie : « 1234,567 », vide pour null. */
    fun toInput(d: BigDecimal?): String = d?.let { r3(it).toPlainString().replace('.', ',') } ?: ""
}

/** Dates de facture (JJ/MM/AAAA), lues comme pdate() de build.py. */
object Dates {
    private val DMY = Regex("^(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{2}|\\d{4})$")
    private val YMD = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$")

    fun parse(v: String?): LocalDate? {
        val s = v?.trim().orEmpty()
        if (s.isEmpty()) return null
        DMY.matchEntire(s)?.let { m ->
            val (d, mo, y) = m.destructured
            var year = y.toInt()
            if (y.length == 2) year += if (year <= 68) 2000 else 1900
            return of(year, mo.toInt(), d.toInt())
        }
        YMD.matchEntire(s)?.let { m ->
            val (y, mo, d) = m.destructured
            return of(y.toInt(), mo.toInt(), d.toInt())
        }
        return null
    }

    fun fmt(d: LocalDate?): String =
        d?.let { String.format(java.util.Locale.ROOT, "%02d/%02d/%04d", it.dayOfMonth, it.monthValue, it.year) } ?: ""

    private fun of(y: Int, m: Int, d: Int): LocalDate? = try {
        LocalDate.of(y, m, d)
    } catch (e: Exception) {
        null
    }

    /** Numéro de série Excel (système 1900) d'une date. */
    fun excelSerial(d: LocalDate): Long = d.toEpochDay() - LocalDate.of(1899, 12, 30).toEpochDay()
}

/** Comparaisons de tiers et de numéros, reprises de build.py. */
object Keys {
    private val LEGAL = Regex(
        "\\b(STE|STÉ|SOCIETE|SOCIÉTÉ|STE\\.|SARL|SUARL|SA|SAS|ETS|ETABLISSEMENTS?|CIE|ET\\s+CIE|GROUPE)\\b"
    )
    val MF_RE = Regex("^\\d{7}[A-Z]/?[ABDNP]/?[CMNPE]/?\\d{3}$")

    /** « Sté Alpha S.A.R.L » et « ALPHA » donnent la même clé. */
    fun norm(s: String?): String {
        val ascii = Normalizer.normalize(s.orEmpty(), Normalizer.Form.NFKD)
            .filter { it.code < 128 }
            .uppercase()
        return ascii.replace(LEGAL, " ").replace(Regex("[^A-Z0-9]+"), " ").trim()
    }

    /** N° de facture comparable : FA-2026-0042 = FA 2026 42 = fa/2026/042. */
    fun nnum(s: String?): String =
        Regex("[A-Z]+|[0-9]+").findAll(s.orEmpty().uppercase()).joinToString("") { p ->
            val v = p.value
            if (v[0].isDigit()) v.trimStart('0').ifEmpty { "0" } else v
        }

    fun cleanMf(s: String?): String = s.orEmpty().uppercase().replace(Regex("\\s"), "")

    /** MF sans séparateurs, pour comparer deux écritures du même identifiant. */
    fun mfKey(s: String?): String = s.orEmpty().uppercase().replace(Regex("[^A-Z0-9]"), "")
}
