@file:OptIn(ExperimentalMaterial3Api::class)

package app.cajscanne.ui

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.cajscanne.core.CajRules
import app.cajscanne.core.Facture
import app.cajscanne.core.InvoiceType
import app.cajscanne.core.Keys
import app.cajscanne.core.Money
import app.cajscanne.data.Pieces
import app.cajscanne.data.Processor
import app.cajscanne.data.Store
import app.cajscanne.ui.theme.StatusOk
import com.google.mlkit.vision.documentscanner.GmsDocumentScanner
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class Show(val label: String) { TOUTES("Toutes"), A_EXPORTER("À exporter"), A_VERIFIER("À vérifier"), ERREURS("Erreurs"), EXPORTEES("Exportées") }

private class PendingScan(val pages: List<Uri>, val pdf: Uri?)

@Composable
fun DossierScreen(
    dossierId: String,
    onBack: () -> Unit,
    onOpenFacture: (String) -> Unit,
    onEdit: () -> Unit,
    onExport: (InvoiceType) -> Unit,
) {
    val context = LocalContext.current
    val store = remember { Store.get(context) }
    val version by rememberStoreVersion()
    val dossier = remember(version) { store.dossier(dossierId) }
    if (dossier == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    var tab by rememberSaveable { mutableStateOf(0) }
    val type = if (tab == 0) InvoiceType.ACHAT else InvoiceType.VENTE
    var show by rememberSaveable { mutableStateOf(Show.TOUTES) }
    var pending by remember { mutableStateOf<PendingScan?>(null) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var photoFile by remember { mutableStateOf<File?>(null) }

    val all = remember(version) { store.factures(dossierId) }
    val params = remember(dossier) { CajRules.Params.of(dossier) }
    val computed = remember(all, dossier) {
        all.groupBy { it.type }.flatMap { (_, list) ->
            CajRules.computeBatch(list.filter { !it.reading }.sortedBy { it.createdAt }, params, dossier.comptes)
        }.associateBy { it.facture.id }
    }
    val list = all.filter { it.type == type }
        .filter { f ->
            val c = computed[f.id]
            when (show) {
                Show.TOUTES -> true
                Show.A_EXPORTER -> f.exportedAt == null
                Show.A_VERIFIER -> c?.st == 1
                Show.ERREURS -> c?.st == 2
                Show.EXPORTEES -> f.exportedAt != null
            }
        }
        .sortedWith(compareByDescending<Facture> { it.reading }.thenByDescending { it.createdAt })

    // --- Scanner (détection des bords, recadrage, filtres) ---
    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val result = GmsDocumentScanningResult.fromActivityResultIntent(res.data)
            val pages = result?.pages?.map { it.imageUri }.orEmpty()
            val pdf = result?.pdf?.uri
            when {
                pages.size > 1 -> pending = PendingScan(pages, pdf)
                pages.size == 1 -> Processor.importScan(context, dossierId, type, pages, pdf, onePerPage = false)
            }
        }
    }
    // --- Repli : appareil photo du téléphone ---
    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = photoFile
        if (ok && f != null && f.length() > 0) {
            Processor.importFiles(context, dossierId, type, listOf(Uri.fromFile(f)))
        }
    }
    // --- Import de PDF ou d'images ---
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) Processor.importFiles(context, dossierId, type, uris)
    }

    fun startScan() {
        val activity = context as? Activity ?: return
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(30)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG, GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        val scanner: GmsDocumentScanner = GmsDocumentScanning.getClient(options)
        scanner.getStartScanIntent(activity)
            .addOnSuccessListener { sender -> scanLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
            .addOnFailureListener { e -> scanError = e.message ?: "scanner indisponible" }
    }

    fun takePhoto() {
        val dir = File(context.cacheDir, "photos").apply { mkdirs() }
        val f = File(dir, "photo_${System.currentTimeMillis()}.jpg")
        photoFile = f
        photoLauncher.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", f))
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(dossier.raison, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Exercice ${dossier.exercice}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour") } },
                    actions = {
                        IconButton(onClick = { onExport(type) }) { Icon(Icons.Filled.TableChart, contentDescription = "Exporter vers CAJ COMPTA") }
                        IconButton(onClick = onEdit) { Icon(Icons.Filled.Settings, contentDescription = "Paramètres du dossier") }
                    },
                )
                TabRow(selectedTabIndex = tab) {
                    listOf(InvoiceType.ACHAT, InvoiceType.VENTE).forEachIndexed { i, t ->
                        val n = all.count { it.type == t }
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text("${if (t == InvoiceType.ACHAT) "Achats" else "Ventes"} ($n)") })
                    }
                }
            }
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallFloatingActionButton(onClick = { importLauncher.launch(arrayOf("application/pdf", "image/*")) }) {
                    Icon(Icons.Filled.FileUpload, contentDescription = "Importer des PDF ou des photos")
                }
                ExtendedFloatingActionButton(
                    onClick = { startScan() },
                    icon = { Icon(Icons.Filled.DocumentScanner, contentDescription = null) },
                    text = { Text(if (type == InvoiceType.ACHAT) "Scanner un achat" else "Scanner une vente") },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Show.entries.forEach { s ->
                    FilterChip(selected = show == s, onClick = { show = s }, label = { Text(s.label) })
                }
            }
            val waiting = all.filter { it.type == type && it.exportedAt == null && !it.reading }
            if (waiting.isNotEmpty()) {
                val ttc = waiting.mapNotNull { computed[it.id]?.ttc }.fold(java.math.BigDecimal.ZERO) { a, b -> a + b }
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${waiting.size} à exporter · TTC ${Money.fmt(ttc)} DT",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onExport(type) }) { Text("Exporter") }
                    }
                }
            }
            if (list.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (show == Show.TOUTES) "Aucune facture d'${if (type == InvoiceType.ACHAT) "achat" else "vente"}.\nTouchez « Scanner » ou importez un PDF." else "Aucune facture dans ce filtre.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 160.dp)) {
                    items(list, key = { it.id }) { f ->
                        FactureRow(f, computed[f.id], onClick = { onOpenFacture(f.id) })
                    }
                }
            }
        }
    }

    pending?.let { p ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("${p.pages.size} pages scannées") },
            text = { Text("S'agit-il d'une seule facture de ${p.pages.size} pages, ou d'une facture par page ?") },
            confirmButton = {
                TextButton(onClick = {
                    Processor.importScan(context, dossierId, type, p.pages, p.pdf, onePerPage = true)
                    pending = null
                }) { Text("Une facture par page") }
            },
            dismissButton = {
                TextButton(onClick = {
                    Processor.importScan(context, dossierId, type, p.pages, p.pdf, onePerPage = false)
                    pending = null
                }) { Text("Une seule facture") }
            },
        )
    }

    scanError?.let { msg ->
        AlertDialog(
            onDismissRequest = { scanError = null },
            title = { Text("Scanner indisponible") },
            text = {
                Text("Le scanner de documents de Google n'a pas pu s'ouvrir ($msg). Il demande les services Google Play à jour. Vous pouvez prendre une simple photo à la place.")
            },
            confirmButton = {
                TextButton(onClick = { scanError = null; takePhoto() }) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Prendre une photo")
                }
            },
            dismissButton = { TextButton(onClick = { scanError = null }) { Text("Fermer") } },
        )
    }
}

