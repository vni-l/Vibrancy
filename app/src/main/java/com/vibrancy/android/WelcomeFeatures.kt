package com.vibrancy.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal enum class WelcomeFeature(
    val title: String,
    val explanation: String,
    val examples: List<String>,
) {
    Write(
        "Escreva do seu jeito",
        "Digite / para formatar, criar tarefas ou anexar imagens e notas. Toque em um anexo para ver a prévia.",
        listOf("/   Ferramentas", "Negrito    ·    Tarefa", "Imagem    ·    Prévia de nota"),
    ),
    Organize(
        "Organize suas notas",
        "Deslize abaixo da busca para abrir a Biblioteca. Crie pastas e segure uma nota para movê-la. Em Recentes, encontre as últimas notas editadas.",
        listOf("Recentes    ·    Biblioteca", "Nova pasta", "Estudos    ›    Mover para pasta"),
    ),
    Files(
        "Leve suas notas com você",
        "Suas notas ficam neste dispositivo. Use Ajustes para importar Markdown ou exportar uma cópia.",
        listOf("Ajustes", "Importar Markdown", "Exportar meu conhecimento"),
    ),
}

@Composable
internal fun WelcomeFeaturePage(feature: WelcomeFeature) {
    val colors = MaterialTheme.colorScheme
    val progress = remember(feature) { Animatable(0f) }
    LaunchedEffect(feature) { progress.animateTo(1f, tween(580)) }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = colors.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                feature.examples.forEachIndexed { index, example ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (index == 0) colors.primaryContainer else colors.surface,
                        modifier = Modifier.fillMaxWidth().graphicsLayer {
                            val phase = ((progress.value - 0.18f * index) / 0.64f).coerceIn(0f, 1f)
                            alpha = phase
                            translationY = (1f - phase) * 14.dp.toPx()
                        },
                    ) {
                        Text(
                            example,
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            color = if (index == 0) colors.onPrimaryContainer else colors.onSurface,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (index == 0) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
        Text(feature.title, style = MaterialTheme.typography.headlineMedium)
        Text(feature.explanation, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}
