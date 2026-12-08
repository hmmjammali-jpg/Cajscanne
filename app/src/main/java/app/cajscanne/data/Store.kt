package app.cajscanne.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.cajscanne.core.Dossier
import app.cajscanne.core.Facture
import app.cajscanne.core.InvoiceType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.math.BigDecimal
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Stockage local : un fichier JSON pour les dossiers, un par dossier pour ses factures,
 * et les pièces (pages JPEG, PDF) dans files/cajscanne/<dossier>/pieces/<facture>/.
 * Rien ne quitte le téléphone.
 */
class Store private constructor(context: Context) {

    private val root = File(context.filesDir, "cajscanne").apply { mkdirs() }
    private val dossiersFile = File(root, "dossiers.json")
    private var dossiers: MutableList<Dossier>? = null
    private val factures = mutableMapOf<String, MutableList<Facture>>()
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun changed() = main.post { listeners.forEach { it() } }

    // ------------------------------------------------------------ dossiers

    @Synchronized
    fun dossiers(): List<Dossier> = loadDossiers().sortedBy { it.raison.lowercase() }

    @Synchronized
    fun dossier(id: String): Dossier? = loadDossiers().firstOrNull { it.id == id }

    @Synchronized
    fun saveDossier(d: Dossier) {
        val list = loadDossiers()
        val i = list.indexOfFirst { it.id == d.id }
        if (i >= 0) list[i] = d else list.add(d)
        writeJson(dossiersFile, JSONArray().apply { list.forEach { put(dossierJson(it)) } })
        changed()
    }

    @Synchronized
    fun deleteDossier(id: String) {
        val list = loadDossiers()
        list.removeAll { it.id == id }
        writeJson(dossiersFile, JSONArray().apply { list.forEach { put(dossierJson(it)) } })
        factures.remove(id)
        File(root, id).deleteRecursively()
        changed()
    }

    fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

    // ------------------------------------------------------------ factures

    @Synchronized
    fun factures(dossierId: String): List<Facture> = loadFactures(dossierId).toList()

    @Synchronized
    fun facture(dossierId: String, id: String): Facture? = loadFactures(dossierId).firstOrNull { it.id == id }

    @Synchronized
    fun allFactures(): List<Facture> = loadDossiers().flatMap { loadFactures(it.id) }

    @Synchronized
    fun saveFacture(f: Facture) {
        val list = loadFactures(f.dossierId)
        val i = list.indexOfFirst { it.id == f.id }
        if (i >= 0) list[i] = f else list.add(f)
        persistFactures(f.dossierId)
        changed()
    }

    @Synchronized
    fun saveFactures(dossierId: String, updated: List<Facture>) {
        val list = loadFactures(dossierId)
        updated.forEach { f ->
            val i = list.indexOfFirst { it.id == f.id }
            if (i >= 0) list[i] = f else list.add(f)
        }
        persistFactures(dossierId)
        changed()
    }

    @Synchronized
    fun deleteFacture(f: Facture) {
        loadFactures(f.dossierId).removeAll { it.id == f.id }
        persistFactures(f.dossierId)
        pieceDir(f.dossierId, f.id).deleteRecursively()
        changed()
    }

    fun pieceDir(dossierId: String, factureId: String): File =
        File(root, "$dossierId/pieces/$factureId").apply { mkdirs() }

    // ------------------------------------------------------------ JSON

    private fun loadDossiers(): MutableList<Dossier> {
        dossiers?.let { return it }
        val list = mutableListOf<Dossier>()
        readJson(dossiersFile)?.let { arr -> for (i in 0 until arr.length()) list.add(dossierOf(arr.getJSONObject(i))) }
        dossiers = list
        return list
    }

    private fun facturesFile(dossierId: String) = File(root, "$dossierId/factures.json")

    private fun loadFactures(dossierId: String): MutableList<Facture> =
        factures.getOrPut(dossierId) {
            val list = mutableListOf<Facture>()
            readJson(facturesFile(dossierId))?.let { arr -> for (i in 0 until arr.length()) list.add(factureOf(arr.getJSONObject(i))) }
            list
        }

    private fun persistFactures(dossierId: String) {
        val list = loadFactures(dossierId)
        writeJson(facturesFile(dossierId), JSONArray().apply { list.forEach { put(factureJson(it)) } })
    }

    private fun readJson(f: File): JSONArray? = try {
        if (f.exists()) JSONArray(f.readText()) else null
    } catch (e: Exception) {
        null
    }

