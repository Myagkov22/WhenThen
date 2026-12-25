package com.myagkov.whenthen.ui

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.myagkov.whenthen.MainActivity
import com.myagkov.whenthen.R
import com.myagkov.whenthen.data.Backup
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.dateTimeText
import com.myagkov.whenthen.event.Notifier
import com.myagkov.whenthen.event.Triggers
import com.myagkov.whenthen.tr
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Збереження налаштувань у файл і відновлення з нього. Де лежить файл, вибирає людина. */
@Composable
fun BackupPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<Backup?>(null) }
    fun toast(id: Int) = Toast.makeText(context, tr(id), Toast.LENGTH_LONG).show()

    // Файл може лежати на Google Диску, тож читаємо й пишемо не в головному потоці.
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val text = Backup.current(System.currentTimeMillis()).toText()
            scope.launch {
                val ok = withContext(Dispatchers.IO) { write(context, uri, text) }
                toast(if (ok) R.string.backup_saved else R.string.backup_failed)
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) { read(context, uri) }
                found = text?.let(Backup::parse)
                if (found == null) toast(R.string.backup_bad)
            }
        }
    }

    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Hint(tr(R.string.backup_hint))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        runCatching { save.launch("WhenThen ${LocalDate.now()}.json") }
                            .onFailure { toast(R.string.backup_failed) }
                    }
                ) { Text(tr(R.string.backup_save)) }
                TextButton(
                    // Тип файла різні сховища називають по-різному, тому показуємо всі.
                    onClick = {
                        runCatching { open.launch(arrayOf("*/*")) }.onFailure { toast(R.string.backup_bad) }
                    }
                ) { Text(tr(R.string.backup_restore)) }
            }
        }
    }

    found?.let { backup ->
        Confirm(
            title = tr(R.string.restore_q),
            text = tr(
                R.string.restore_text,
                dateTimeText(backup.savedAt),
                backup.rules.size.toString(),
                backup.places.size.toString(),
                backup.cars.size.toString(),
            ),
            yes = tr(R.string.backup_restore),
            onYes = {
                found = null
                Store.rules.forEach { Notifier.cancel(context, it.id) }
                Store.restore(backup)
                Triggers.sync(context)
                toast(R.string.backup_restored)
                (context as? MainActivity)?.applyTheme()
            },
            onNo = { found = null },
        )
    }
}

private const val LIMIT = 5_000_000L

private fun write(context: Context, uri: Uri, text: String): Boolean = runCatching {
    // "wt": коротша копія має повністю замінити довшу в тому самому файлі.
    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
}.isSuccess

private fun read(context: Context, uri: Uri): String? = runCatching {
    val size = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0
    require(size <= LIMIT)
    context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
}.getOrNull()
