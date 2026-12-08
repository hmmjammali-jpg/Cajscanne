package app.cajscanne.core

import java.math.BigDecimal

enum class InvoiceType(val label: String) {
    ACHAT("Achat"),
    VENTE("Vente"),
}

/**
 * Dossier client (une société suivie par le cabinet).
 * Reprend les paramètres du classeur « suivis saisie » : exercice, FODEC, timbre, taux de TVA.
 */
data class Dossier(
    val id: String,
    val raison: String,
    val mf: String,
    val exercice: Int,
    val soumisFodec: Boolean = false,
    val tauxFodec: BigDecimal = BigDecimal("0.01"),
    val droitTimbre: BigDecimal = BigDecimal("1.000"),
    val tva7: BigDecimal = BigDecimal("0.07"),
    val tva13: BigDecimal = BigDecimal("0.13"),
    val tva19: BigDecimal = BigDecimal("0.19"),
    /** Compte de charge habituel par fournisseur (clé : Keys.norm(fournisseur)). */
    val comptes: Map<String, String> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Une facture saisie (champs de factures.json du skill factures-caj-compta).
 * Les montants « lus » (TVA, TTC, FODEC, timbre) servent au contrôle.
 */
data class Facture(
    val id: String,
    val dossierId: String,
    val type: InvoiceType,
    /** Libellé de la pièce (nom du fichier source ou « Scan du … »). */
    val fichier: String,
    val date: String = "",
    val tiers: String = "",
    val numero: String = "",
    val mf: String = "",
    val ht7: BigDecimal? = null,
    val ht13: BigDecimal? = null,
    val ht19: BigDecimal? = null,
    val tva7: BigDecimal? = null,
    val tva13: BigDecimal? = null,
    val tva19: BigDecimal? = null,
    val exonere: BigDecimal? = null,
    val timbre: BigDecimal? = null,
    val ttc: BigDecimal? = null,
    val fodec: BigDecimal? = null,
    val compte: String = "",
    val comptePropose: Boolean = false,
    val export: BigDecimal? = null,
    val suspension: BigDecimal? = null,
    val sansTimbre: Boolean = false,
    val note: String = "",
    /** Pages de la pièce (fichiers JPEG dans le dossier de l'application). */
    val pages: List<String> = emptyList(),
    val pdf: String? = null,
    val ocrText: String = "",
    /** Remarques de la lecture automatique (« TVA déduite du total »…). */
    val readNotes: List<String> = emptyList(),
    val reading: Boolean = false,
    val exportedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
)
