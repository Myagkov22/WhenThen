package com.myagkov.whenthen.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.myagkov.whenthen.Nav
import com.myagkov.whenthen.R
import com.myagkov.whenthen.Screen
import com.myagkov.whenthen.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class Launchable(val pkg: String, val label: String, val icon: ImageBitmap?)

@Composable
fun AppScreen(nav: Nav) {
    val context = LocalContext.current
    val apps by produceState<List<Launchable>?>(null) {
        value = withContext(Dispatchers.IO) { load(context) }
    }
    var query by remember { mutableStateOf("") }

    Page(title = tr(R.string.which_app), onBack = { nav.back() }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(16.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(tr(R.string.search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }
            if (apps == null) item { Hint(tr(R.string.loading_list)) }
            items(
                apps.orEmpty().filter { it.label.contains(query.trim(), ignoreCase = true) },
                key = { it.pkg },
            ) { app ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            nav.draft = nav.draft.copy(appPackage = app.pkg, appLabel = app.label)
                            nav.screen = Screen.EDIT
                        }
                        .heightIn(min = 60.dp)
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    app.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(40.dp)) }
                    Text(app.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

private fun load(context: Context): List<Launchable> {
    val manager = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return manager.queryIntentActivities(intent, 0)
        .distinctBy { it.activityInfo.packageName }
        .filter { it.activityInfo.packageName != context.packageName }
        .map {
            Launchable(
                it.activityInfo.packageName,
                it.loadLabel(manager).toString(),
                runCatching { it.loadIcon(manager).toBitmap(96, 96).asImageBitmap() }.getOrNull(),
            )
        }
        .sortedBy { it.label.lowercase() }
}
