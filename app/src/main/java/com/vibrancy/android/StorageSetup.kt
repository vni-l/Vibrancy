package com.vibrancy.android

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun StorageSetup(state: NotesState, model: NotesViewModel) {
    val importing = state.zipRoot != null
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importCollection(uri)
    }
    var creating by rememberSaveable(state.zipRoot) { mutableStateOf(importing) }
    var name by rememberSaveable(state.zipRoot) { mutableStateOf(state.zipRoot ?: "Vibrancy") }
    var waiting by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        waiting = false
        val data = result.data?.takeIf { result.resultCode == Activity.RESULT_OK }
        model.selectTree(data?.data, data?.flags ?: 0, if (creating) name.trim() else null)
    }
    val enabled = !state.storageBusy && !waiting
    val canLeave = !state.storageFailure && state.location != null
    fun back() {
        when {
            importing -> model.cancelNewSpace()
            creating -> creating = false
            canLeave -> model.storageScreen(false)
        }
    }
    fun choose() {
        waiting = true
        picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(Intent.EXTRA_LOCAL_ONLY, true))
    }
    if (canLeave && !creating) {
        androidx.activity.compose.BackHandler { if (enabled) back() }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                TextButton({ back() }, enabled = enabled) { Text("Voltar") }
                Text("Armazenamento", style = MaterialTheme.typography.headlineSmall)
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Pasta raiz atual", style = MaterialTheme.typography.labelMedium)
                        Text(state.location.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                SettingsSection("Alterar pasta raiz") {
                    SettingsAction("Criar nova pasta raiz", "Comece do zero. Seus arquivos ficam na pasta atual.",
                        onClick = { creating = true }, enabled = enabled)
                    HorizontalDivider()
                    SettingsAction("Selecionar pasta existente", "Abra as notas e subpastas de outra pasta.",
                        onClick = { choose() }, enabled = enabled)
                }
                state.storageMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (!enabled) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        return
    }
    AlertDialog(
        onDismissRequest = { if (enabled) back() },
        title = { Text(if (importing) "Importar espaço" else if (creating) "Criar pasta raiz" else "Selecionar pasta raiz") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(when {
                    creating -> "Escolha onde criar a pasta que vai guardar suas notas e imagens."
                    state.storageFailure -> "Não foi possível abrir a pasta atual. Selecione a raiz para recuperar o acesso."
                    else -> "Escolha a pasta que contém suas notas e subpastas."
                }, style = MaterialTheme.typography.bodySmall)
                if (creating) OutlinedTextField(name, { name = it }, label = { Text("Nome da pasta") },
                    singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth())
                state.storageMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (!enabled) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!creating) {
                    TextButton({ creating = true }, enabled = enabled) { Text("Criar pasta") }
                    TextButton({ zip.launch(arrayOf("*/*")) }, enabled = enabled) { Text("Importar ZIP ou .me") }
                }
            }
        },
        confirmButton = { TextButton({ choose() }, enabled = enabled && (!creating || name.isNotBlank())) {
            Text(if (creating) "Escolher onde criar" else "Selecionar pasta")
        } },
        dismissButton = { if (creating || canLeave) TextButton({ back() }, enabled = enabled) { Text("Voltar") } }
    )
}
