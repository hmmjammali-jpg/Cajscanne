package app.cajscanne.core

import java.io.OutputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Écriture minimale d'un classeur .xlsx (Office Open XML), sans bibliothèque :
 * chaînes partagées, nombres, dates (numéro de série), styles (gras, couleur,
 * remplissage, format de nombre), largeurs de colonnes, volets figés et filtre.
 */
class XlsxWriter {

    data class Style(
        val bold: Boolean = false,
        val fontColor: String? = null,
        val fill: String? = null,
        /** Format intégré (14 = date courte, 49 = texte « @ ») ou personnalisé. */
        val numFmt: String = "General",
        val wrap: Boolean = false,
        val vCenter: Boolean = false,
    )

    sealed class Cell {
        abstract val style: Style
        data class Text(val value: String, override val style: Style = Style()) : Cell()
        data class Num(val value: BigDecimal, override val style: Style = Style()) : Cell()
        data class Day(val value: LocalDate, override val style: Style = Style()) : Cell()
        /** Cellule vide mais mise en forme (comme une cellule openpyxl à None). */
        data class Blank(override val style: Style = Style()) : Cell()
    }

    class Sheet(val name: String) {
        val rows = mutableListOf<List<Cell?>>()
        val widths = mutableMapOf<Int, Double>()
        var freeze: String? = null
        var autoFilter: Boolean = false
        fun add(row: List<Cell?>) { rows.add(row) }
    }

    private val sheets = mutableListOf<Sheet>()

    fun sheet(name: String): Sheet = Sheet(name.take(31)).also { sheets.add(it) }

