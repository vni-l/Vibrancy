package com.vibrancy.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MobileSettings(
    state: NotesState,
    physical: Boolean,
    onStorage: () -> Unit,
    onBack: () -> Unit,
    onProfile: () -> Unit,
    onTheme: (Boolean) -> Unit,
    onImport: () -> Unit,
    onRestore: () -> Unit,
    onExportPage: () -> Unit,
    onExportAll: (CollectionFormat) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var choosingSpace by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    if (choosingSpace) {
        fun choose(format: CollectionFormat) {
            choosingSpace = false
            onExportAll(format)
        }
        AlertDialog(
            onDismissRequest = { choosingSpace = false },
            title = { Text("Exportar espaço Vibrancy") },
            text = { Text("Use Vibrancy.me para levar os vínculos confirmados. O ZIP antigo mantém os arquivos, mas perde vínculos de notas com nomes livres.") },
            confirmButton = { TextButton({ choose(CollectionFormat.Space) }) { Text("Vibrancy.me") } },
            dismissButton = { TextButton({ choose(CollectionFormat.Legacy) }) { Text("ZIP antigo") } },
        )
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Ajustes") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        painterResource(R.drawable.ic_tour_next),
                        contentDescription = "Voltar",
                        modifier = Modifier.rotate(180f),
                    )
                }
            },
        )
    }) { insets ->
        Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 580.dp).fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                SettingsSection("Perfil") {
                    SettingsAction(
                        "Editar nome, foto e cor de fundo",
                        state.workspaceName,
                        onClick = onProfile,
                        leading = { WorkspaceAvatar(state.workspacePhoto, state.workspaceName, Modifier.size(42.dp)) },
                    )
                }
                SettingsSection("Aparência") {
                    val selection = SegmentedButtonDefaults.colors(
                        activeContainerColor = colors.secondaryContainer,
                        activeContentColor = colors.onSecondaryContainer,
                        activeBorderColor = colors.secondaryContainer,
                    )
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        SegmentedButton(!state.dark, { onTheme(false) }, SegmentedButtonDefaults.itemShape(0, 2), colors = selection) {
                            Text("Claro")
                        }
                        SegmentedButton(state.dark, { onTheme(true) }, SegmentedButtonDefaults.itemShape(1, 2), colors = selection) {
                            Text("Escuro")
                        }
                    }
                }
                SettingsSection("Arquivos") {
                    SettingsAction("Importar Markdown", "Criar uma nova nota a partir de um arquivo", enabled = !state.busy, onClick = onImport)
                    HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
                    if (state.location != null) {
                        SettingsAction("Restaurar ou importar", "Conferir um espaço .me ou uma coleção ZIP", enabled = !state.busy, onClick = onRestore)
                        HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
                    }
                    if (state.notes.isNotEmpty()) {
                        SettingsAction("Exportar uma nota", if (physical) "ZIP com Markdown e imagens" else "Salvar uma cópia em Markdown", onClick = onExportPage)
                        HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
                    }
                    if (state.location != null || state.notes.isNotEmpty()) {
                        if (physical) SettingsAction("Exportar espaço", "ZIP de até 1 GiB com notas, pastas e imagens",
                            enabled = !state.busy, onClick = { onExportAll(CollectionFormat.Legacy) })
                        else {
                        SettingsAction("Exportar espaço Vibrancy", "Leve seu espaço para outra instalação com Vibrancy.me", enabled = !state.busy, onClick = { choosingSpace = true })
                        HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
                        SettingsAction("Exportar meu conhecimento", "Você, para sempre. Use suas notas onde quiser com você-para-sempre.zip", enabled = !state.busy, onClick = { onExportAll(CollectionFormat.Portable) })
                        HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
                    }
                    }
                    SettingsAction("Armazenamento", state.location?.let { "$it · Acesso autorizado" } ?: "Selecionar pasta raiz",
                        enabled = !state.busy && !state.indexing, onClick = onStorage)
                }
                Column(
                    Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "Versão ${stringResource(R.string.app_version)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        "por EmMe",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant.copy(alpha = 0.55f),
                    )
                }
            }
        }
    }

}

@Composable
internal fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(22.dp),
        ) {
            Column(Modifier.padding(vertical = 4.dp), content = content)
        }
    }
}

@Composable
internal fun SettingsAction(
    title: String,
    detail: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    Surface(onClick = onClick, enabled = enabled, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.invoke()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                painterResource(R.drawable.ic_tour_next),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