@Composable
private fun FactureRow(f: Facture, c: CajRules.Computed?, onClick: () -> Unit) {
    val context = LocalContext.current
    var thumb by remember(f.pages.firstOrNull()) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(f.pages.firstOrNull()) {
        thumb = withContext(Dispatchers.IO) {
            f.pages.firstOrNull()?.let { Pieces.thumbnail(File(it), 200)?.asImageBitmap() }
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(width = 48.dp, height = 64.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            thumb?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (f.reading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Lecture de la facture…", style = MaterialTheme.typography.bodyMedium)
                }
                Text(f.fichier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(
                    f.tiers.ifBlank { "Tiers à saisir" },
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(f.date.ifBlank { "sans date" }, f.numero.ifBlank { "sans n°" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (c != null && c.notes.isNotEmpty() && c.st > 0) {
                    Text(c.notes.first(), style = MaterialTheme.typography.bodySmall, color = statusColor(c.st), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        if (!f.reading && c != null) {
            Column(horizontalAlignment = Alignment.End) {
                Text("${Money.fmt(c.ttc)}", style = MaterialTheme.typography.titleSmall)
                if (f.exportedAt != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusOk, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Exportée", style = MaterialTheme.typography.labelSmall, color = StatusOk)
                    }
                } else {
                    StatusChip(c.statut, statusColor(c.st))
                }
            }
        }
    }
}

/** Clé pour retrouver un doublon dans la liste (même tiers et même n°). */
internal fun dupKey(f: Facture) = Keys.norm(f.tiers) to Keys.nnum(f.numero)
