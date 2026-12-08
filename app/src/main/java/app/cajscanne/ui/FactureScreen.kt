@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.cajscanne.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.cajscanne.core.CajRules
import app.cajscanne.core.ChargeAccounts
import app.cajscanne.core.Facture
import app.cajscanne.core.InvoiceType
import app.cajscanne.core.Keys
import app.cajscanne.core.Money
import app.cajscanne.data.Pieces
import app.cajscanne.data.Processor
import app.cajscanne.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.math.BigDecimal

/** Champs montants modifiables : clé, libellé. */
private val AMOUNT_FIELDS_ACHAT = listOf(
    "ht7" to "HT 7 %", "ht13" to "HT 13 %", "ht19" to "HT 19 %",
    "tva7" to "TVA 7 % lue", "tva13" to "TVA 13 % lue", "tva19" to "TVA 19 % lue",
    "exonere" to "Exonéré", "fodec" to "FODEC lu", "timbre" to "Timbre", "ttc" to "TTC lu",
)
private val AMOUNT_FIELDS_VENTE = listOf(
    "ht7" to "HT 7 %", "ht13" to "HT 13 %", "ht19" to "HT 19 %",
    "tva7" to "TVA 7 % lue", "tva13" to "TVA 13 % lue", "tva19" to "TVA 19 % lue",
    "exonere" to "Exonéré", "export" to "Export", "suspension" to "Suspension",
    "fodec" to "FODEC lu", "timbre" to "Timbre lu", "ttc" to "TTC lu",
)

private fun amountOf(f: Facture, k: String): BigDecimal? = when (k) {
    "ht7" -> f.ht7; "ht13" -> f.ht13; "ht19" -> f.ht19
    "tva7" -> f.tva7; "tva13" -> f.tva13; "tva19" -> f.tva19
    "exonere" -> f.exonere; "export" -> f.export; "suspension" -> f.suspension
    "fodec" -> f.fodec; "timbre" -> f.timbre; "ttc" -> f.ttc
    else -> null
}

private fun withAmount(f: Facture, k: String, v: BigDecimal?): Facture = when (k) {
    "ht7" -> f.copy(ht7 = v); "ht13" -> f.copy(ht13 = v); "ht19" -> f.copy(ht19 = v)
    "tva7" -> f.copy(tva7 = v); "tva13" -> f.copy(tva13 = v); "tva19" -> f.copy(tva19 = v)
    "exonere" -> f.copy(exonere = v); "export" -> f.copy(export = v); "suspension" -> f.copy(suspension = v)
    "fodec" -> f.copy(fodec = v); "timbre" -> f.copy(timbre = v); "ttc" -> f.copy(ttc = v)
    else -> f
}

