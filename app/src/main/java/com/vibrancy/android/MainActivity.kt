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
    private val importPage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importPage(uri, ::message)
    }

    private val choosePhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) model.chooseWorkspacePhoto(uri) { message("Não foi possível usar essa foto.") }
    }

    private fun message(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun exportResult(success: Boolean) {
        message(if (success) "Exportação concluída" else "Não foi possível exportar")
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
                export = { note ->
                    model.prepareExport(
                        note,
                        ready = { name, archive, result ->
                            if (result?.partial == true) {
                                warning = "Notas ilegíveis: ${result.unreadableNotes}. Imagens ausentes: ${result.missingImages}. Deseja exportar os arquivos disponíveis?"
                                partialName = name
                            } else if (archive) exportArchive.launch(name) else export.launch(name)
                        },
                        failed = { exportResult(false) },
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
                    title = { Text("Exportação parcial") },
                    text = { Text(warning) },
                    confirmButton = {
                        TextButton(onClick = { partialName = null; exportArchive.launch(name) }) { Text("Exportar disponíveis") }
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
