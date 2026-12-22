package com.vibrancy.android

import android.os.Bundle
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable

class MainActivity : ComponentActivity() {
    private val model: NotesViewModel by viewModels()
    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) {
        model.finishExport(it, ::exportResult)
    }
    private val exportArchive = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
        model.finishExport(it, ::exportResult)
    }
    private val exportSpace = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        model.finishExport(it, ::exportResult)
    }
    private val importPage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importPage(uri, ::message)
    }

    private val choosePhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) model.chooseWorkspacePhoto(uri) { message("Não foi possível usar essa foto.") }
    }

    private fun message(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun exportResult(name: String?) {
        message(if (name != null) "Cópia salva em $name" else "Falha ao exportar. Escolha um arquivo novo e confira o espaço disponível.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val session by model.ui.collectAsStateWithLifecycle()
            LaunchedEffect(session.restart) {
                if (session.restart) {
                    session.storageMessage?.let(::message)
                    startActivity(android.content.Intent(this@MainActivity, MainActivity::class.java))
                    finish()
                }
            }
            var partialName by rememberSaveable { mutableStateOf<String?>(null) }
            var warning by rememberSaveable { mutableStateOf("") }
            VibrancyScreen(
                model = model,
                choosePhoto = { choosePhoto.launch("image/*") },
                importPage = { importPage.launch(arrayOf("*/*")) },
                export = { note, format ->
                    model.prepareExport(
                        note, format,
                        ready = { name, archive, result ->
                            if (result?.partial == true) {
                                warning = (if (result.unresolved > 0) "Referências de imagem indisponíveis: ${result.unresolved}.\n" else "") +
                                    (result.warning ?: "Cópia parcial. Destinos indisponíveis: ${result.missingImages}. Exportar os arquivos disponíveis?")
                                partialName = name
                            } else when {
                                !archive -> export.launch(name)
                                format != CollectionFormat.Space -> exportArchive.launch(name)
                                else -> exportSpace.launch(name)
                            }
                        },
                        failed = { Toast.makeText(this, it, Toast.LENGTH_LONG).show() },
                    )
                },
            )
            partialName?.let { name ->
                val cancel = {
                    partialName = null
                    model.finishExport(null, ::exportResult)
                }
                AlertDialog(
                    onDismissRequest = cancel,
                    title = { Text("Exportação com ressalvas") },
                    text = { Text(warning) },
                    confirmButton = {
                        TextButton(onClick = { partialName = null
                            if (name == CollectionFormat.Space.filename) exportSpace.launch(name) else exportArchive.launch(name) }) { Text("Exportar disponíveis") }
                    },
                    dismissButton = { TextButton(onClick = cancel) { Text("Cancelar") } },
                )
            }
        }
    }

    override fun onRestart() {
        super.onRestart()
        model.resumeStorage()
    }

    override fun onStop() {
        model.flush()
        super.onStop()
    }
}