@Composable
fun FactureScreen(dossierId: String, factureId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { Store.get(context) }
    val version by rememberStoreVersion()
    val stored = remember(version) { store.facture(dossierId, factureId) }
    val dossier = remember(version) { store.dossier(dossierId) }
    if (stored == null || dossier == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    if (stored.reading) {
        ReadingScreen(stored, onBack)
        return
    }

    // Brouillon local : les champs texte gardent la saisie en cours (ex. « 12, »).
    var draft by remember(stored.id, stored.ocrText, stored.reading) { mutableStateOf(stored) }
    val texts = remember(stored.id, stored.ocrText, stored.reading) {
        mutableStateMapOf<String, String>().apply {
            (AMOUNT_FIELDS_VENTE + AMOUNT_FIELDS_ACHAT).forEach { (k, _) -> put(k, Money.toInput(amountOf(stored, k))) }
        }
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmReread by remember { mutableStateOf(false) }
    var zoomPage by remember { mutableStateOf<Int?>(null) }
    var showText by remember { mutableStateOf(false) }

    // Enregistrement automatique, 0,6 s après la dernière modification.
    LaunchedEffect(draft) {
        if (draft != stored) {
            delay(600)
            store.saveFacture(draft)
        }
    }

    fun saveNow() {
        if (draft != stored) store.saveFacture(draft)
    }

    /** Compte validé par l'utilisateur : retenu pour ce fournisseur dans le dossier. */
    fun validateCompte(compte: String) {
        draft = draft.copy(compte = compte, comptePropose = false)
        val key = Keys.norm(draft.tiers)
        if (key.isNotEmpty() && compte.isNotBlank()) {
            store.saveDossier(dossier.copy(comptes = dossier.comptes + (key to compte)))
        }
    }

    val p = remember(dossier) { CajRules.Params.of(dossier) }
    val others = remember(version) {
        store.factures(dossierId).filter { it.id != stored.id && it.type == draft.type && it.tiers.isNotBlank() && it.numero.isNotBlank() }
            .associate { dupKey(it) to "la pièce « ${it.fichier} »" }
    }
    val c = CajRules.computeBatch(listOf(draft), p, dossier.comptes, others).first()
    val vente = draft.type == InvoiceType.VENTE

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(draft.tiers.ifBlank { "Facture" }, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = { saveNow(); onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour") }
                },
                actions = {
                    IconButton(onClick = {
                        stored.pdf?.let { pdf -> context.shareFiles(listOf(File(pdf)), draft.tiers.ifBlank { draft.fichier }) }
                    }) { Icon(Icons.Filled.Share, contentDescription = "Partager la pièce") }
                    IconButton(onClick = { confirmReread = true }) { Icon(Icons.Filled.Refresh, contentDescription = "Relire la facture") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Supprimer") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            // ---------------------------------------------------- pièce
            if (stored.pages.isNotEmpty()) {
                val pager = rememberPagerState { stored.pages.size }
                HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().height(260.dp)) { i ->
                    PageImage(File(stored.pages[i]), maxSide = 1200, modifier = Modifier.fillMaxSize().clickable { zoomPage = i })
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Page ${pager.currentPage + 1} / ${stored.pages.size} · touchez pour agrandir",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    stored.pdf?.let { pdf ->
                        TextButton(onClick = { context.openFile(File(pdf)) }) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("PDF")
                        }
                    }
                }
            }

            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // ------------------------------------------------ statut
                Card(colors = CardDefaults.cardColors(containerColor = statusColor(c.st).copy(alpha = 0.10f)), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c.statut, color = statusColor(c.st), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("TTC calculé ${Money.fmt(c.ttc)}", style = MaterialTheme.typography.titleSmall)
                        }
                        (c.notes + draft.readNotes.map { "lecture : $it" }).forEach {
                            Text("• $it", style = MaterialTheme.typography.bodySmall)
                        }
                        if (draft.exportedAt != null) {
                            Text("Déjà exportée vers CAJ COMPTA", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    InvoiceType.entries.forEachIndexed { i, t ->
                        SegmentedButton(
                            selected = draft.type == t,
                            onClick = { draft = draft.copy(type = t) },
                            shape = SegmentedButtonDefaults.itemShape(i, InvoiceType.entries.size),
                        ) { Text(t.label) }
                    }
                }

                // ------------------------------------------------ identification
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draft.date, onValueChange = { draft = draft.copy(date = it) },
                        label = { Text("Date") }, placeholder = { Text("JJ/MM/AAAA") }, singleLine = true,
                        isError = c.date == null, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    OutlinedTextField(
                        value = draft.numero, onValueChange = { draft = draft.copy(numero = it) },
                        label = { Text("N° facture") }, singleLine = true, modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = draft.tiers, onValueChange = { draft = draft.copy(tiers = it) },
                    label = { Text(if (vente) "Client" else "Fournisseur") }, singleLine = true,
                    isError = draft.tiers.isBlank(), modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
                OutlinedTextField(
                    value = draft.mf, onValueChange = { draft = draft.copy(mf = it.uppercase()) },
                    label = { Text("MF ${if (vente) "du client" else "du fournisseur"}") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
                if (!vente) {
                    CompteField(
                        value = draft.compte,
                        propose = draft.comptePropose,
                        known = dossier.comptes[Keys.norm(draft.tiers)],
                        onChange = { validateCompte(it) },
                    )
                }

                // ------------------------------------------------ montants
                Text("Montants (DT)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    if (vente) "Ventes : HT sans le FODEC (calculé selon le dossier)." else "Achats : base HT = HT + FODEC, comme dans le classeur.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val fields = if (vente) AMOUNT_FIELDS_VENTE else AMOUNT_FIELDS_ACHAT
                fields.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (k, label) ->
                            OutlinedTextField(
                                value = texts[k].orEmpty(),
                                onValueChange = { v ->
                                    texts[k] = v
                                    draft = withAmount(draft, k, Money.parseInput(v))
                                },
                                label = { Text(label, maxLines = 1) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (vente) {
                    ListItem(
                        headlineContent = { Text("Sans timbre") },
                        supportingContent = { Text("Facture exonérée du droit de timbre") },
                        trailingContent = { Switch(checked = draft.sansTimbre, onCheckedChange = { draft = draft.copy(sansTimbre = it) }) },
                    )
                }

                // ------------------------------------------------ calcul du classeur
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Calcul du classeur", style = MaterialTheme.typography.titleSmall)
                        SumLine("HT", c.ht)
                        if (vente && c.fodec.signum() != 0) SumLine("FODEC", c.fodec)
                        SumLine("TVA calculée", c.tva)
                        if (c.exonere.signum() != 0) SumLine("Exonéré", c.exonere)
                        if (c.export.signum() != 0) SumLine("Export", c.export)
                        if (c.suspension.signum() != 0) SumLine("Suspension", c.suspension)
                        if (c.timbre.signum() != 0) SumLine("Timbre", c.timbre)
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        SumLine("TTC calculé", c.ttc, bold = true)
                        c.ttcLu?.let { SumLine("TTC lu", it) }
                        c.ecart?.takeIf { it.signum() != 0 }?.let { SumLine("Écart", it, color = statusColor(2)) }
                    }
                }

                OutlinedTextField(
                    value = draft.note, onValueChange = { draft = draft.copy(note = it) },
                    label = { Text("Note (reprise dans le fichier de contrôle)") },
                    modifier = Modifier.fillMaxWidth(), minLines = 2,
                )

                // ------------------------------------------------ texte lu
                TextButton(onClick = { showText = !showText }) {
                    Icon(if (showText) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Texte lu par l'OCR")
                }
                if (showText) {
                    SelectionContainer {
                        Text(
                            draft.ocrText.ifBlank { "(aucun texte)" },
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp),
                        )
                    }
                }
                Text(
                    "Pièce : ${draft.fichier}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    zoomPage?.let { i ->
        ZoomDialog(File(stored.pages[i]), onDismiss = { zoomPage = null })
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer cette facture ?") },
            text = { Text("La facture et sa pièce scannée seront supprimées du téléphone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    store.deleteFacture(stored)
                    onBack()
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } },
        )
    }
    if (confirmReread) {
        AlertDialog(
            onDismissRequest = { confirmReread = false },
            title = { Text("Relire la facture ?") },
            text = { Text("Les champs seront remplacés par une nouvelle lecture de la pièce.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReread = false
                    Processor.reread(context, dossierId, factureId)
                }) { Text("Relire") }
            },
            dismissButton = { TextButton(onClick = { confirmReread = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun SumLine(label: String, v: BigDecimal, bold: Boolean = false, color: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), fontWeight = if (bold) FontWeight.Bold else null, color = color)
        Text(Money.fmt(v), fontWeight = if (bold) FontWeight.Bold else null, color = color)
    }
}

@Composable
private fun CompteField(value: String, propose: Boolean, known: String?, onChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var text by remember(value) { mutableStateOf(value) }
    Column {
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = text,
                onValueChange = { v ->
                    text = v.filter { it.isDigit() }.take(10)
                    onChange(text)
                },
                label = { Text("Compte de charge") },
                supportingText = {
                    Text(
                        when {
                            known != null -> "Compte habituel de ce fournisseur"
                            propose -> "Proposé : ${ChargeAccounts.LABELS[value] ?: "à valider"} — touchez pour valider"
                            else -> ChargeAccounts.LABELS[value] ?: ""
                        }
                    )
                },
                isError = value.isBlank(),
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryEditable),
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                ChargeAccounts.LABELS.forEach { (code, label) ->
                    DropdownMenuItem(
                        text = { Text("$code — $label") },
                        onClick = {
                            expanded = false
                            text = code
                            onChange(code)
                        },
                    )
                }
            }
        }
        if (propose && value.isNotBlank()) {
            FilledTonalButton(onClick = { onChange(value) }) { Text("Valider le compte $value") }
        }
    }
}

@Composable
fun PageImage(file: File, maxSide: Int, modifier: Modifier = Modifier) {
    var bmp by remember(file.path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file.path) {
        bmp = withContext(Dispatchers.IO) { Pieces.thumbnail(file, maxSide)?.asImageBitmap() }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b == null) CircularProgressIndicator(Modifier.size(24.dp))
        else Image(b, contentDescription = "Page de la facture", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun ZoomDialog(file: File, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            PageImage(
                file, maxSide = 2400,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 6f)
                            offset = if (scale == 1f) Offset.Zero else offset + pan
                        }
                    }
                    .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
            )
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "Fermer", tint = Color.White)
            }
        }
    }
}

@Composable
private fun ReadingScreen(f: Facture, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Lecture en cours") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            f.pages.firstOrNull()?.let {
                PageImage(File(it), maxSide = 900, modifier = Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(12.dp)))
                Spacer(Modifier.height(24.dp))
            }
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text("CajScanne lit la facture sur le téléphone…", style = MaterialTheme.typography.bodyLarge)
        }
    }
}
