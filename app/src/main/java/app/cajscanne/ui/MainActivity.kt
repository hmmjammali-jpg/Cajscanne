package app.cajscanne.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.cajscanne.core.InvoiceType
import app.cajscanne.data.Processor
import app.cajscanne.ui.theme.CajTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) Processor.resumePending(this)
        setContent { CajTheme { AppRoot() } }
    }
}

/** Navigation par pile : écran courant en dernier. Chaque écran est encodé en texte (survit à la rotation). */
@Composable
fun AppRoot() {
    var stack by rememberSaveable { mutableStateOf(listOf("home")) }
    fun push(s: String) { stack = stack + s }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }
    fun replaceTop(s: String) { stack = stack.dropLast(1) + s }
    BackHandler(enabled = stack.size > 1) { pop() }

    val parts = stack.last().split("|")
    when (parts[0]) {
        "home" -> HomeScreen(
            onOpen = { push("dossier|$it") },
            onNew = { push("edit|") },
        )
        "edit" -> DossierEditScreen(
            dossierId = parts.getOrNull(1)?.ifEmpty { null },
            onBack = { pop() },
            onSaved = { id, isNew -> if (isNew) replaceTop("dossier|$id") else pop() },
            onDeleted = { stack = listOf("home") },
        )
        "dossier" -> DossierScreen(
            dossierId = parts[1],
            onBack = { pop() },
            onOpenFacture = { fid -> push("facture|${parts[1]}|$fid") },
            onEdit = { push("edit|${parts[1]}") },
            onExport = { type -> push("export|${parts[1]}|${type.name}") },
        )
        "facture" -> FactureScreen(dossierId = parts[1], factureId = parts[2], onBack = { pop() })
        "export" -> ExportScreen(
            dossierId = parts[1],
            type = InvoiceType.valueOf(parts[2]),
            onBack = { pop() },
        )
        else -> HomeScreen(onOpen = { push("dossier|$it") }, onNew = { push("edit|") })
    }
}
