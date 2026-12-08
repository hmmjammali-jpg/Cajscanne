package app.cajscanne.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.cajscanne.data.Exporter
import app.cajscanne.data.Store
import app.cajscanne.ui.theme.StatusCheck
import app.cajscanne.ui.theme.StatusError
import app.cajscanne.ui.theme.StatusOk
import java.io.File

/** Numéro de version du stockage : change à chaque enregistrement (pour recharger les écrans). */
@Composable
fun rememberStoreVersion(): State<Int> {
    val context = LocalContext.current
    val store = remember { Store.get(context) }
    val version = remember { mutableIntStateOf(0) }
    DisposableEffect(store) {
        val l: () -> Unit = { version.intValue++ }
        store.addListener(l)
        onDispose { store.removeListener(l) }
    }
    return version
}

@Composable
fun OnResume(block: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(block)
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) current() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}

fun statusColor(st: Int): Color = when (st) {
    0 -> StatusOk
    1 -> StatusCheck
    else -> StatusError
}

@Composable
fun StatusChip(label: String, color: Color, modifier: Modifier = Modifier) {
    AssistChip(
        onClick = {},
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = color.copy(alpha = 0.14f),
            labelColor = color,
        ),
        border = null,
        modifier = modifier.padding(0.dp),
    )
}

fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

fun Context.safeStart(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        toast("Aucune application ne peut ouvrir ce fichier")
    }
}

fun Context.fileUri(f: File) = FileProvider.getUriForFile(this, "$packageName.files", f)

/** Partage d'un ou plusieurs fichiers (WhatsApp, e-mail, Drive…). */
fun Context.shareFiles(files: List<File>, subject: String) {
    if (files.isEmpty()) return
    val uris = ArrayList(files.map { fileUri(it) })
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).setType(Exporter.mime(files.first())).putExtra(Intent.EXTRA_STREAM, uris.first())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    }
    intent.putExtra(Intent.EXTRA_SUBJECT, subject).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    safeStart(Intent.createChooser(intent, "Partager"))
}

fun Context.openFile(f: File) {
    safeStart(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(fileUri(f), Exporter.mime(f))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    )
}
