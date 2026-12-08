package app.cajscanne.core

/**
 * Remet les lignes reconnues par l'OCR dans l'ordre visuel, rangée par rangée,
 * comme ocr() de extract.py : un libellé et son montant, même éloignés sur la page,
 * se retrouvent sur la même ligne, séparés par trois espaces.
 */
object OcrRows {

    data class Box(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val height: Int get() = (bottom - top).coerceAtLeast(1)
        val centerY: Double get() = (top + bottom) / 2.0
    }

    fun build(boxes: List<Box>): String {
        val words = boxes.filter { it.text.isNotBlank() }
        if (words.isEmpty()) return ""
        val heights = words.map { it.height }.sorted()
        val tol = maxOf(6.0, heights[heights.size / 2] * 0.6)
        val sorted = words.sortedWith(compareBy<Box>({ it.centerY }, { it.left }))
        val rows = mutableListOf<MutableList<Box>>()
        var cur = mutableListOf<Box>()
        var cy: Double? = null
        for (w in sorted) {
            if (cy != null && kotlin.math.abs(w.centerY - cy) > tol) {
                rows.add(cur)
                cur = mutableListOf()
            }
            cur.add(w)
            cy = cur.sumOf { it.centerY } / cur.size
        }
        rows.add(cur)
        return rows.joinToString("\n") { row ->
            val sb = StringBuilder()
            var prevEnd: Int? = null
            for (b in row.sortedBy { it.left }) {
                if (prevEnd != null) sb.append(if (b.left - prevEnd > 2.5 * b.height) "   " else " ")
                sb.append(b.text.trim())
                prevEnd = b.right
            }
            sb.toString()
        }
    }
}
