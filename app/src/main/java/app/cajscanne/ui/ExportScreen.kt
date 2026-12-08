@file:OptIn(ExperimentalMaterial3Api::class)

package app.cajscanne.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.cajscanne.core.InvoiceType
import app.cajscanne.core.Money
import app.cajscanne.data.Exporter
import app.cajscanne.data.Store
import app.cajscanne.ui.theme.StatusCheck
import app.cajscanne.ui.theme.StatusError
import app.cajscanne.ui.theme.StatusOk

private val MOIS = listOf(
    "Janvier", "Février", "Mars", "Avril", "Mai", "Juin",
    "Juillet", "Août", "Septembre", "Octobre", "Novembre", "Décembre",
)

@Composable
fun ExportScreen(dossierId: String, type: InvoiceType, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { Store.get(context) }
    val version by rememberStoreVersion()
    val dossier = remember(version) { store.dossier(dossierId) }
    if (dossier == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    var currentType by rememberSaveable { mutableStateOf(type) }
    var month by rememberSaveable { mutableStateOf<Int?>(null) }
    var onlyNew by rememberSaveable { mutableStateOf(true) }
    var withPieces by rememberSaveable { mutableStateOf(true) }
    var result by remember { mutableStateOf<Exporter.Output?>(null) }
    var savedIn by remember { mutableStateOf<String?>(null) }
    var monthMenu by remember { mutableStateOf(false) }

    val plan = remember(version, currentType, month, onlyNew) { Exporter.plan(store, dossier, currentType, month, onlyNew) }
    val t = plan.totals

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Export CAJ COMPTA") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(dossier.raison, style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                InvoiceType.entries.forEachIndexed { i, ty ->
                    SegmentedButton(
                        selected = currentType == ty,
                        onClick = { currentType = ty; result = null },
                        shape = SegmentedButtonDefaults.itemShape(i, InvoiceType.entries.size),
                    ) { Text(if (ty == InvoiceType.ACHAT) "Achats" else "Ventes") }
                }
            }
            ExposedDropdownMenuBox(expanded = monthMenu, onExpandedChange = { monthMenu = it }) {
                OutlinedTextField(
                    value = month?.let { "${MOIS[it - 1]} ${dossier.exercice}" } ?: "Tout l'exercice ${dossier.exercice}",
                    onValueChange = {}, readOnly = true, label = { Text("Période") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = monthMenu) },
                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(expanded = monthMenu, onDismissRequest = { monthMenu = false }) {
                    DropdownMenuItem(text = { Text("Tout l'exercice ${dossier.exercice}") }, onClick = { month = null; monthMenu = false; result = null })
                    MOIS.forEachIndexed { i, m ->
                        DropdownMenuItem(text = { Text("$m ${dossier.exercice}") }, onClick = { month = i + 1; monthMenu = false; result = null })
                    }
                }
            }
            ListItem(
                headlineContent = { Text("Seulement les factures pas encore exportées") },
                trailingContent = { Switch(checked = onlyNew, onCheckedChange = { onlyNew = it; result = null }) },
            )
            ListItem(
                headlineContent = { Text("Joindre les pièces (PDF)") },
                supportingContent = { Text("Une pièce par facture exportée, nommée date_tiers_n°") },
                trailingContent = { Switch(checked = withPieces, onCheckedChange = { withPieces = it; result = null }) },
            )

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${plan.rows.size} facture(s) dans la sélection", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusChip("${plan.ok} OK", StatusOk)
                        StatusChip("${plan.aVerifier} à vérifier", StatusCheck)
                        StatusChip("${plan.erreurs} erreur(s)", StatusError)
                    }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text("Fichier CAJ : ${t.lignes} ligne(s)", fontWeight = FontWeight.SemiBold)
                    Line("HT", Money.fmt(t.ht))
                    Line("TVA", Money.fmt(t.tva))
                    Line("TTC", Money.fmt(t.ttc))
                    if (plan.erreurs > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Les factures en erreur ne vont pas dans le fichier CAJ : elles restent dans le fichier de contrôle. Corrigez-les puis exportez de nouveau.",
                            style = MaterialTheme.typography.bodySmall, color = StatusError,
                        )
                    }
                    if (plan.aVerifier > 0) {
                        Text(
                            "Les factures « à vérifier » sont exportées ; leurs remarques sont dans le fichier de contrôle.",
                            style = MaterialTheme.typography.bodySmall, color = StatusCheck,
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val out = Exporter.write(context, plan, withPieces)
                    if (plan.kept.isNotEmpty()) Exporter.markExported(store, plan)
                    result = out
                    savedIn = null
                },
                enabled = plan.rows.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Générer les fichiers") }

            result?.let { out ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Fichiers prêts", fontWeight = FontWeight.SemiBold)
                        out.caj?.let { Text("• ${it.name}", style = MaterialTheme.typography.bodySmall) }
                            ?: Text("• Pas de fichier CAJ : aucune ligne exportable", style = MaterialTheme.typography.bodySmall)
                        Text("• ${out.control.name}", style = MaterialTheme.typography.bodySmall)
                        val pieces = out.files.count { it.extension == "pdf" }
                        if (pieces > 0) Text("• $pieces pièce(s) PDF", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Dans CAJ COMPTA, importez le fichier CAJ comme les exports du classeur « suivis saisie ».",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = {
                                context.shareFiles(out.files, "${dossier.raison} — ${if (currentType == InvoiceType.ACHAT) "achats" else "ventes"}")
                            }) {
                                Icon(Icons.Filled.Share, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Partager")
                            }
                            OutlinedButton(onClick = {
                                savedIn = Exporter.saveToDownloads(context, out, dossier) ?: "indisponible avant Android 10 : utilisez Partager"
                            }) {
                                Icon(Icons.Filled.Download, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Téléchargements")
                            }
                        }
                        savedIn?.let { Text("Enregistré dans : $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f))
        Text("$value DT")
    }
}