    fun write(out: OutputStream) {
        val strings = LinkedHashMap<String, Int>()
        val styles = mutableListOf(Style())
        fun styleIndex(s: Style): Int {
            val i = styles.indexOf(s)
            if (i >= 0) return i
            styles.add(s)
            return styles.size - 1
        }
        fun strIndex(s: String): Int = strings.getOrPut(s) { strings.size }

        val sheetXml = sheets.map { sh ->
            val sb = StringBuilder()
            sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
            val maxCol = sh.rows.maxOfOrNull { it.size } ?: 0
            if (sh.rows.isNotEmpty() && maxCol > 0) {
                sb.append("""<dimension ref="A1:${col(maxCol)}${sh.rows.size}"/>""")
            }
            sh.freeze?.let { ref ->
                val (c, r) = splitRef(ref)
                sb.append("<sheetViews><sheetView workbookViewId=\"0\"><pane")
                if (c > 1) sb.append(" xSplit=\"${c - 1}\"")
                if (r > 1) sb.append(" ySplit=\"${r - 1}\"")
                val pane = when {
                    c > 1 && r > 1 -> "bottomRight"
                    r > 1 -> "bottomLeft"
                    else -> "topRight"
                }
                sb.append(" topLeftCell=\"$ref\" activePane=\"$pane\" state=\"frozen\"/>")
                sb.append("<selection pane=\"$pane\" activeCell=\"$ref\" sqref=\"$ref\"/></sheetView></sheetViews>")
            }
            if (sh.widths.isNotEmpty()) {
                sb.append("<cols>")
                sh.widths.toSortedMap().forEach { (c, w) ->
                    sb.append("<col min=\"$c\" max=\"$c\" width=\"$w\" customWidth=\"1\"/>")
                }
                sb.append("</cols>")
            }
            sb.append("<sheetData>")
            sh.rows.forEachIndexed { ri, row ->
                val r = ri + 1
                sb.append("<row r=\"$r\">")
                row.forEachIndexed { ci, cell ->
                    if (cell == null) return@forEachIndexed
                    val ref = "${col(ci + 1)}$r"
                    val s = styleIndex(cell.style)
                    val sAttr = if (s != 0) " s=\"$s\"" else ""
                    when (cell) {
                        is Cell.Text -> sb.append("<c r=\"$ref\"$sAttr t=\"s\"><v>${strIndex(cell.value)}</v></c>")
                        is Cell.Num -> sb.append("<c r=\"$ref\"$sAttr t=\"n\"><v>${cell.value.stripTrailingZeros().toPlainString()}</v></c>")
                        is Cell.Day -> sb.append("<c r=\"$ref\"$sAttr t=\"n\"><v>${Dates.excelSerial(cell.value)}</v></c>")
                        is Cell.Blank -> sb.append("<c r=\"$ref\"$sAttr/>")
                    }
                }
                sb.append("</row>")
            }
            sb.append("</sheetData>")
            if (sh.autoFilter && sh.rows.isNotEmpty() && maxCol > 0) {
                sb.append("<autoFilter ref=\"A1:${col(maxCol)}${sh.rows.size}\"/>")
            }
            sb.append("""<pageMargins left="0.75" right="0.75" top="1" bottom="1" header="0.5" footer="0.5"/>""")
            sb.append("</worksheet>")
            sb.toString()
        }

        ZipOutputStream(out).use { zip ->
            fun put(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put("[Content_Types].xml", contentTypes())
            put("_rels/.rels", ROOT_RELS)
            put("docProps/app.xml", APP_XML)
            put("docProps/core.xml", CORE_XML)
            put("xl/workbook.xml", workbook())
            put("xl/_rels/workbook.xml.rels", workbookRels())
            put("xl/styles.xml", stylesXml(styles))
            put("xl/sharedStrings.xml", sharedStrings(strings.keys.toList()))
            sheetXml.forEachIndexed { i, xml -> put("xl/worksheets/sheet${i + 1}.xml", xml) }
        }
    }

    private fun contentTypes(): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        sheets.indices.forEach {
            append("""<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        append("""<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>""")
        append("""<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
        append("""<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""")
        append("</Types>")
    }

    private fun workbook(): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("""<bookViews><workbookView activeTab="0"/></bookViews><sheets>""")
        sheets.forEachIndexed { i, s ->
            append("<sheet name=\"${esc(s.name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>")
        }
        append("</sheets>")
        val filtered = sheets.withIndex().filter { it.value.autoFilter && it.value.rows.isNotEmpty() }
        if (filtered.isNotEmpty()) {
            append("<definedNames>")
            filtered.forEach { (i, s) ->
                val maxCol = s.rows.maxOf { it.size }
                append("<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"$i\" hidden=\"1\">'${esc(s.name.replace("'", "''"))}'!\$A\$1:\$${col(maxCol)}\$${s.rows.size}</definedName>")
            }
            append("</definedNames>")
        }
        append("</workbook>")
    }

    private fun workbookRels(): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        sheets.indices.forEach {
            append("""<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""")
        }
        val n = sheets.size
        append("""<Relationship Id="rId${n + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("""<Relationship Id="rId${n + 2}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>""")
        append("</Relationships>")
    }

    private fun sharedStrings(list: List<String>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("<sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" count=\"${list.size}\" uniqueCount=\"${list.size}\">")
        list.forEach { s ->
            val space = if (s != s.trim() || s.contains('\n')) " xml:space=\"preserve\"" else ""
            append("<si><t$space>${esc(s)}</t></si>")
        }
        append("</sst>")
    }

    private fun stylesXml(styles: List<Style>): String {
        val builtIn = mapOf("General" to 0, "0" to 1, "0.00" to 2, "#,##0" to 3, "#,##0.00" to 4, "mm-dd-yy" to 14, "@" to 49)
        val custom = LinkedHashMap<String, Int>()
        fun fmtId(f: String): Int = builtIn[f] ?: custom.getOrPut(f) { 164 + custom.size }
        val fonts = mutableListOf(false to null as String?)
        val fills = mutableListOf<String?>(null, "gray125")
        val xfs = styles.map { s ->
            val font = (s.bold to s.fontColor).let { f -> fonts.indexOf(f).takeIf { it >= 0 } ?: run { fonts.add(f); fonts.size - 1 } }
            val fill = s.fill?.let { c -> fills.indexOf(c).takeIf { it >= 0 } ?: run { fills.add(c); fills.size - 1 } } ?: 0
            listOf(fmtId(s.numFmt), font, fill, if (s.wrap) 1 else 0, if (s.vCenter) 1 else 0)
        }
        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            if (custom.isNotEmpty()) {
                append("<numFmts count=\"${custom.size}\">")
                custom.forEach { (code, id) -> append("<numFmt numFmtId=\"$id\" formatCode=\"${esc(code)}\"/>") }
                append("</numFmts>")
            }
            append("<fonts count=\"${fonts.size}\">")
            fonts.forEach { (bold, color) ->
                append("<font>")
                if (bold) append("<b/>")
                append("<sz val=\"11\"/>")
                if (color != null) append("<color rgb=\"FF$color\"/>") else append("<color theme=\"1\"/>")
                append("<name val=\"Calibri\"/><family val=\"2\"/><scheme val=\"minor\"/></font>")
            }
            append("</fonts>")
            append("<fills count=\"${fills.size}\">")
            fills.forEach { f ->
                when (f) {
                    null -> append("<fill><patternFill patternType=\"none\"/></fill>")
                    "gray125" -> append("<fill><patternFill patternType=\"gray125\"/></fill>")
                    else -> append("<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF$f\"/><bgColor indexed=\"64\"/></patternFill></fill>")
                }
            }
            append("</fills>")
            append("<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>")
            append("<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>")
            append("<cellXfs count=\"${xfs.size}\">")
            xfs.forEach { (fmt, font, fill, wrap, vc) ->
                append("<xf numFmtId=\"$fmt\" fontId=\"$font\" fillId=\"$fill\" borderId=\"0\" xfId=\"0\"")
                if (fmt != 0) append(" applyNumberFormat=\"1\"")
                if (font != 0) append(" applyFont=\"1\"")
                if (fill != 0) append(" applyFill=\"1\"")
                if (wrap == 1 || vc == 1) {
                    append(" applyAlignment=\"1\"><alignment")
                    if (wrap == 1) append(" wrapText=\"1\"")
                    if (vc == 1) append(" vertical=\"center\"")
                    append("/></xf>")
                } else {
                    append("/>")
                }
            }
            append("</cellXfs>")
            append("<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>")
            append("</styleSheet>")
        }
    }

    companion object {
        fun col(n: Int): String {
            var x = n
            val sb = StringBuilder()
            while (x > 0) {
                val r = (x - 1) % 26
                sb.insert(0, ('A' + r))
                x = (x - 1) / 26
            }
            return sb.toString()
        }

        private fun splitRef(ref: String): Pair<Int, Int> {
            val letters = ref.takeWhile { it.isLetter() }
            val row = ref.drop(letters.length).toInt()
            var c = 0
            letters.forEach { c = c * 26 + (it - 'A' + 1) }
            return c to row
        }

        fun esc(s: String): String = buildString {
            s.forEach { ch ->
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    else -> if (ch.code < 0x20 && ch != '\n' && ch != '\t' && ch != '\r') append(' ') else append(ch)
                }
            }
        }

        private const val ROOT_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/><Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/></Relationships>"""
        private const val APP_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"><Application>Microsoft Excel</Application></Properties>"""
        /** Auteur vide, comme les exports du skill (aucun nom de personne dans le fichier). */
        private const val CORE_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"><dc:creator></dc:creator><cp:lastModifiedBy></cp:lastModifiedBy></cp:coreProperties>"""
    }
}