    /** Écriture atomique : fichier temporaire puis renommage. */
    private fun writeJson(f: File, arr: JSONArray) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(arr.toString(1))
        if (!tmp.renameTo(f)) {
            f.writeText(arr.toString(1))
            tmp.delete()
        }
    }

    private fun dossierJson(d: Dossier) = JSONObject().apply {
        put("id", d.id); put("raison", d.raison); put("mf", d.mf); put("exercice", d.exercice)
        put("soumisFodec", d.soumisFodec); put("tauxFodec", d.tauxFodec.toPlainString())
        put("droitTimbre", d.droitTimbre.toPlainString())
        put("tva7", d.tva7.toPlainString()); put("tva13", d.tva13.toPlainString()); put("tva19", d.tva19.toPlainString())
        put("comptes", JSONObject().apply { d.comptes.forEach { (k, v) -> put(k, v) } })
        put("createdAt", d.createdAt)
    }

    private fun dossierOf(o: JSONObject) = Dossier(
        id = o.getString("id"),
        raison = o.optString("raison"),
        mf = o.optString("mf"),
        exercice = o.optInt("exercice", java.time.LocalDate.now().year),
        soumisFodec = o.optBoolean("soumisFodec"),
        tauxFodec = dec(o, "tauxFodec") ?: BigDecimal("0.01"),
        droitTimbre = dec(o, "droitTimbre") ?: BigDecimal("1.000"),
        tva7 = dec(o, "tva7") ?: BigDecimal("0.07"),
        tva13 = dec(o, "tva13") ?: BigDecimal("0.13"),
        tva19 = dec(o, "tva19") ?: BigDecimal("0.19"),
        comptes = o.optJSONObject("comptes")?.let { c -> c.keys().asSequence().associateWith { c.getString(it) } } ?: emptyMap(),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
    )

    private fun factureJson(f: Facture) = JSONObject().apply {
        put("id", f.id); put("dossierId", f.dossierId); put("type", f.type.name); put("fichier", f.fichier)
        put("date", f.date); put("tiers", f.tiers); put("numero", f.numero); put("mf", f.mf)
        putDec("ht7", f.ht7); putDec("ht13", f.ht13); putDec("ht19", f.ht19)
        putDec("tva7", f.tva7); putDec("tva13", f.tva13); putDec("tva19", f.tva19)
        putDec("exonere", f.exonere); putDec("timbre", f.timbre); putDec("ttc", f.ttc); putDec("fodec", f.fodec)
        put("compte", f.compte); put("comptePropose", f.comptePropose)
        putDec("export", f.export); putDec("suspension", f.suspension)
        put("sansTimbre", f.sansTimbre); put("note", f.note)
        put("pages", JSONArray(f.pages)); put("pdf", f.pdf ?: JSONObject.NULL)
        put("ocrText", f.ocrText); put("readNotes", JSONArray(f.readNotes)); put("reading", f.reading)
        put("exportedAt", f.exportedAt ?: JSONObject.NULL); put("createdAt", f.createdAt)
    }

    private fun factureOf(o: JSONObject) = Facture(
        id = o.getString("id"),
        dossierId = o.getString("dossierId"),
        type = runCatching { InvoiceType.valueOf(o.optString("type")) }.getOrDefault(InvoiceType.ACHAT),
        fichier = o.optString("fichier"),
        date = o.optString("date"), tiers = o.optString("tiers"), numero = o.optString("numero"), mf = o.optString("mf"),
        ht7 = dec(o, "ht7"), ht13 = dec(o, "ht13"), ht19 = dec(o, "ht19"),
        tva7 = dec(o, "tva7"), tva13 = dec(o, "tva13"), tva19 = dec(o, "tva19"),
        exonere = dec(o, "exonere"), timbre = dec(o, "timbre"), ttc = dec(o, "ttc"), fodec = dec(o, "fodec"),
        compte = o.optString("compte"), comptePropose = o.optBoolean("comptePropose"),
        export = dec(o, "export"), suspension = dec(o, "suspension"),
        sansTimbre = o.optBoolean("sansTimbre"), note = o.optString("note"),
        pages = o.optJSONArray("pages")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
        pdf = if (o.isNull("pdf")) null else o.optString("pdf"),
        ocrText = o.optString("ocrText"),
        readNotes = o.optJSONArray("readNotes")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
        reading = o.optBoolean("reading"),
        exportedAt = if (o.isNull("exportedAt") || !o.has("exportedAt")) null else o.getLong("exportedAt"),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
    )

    private fun JSONObject.putDec(k: String, v: BigDecimal?) {
        put(k, v?.toPlainString() ?: JSONObject.NULL)
    }

    private fun dec(o: JSONObject, k: String): BigDecimal? =
        if (!o.has(k) || o.isNull(k)) null else o.optString(k).takeIf { it.isNotBlank() }?.let { runCatching { BigDecimal(it) }.getOrNull() }

    companion object {
        @Volatile
        private var instance: Store? = null

        fun get(context: Context): Store =
            instance ?: synchronized(this) { instance ?: Store(context.applicationContext).also { instance = it } }
    }
}
