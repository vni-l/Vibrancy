package com.vibrancy.android

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

@Composable
internal fun WorkspaceAvatar(photo: Bitmap?, name: String, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            val image = remember(photo) { photo.asImageBitmap() }
            Image(image, contentDescription = "Foto de perfil",
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(name.trim().firstOrNull()?.uppercase() ?: "N",
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
internal fun WorkspaceSetup(
    state: NotesState,
    choosePhoto: () -> Unit,
    selectedTone: BackgroundTone,
    selectTone: (BackgroundTone) -> Unit,
    finish: (String) -> Unit,
    cancel: (() -> Unit)?,
) {
    val features = WelcomeFeature.entries
    val firstSetup = cancel == null
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf(state.workspaceName) }
    val colors = MaterialTheme.colorScheme
    BackHandler(enabled = !firstSetup || step > 0) {
        if (firstSetup) step-- else cancel?.invoke()
    }

    Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
                if (firstSetup) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (step > 0) {
                            IconButton(onClick = { step-- }) {
                                Icon(
                                    painterResource(R.drawable.ic_tour_next),
                                    contentDescription = "Voltar uma etapa",
                                    modifier = Modifier.rotate(180f),
                                )
                            }
                        }
                        VibrancyBrand()
                    }
                }

                AnimatedContent(
                    targetState = if (firstSetup) step else features.size,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = {
                        val direction = if (targetState > initialState) 1 else -1
                        (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { direction * it / 8 })
                            .togetherWith(fadeOut(tween(140)))
                    },
                    label = "Apresentação do Vibrancy",
                ) { page ->
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                    ) {
                        val feature = features.getOrNull(page)
                        if (feature != null) {
                            WelcomeFeaturePage(feature)
                        } else {
                            Text("Seu perfil", style = MaterialTheme.typography.headlineMedium)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                WorkspaceAvatar(state.workspacePhoto, name, Modifier.size(64.dp))
                                TextButton(onClick = choosePhoto, enabled = !state.loadingPhoto) {
                                    Text(
                                        when {
                                            state.loadingPhoto -> "Preparando foto…"
                                            state.workspacePhoto == null -> "Escolher foto"
                                            else -> "Trocar foto"
                                        },
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = name,
                                onValueChange = { if (it.length <= 60) name = it },
                                label = { Text("Nome") },
                                placeholder = { Text("Meu perfil") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            )
                            var choosingTone by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { choosingTone = true }) {
                                    Text("Cor de fundo · ${selectedTone.label}")
                                }
                                DropdownMenu(expanded = choosingTone, onDismissRequest = { choosingTone = false }) {
                                    for (tone in BackgroundTone.entries) {
                                        DropdownMenuItem(
                                            text = { Text(tone.label) },
                                            leadingIcon = {
                                                Surface(shape = CircleShape, color = tone.background(state.dark),
                                                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant),
                                                    modifier = Modifier.size(24.dp)) {}
                                            },
                                            onClick = { selectTone(tone); choosingTone = false },
                                        )
                                    }
                                }
                            }
                            if (firstSetup) {
                                val secondary = colors.onSurfaceVariant.copy(alpha = 0.72f)
                                Text(
                                    "Você pode alterar novamente depois através dos Ajustes",
                                    color = secondary,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    "Feito com <3",
                                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp),
                                    color = secondary,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                            Button(
                                onClick = { finish(name) },
                                enabled = !state.loadingPhoto,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (firstSetup) "Ir para seu espaço pessoal" else "Salvar perfil")
                            }
                            if (cancel != null) TextButton(onClick = cancel) { Text("Voltar") }
                        }
                    }
                }

                if (firstSetup && step < features.size) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${step + 1} de ${features.size + 1}",
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        FilledIconButton(onClick = { if (step < features.size) step++ }) {
                            Icon(painterResource(R.drawable.ic_tour_next), contentDescription = "Próxima etapa")
                        }
                    }
                }
            }
        }
    }
}
