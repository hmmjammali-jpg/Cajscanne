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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.cajscanne.core.Dossier
import app.cajscanne.core.Keys
import app.cajscanne.core.Money
import app.cajscanne.data.Store
import java.math.BigDecimal
import java.time.LocalDate

@Composable
fun DossierEditScreen(
    dossierId: String?,
    onBack: () -> Unit,
    onSaved: (id: String, isNew: Boolean) -> Unit,
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { Store.get(context) }
    val existing = remember(dossierId) { dossierId?.let { store.dossier(it) } }

    var raison by rememberSaveable { mutableStateOf(existing?.raison.orEmpty()) }
    var mf by rememberSaveable { mutableStateOf(existing?.mf.orEmpty()) }
    var exercice by rememberSaveable { mutableStateOf((existing?.exercice ?: LocalDate.now().year).toString()) }
    var fodec by rememberSaveable { mutableStateOf(existing?.soumisFodec ?: false) }
    var tauxFodec by rememberSaveable { mutableStateOf(pct(existing?.tauxFodec ?: BigDecimal("0.01"))) }
    var timbre by rememberSaveable { mutableStateOf(Money.toInput(existing?.droitTimbre ?: BigDecimal("1.000"))) }
    var tva7 by rememberSaveable { mutableStateOf(pct(existing?.tva7 ?: BigDecimal("0.07"))) }
    var tva13 by rememberSaveable { mutableStateOf(pct(existing?.tva13 ?: BigDecimal("0.13"))) }
    var tva19 by rememberSaveable { mutableStateOf(pct(existing?.tva19 ?: BigDecimal("0.19"))) }
    var confirmDelete by remember { mutableStateOf(false) }

    val mfClean = Keys.cleanMf(mf)
    val mfError = mfClean.isNotEmpty() && !Keys.MF_RE.matches(mfClean)
    val year = exercice.toIntOrNull()
    val valid = raison.isNotBlank() && year != null && year in 2000..2100

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (existing == null) "Nouveau dossier" else "Dossier") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour") }
                },
                actions = {
                    if (existing != null) {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Supprimer le dossier") }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = raison, onValueChange = { raison = it },
                label = { Text("Raison sociale") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            )
            OutlinedTextField(
                value = mf, onValueChange = { mf = it.uppercase() },
                label = { Text("Matricule fiscal") }, placeholder = { Text("1234567A/A/M/000") },
                singleLine = true, isError = mfError, modifier = Modifier.fillMaxWidth(),
                supportingText = {
                    Text(if (mfError) "Format attendu : 7 chiffres, une lettre, puis A/B/D/N/P, C/M/N/P/E et 3 chiffres" else "Sert à reconnaître les factures de vente")
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            )
            OutlinedTextField(
                value = exercice, onValueChange = { exercice = it.filter(Char::isDigit).take(4) },
                label = { Text("Exercice") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )

            Text("Paramètres du classeur de suivi", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            ListItem(
                headlineContent = { Text("Soumis au FODEC (ventes)") },
                supportingContent = { Text("FODEC calculé sur le HT des factures de vente") },
                trailingContent = { Switch(checked = fodec, onCheckedChange = { fodec = it }) },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = tauxFodec, onValueChange = { tauxFodec = it }, enabled = fodec,
                    label = { Text("Taux FODEC (%)") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    value = timbre, onValueChange = { timbre = it },
                    label = { Text("Droit de timbre (DT)") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(Triple("Taux col. 7", tva7) { v: String -> tva7 = v },
                    Triple("Taux col. 13", tva13) { v: String -> tva13 = v },
                    Triple("Taux col. 19", tva19) { v: String -> tva19 = v }).forEach { (label, value, set) ->
                    OutlinedTextField(
                        value = value, onValueChange = set, label = { Text(label, maxLines = 1) },
                        singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            }
            Text(
                "Les colonnes du fichier CAJ restent « 7 % / 13 % / 19 % » comme dans le classeur ; ne modifiez les taux que si la loi de finances les change.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val d = (existing ?: Dossier(id = store.newId(), raison = "", mf = "", exercice = year!!)).copy(
                        raison = raison.trim(),
                        mf = mfClean,
                        exercice = year!!,
                        soumisFodec = fodec,
                        tauxFodec = rate(tauxFodec) ?: BigDecimal("0.01"),
                        droitTimbre = Money.parseInput(timbre) ?: BigDecimal("1.000"),
                        tva7 = rate(tva7) ?: BigDecimal("0.07"),
                        tva13 = rate(tva13) ?: BigDecimal("0.13"),
                        tva19 = rate(tva19) ?: BigDecimal("0.19"),
                    )
                    store.saveDossier(d)
                    onSaved(d.id, existing == null)
                },
                enabled = valid,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Enregistrer") }
        }
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer ce dossier ?") },
            text = { Text("Le dossier « ${existing.raison} », ses factures et leurs pièces seront supprimés du téléphone.") },
            confirmButton = {
                TextButton(onClick = {
                    store.deleteDossier(existing.id)
                    confirmDelete = false
                    onDeleted()
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } },
        )
    }
}

/** 0.19 → « 19 » */
private fun pct(r: BigDecimal): String = r.movePointRight(2).stripTrailingZeros().toPlainString().replace('.', ',')

/** « 19 » → 0.19 */
private fun rate(s: String): BigDecimal? = Money.parseInput(s)?.movePointLeft(2)?.stripTrailingZeros()
