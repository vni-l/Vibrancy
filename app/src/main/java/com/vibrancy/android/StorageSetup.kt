package com.vibrancy.android

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun StorageSetup(state: NotesState, model: NotesViewModel) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("Vibrancy") }
    var migrate by rememberSaveable { mutableStateOf(state.legacy) }
    var waiting by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        waiting = false
        val data = result.data?.takeIf { result.resultCode == Activity.RESULT_OK }
        model.selectTree(data?.data, data?.flags ?: 0, if (creating) name.trim() else null, migrate)
    }
    val enabled = !state.storageBusy && !waiting
    val canLeave = !state.storageFailure && (state.location != null || state.legacy)
    fun choose() {
        waiting = true
        picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(Intent.EXTRA_LOCAL_ONLY, true))
    }
    BackHandler(creating || canLeave || !enabled) {
        if (enabled) {
            if (creating) creating = false else if (canLeave) model.storageScreen(false)
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { VibrancyBrand() }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
                    Text(if (state.storageFailure) "Vamos recuperar o acesso?" else "Onde vivem suas ideias?",
                        style = MaterialTheme.typography.headlineMedium)
                    Text(when {
                        creating -> "Escolha onde criar a nova pasta. O Android pedirá acesso à pasta que vai contê-la."
                        state.storageFailure -> "Selecione novamente a pasta original ou escolha outra. Os arquivos ficam onde estão."
                        state.legacy -> "Suas notas estão no espaço privado do app. Você pode copiá-las para uma pasta do aparelho e manter os originais."
                        state.location != null -> "Pasta atual · ${state.location} · Acesso autorizado. Trocar de pasta não move nem copia arquivos."
                        else -> "Escolha uma pasta no aparelho. Suas notas continuam sendo suas, mesmo sem o Vibrancy."
                    }, style = MaterialTheme.typography.bodyLarge)
                    if (state.legacy) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(migrate, { migrate = it }, enabled = enabled)
                            Text("Copiar e verificar minhas notas e imagens")
                        }
                        if (!migrate) Text("A pasta será ativada sem copiar os arquivos privados.")
                    }
                    if (creating) OutlinedTextField(name, { name = it }, label = { Text("Nome da pasta") },
                        singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth())
                    if (!enabled) LinearProgressIndicator(Modifier.fillMaxWidth())
                    state.storageMessage?.let { Text(it, color = if (enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
                    Button(onClick = { if (creating) choose() else creating = true },
                        enabled = enabled && (!creating || name.isNotBlank()), modifier = Modifier.fillMaxWidth()) {
                        Text(if (creating) "Escolher onde criar" else "Criar uma pasta")
                    }
                    OutlinedButton(onClick = { if (creating) creating = false else choose() },
                        enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                        Text(if (creating) "Voltar" else "Selecionar pasta existente")
                    }
                    if (canLeave && !creating) TextButton({ model.storageScreen(false) }, enabled = enabled) {
                        Text(if (state.legacy) "Continuar no espaço privado" else "Voltar")
                    }
                    Text("Arquivos Markdown locais, sem conta ou nuvem.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
