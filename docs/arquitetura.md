# Arquitetura e estrutura do código do Vibrancy

O aplicativo Android fica no módulo Gradle `:app`. O código Kotlin de produção fica em `app/src/main/java/com/vibrancy/android/`. O namespace do código é `com.vibrancy.android` e o identificador de instalação é `com.local.notedesk.android`. O Lab usa o sufixo `.lab`, é depurável e tem armazenamento próprio. O identificador legado de instalação é preservado para compatibilidade com dados e atualizações; a identidade do produto e o namespace do código são Vibrancy.

## Stack do projeto

| Camada | Configuração |
| --- | --- |
| Aplicativo | Kotlin integrado ao Android Gradle Plugin e plugin do compilador Compose 2.2.10 |
| Interface | Jetpack Compose, Compose BOM 2025.05.01, Runtime 1.8.2 e Material 3 1.3.2. Activity Compose 1.10.1 integra as telas e os seletores |
| Estado e execução assíncrona | AndroidX Lifecycle 2.9.0, ViewModel, StateFlow e kotlinx.coroutines 1.10.2 |
| Persistência | Arquivos Markdown UTF-8 e metadados privados. SQLite do Android para o índice reconstruível de Recentes |
| SDK e build | Android API 37 para compilação e alvo, API 26 mínima, Build Tools 36.0.0, AGP 9.1.1, Gradle Wrapper 9.3.1, JDK 21 e bytecode Java 17 |
| Verificação | JUnit 4.13.2, Android Lint e roteiro de interface via ADB |
| Distribuição | D8 em Debug e Lab, R8 e redução de recursos nas variantes Beta, RC e estável, Baseline Profile e ProfileInstaller 1.4.0 transitivo. Python 3.11 ou posterior para o empacotamento |

As versões declaradas estão em [app/build.gradle.kts](../app/build.gradle.kts) e [gradle-wrapper.properties](../gradle/wrapper/gradle-wrapper.properties). Os canais, as chaves e os comandos de build estão em [VERSOES.md](../VERSOES.md).

## Como as operações passam pelo código

1. **Abrir o aplicativo.** `MainActivity` configura a interface, registra os seletores Android e fornece o `NotesViewModel` a `VibrancyScreen`. O ViewModel expõe `NotesState` e coordena arquivos, índice e preferências.
2. **Mostrar Recentes e Biblioteca.** O ViewModel consulta a primeira página do índice e reconcilia o catálogo com o disco em segundo plano. Recentes usa páginas de 15 e solicita a próxima quando restam cinco cartões. A Biblioteca usa os cabeçalhos disponíveis e os vínculos salvos em `library.properties`. A busca por conteúdo lê os corpos originais.
3. **Abrir e editar uma nota.** O ViewModel lê o Markdown pelo ID. `EmbeddedEditor` organiza texto, tarefas e anexos. O campo mantém a seleção sobre o texto original, com mapeamento para a projeção formatada. O ViewModel mantém o rascunho, registra as ações do histórico e agenda o salvamento.
4. **Salvar ou recuperar.** `DraftStore` mantém o checkpoint local. `NoteStore` confere a revisão e substitui o arquivo atomicamente. Depois da gravação, o ViewModel atualiza o cabeçalho e o índice. Se houver conflito, a interface oferece salvar uma cópia ou voltar à versão do disco.
5. **Importar ou exportar.** A Activity abre o seletor do Storage Access Framework. O ViewModel coordena a leitura de Markdown ou a preparação da cópia individual e do ZIP. A exportação usa apenas as notas e os anexos de referência que consegue validar, com aviso quando o ZIP ficar parcial.

## Entrada, telas e estado

| Arquivo Kotlin | Responsabilidade |
| --- | --- |
| `MainActivity.kt` | Ponto de entrada Android, seletores de arquivos e integração com o ciclo de vida. |
| `VibrancyScreen.kt` | Navegação entre Recentes, Biblioteca, editor, Ajustes e perfil. Contém a Home, os cartões, a composição do editor e as paletas. |
| `NotesViewModel.kt` | Estado das telas, navegação, gravação, rascunhos, histórico, índice, pastas, preferências, fotos e operações de importação e exportação. |
| `HomeNotes.kt` | Seleção da nota em destaque e composição da página de Recentes, incluindo a prioridade da fixada e o escopo de busca. |
| `LibraryScreen.kt` | Exibição e expansão das pastas, notas sem pasta e menus de mover, excluir e organizar. |
| `MobileSettings.kt` | Tela de Ajustes, com perfil, tema, importação, exportação, localização dos arquivos e versão. |
| `WorkspaceSetup.kt` | Boas-vindas, edição do perfil e avatar, escolha do nome e da paleta. |
| `WelcomeFeatures.kt` | Páginas que apresentam os recursos no primeiro uso. |
| `VibrancyBrand.kt` | Composição da flor e da marca textual nas telas que exibem a identidade do app. |
| `WorkspacePhoto.kt` | Leitura, redimensionamento e gravação da foto privada de perfil. |

## Editor e apresentação Markdown

| Arquivo Kotlin | Responsabilidade |
| --- | --- |
| `MarkdownField.kt` | Campo Compose para o corpo, menu de barra, seleção e apresentação durante a escrita. |
| `MarkdownInput.kt` | Integração com a entrada Android e coordenação da exclusão de delimitadores, inclusive em lotes do teclado. |
| `EditorValue.kt` | Sincronização entre o corpo no ViewModel e o TextFieldValue, incluindo a posição restaurada por refazer. |
| `EditorTap.kt` | Interpretação de toques no texto, na margem e em áreas em branco. |
| `EditorMarkdownParser.kt` | Reutilização da análise de estilos em alterações locais e retorno à análise completa quando necessário. |
| `MarkdownEditing.kt` | Formatos do menu, inserção de marcadores e reconhecimento dos estilos editáveis. |
| `MarkdownDisplay.kt` | Delimitadores visíveis do trecho ativo, conversão de posições entre texto original e apresentado e remoção de marcações. |
| `MarkdownPresentation.kt` | Estilos Compose, texto de leitura e recortes formatados para prévias. |
| `NoteEmbeds.kt` | Reconhecimento e inserção de imagens, vínculos e tarefas. Mantém as seções identificadas a partir do corpo da nota. |
| `NotePreviews.kt` | `EmbeddedEditor`, caixas de tarefa, cartões de foto e nota vinculada, diálogos e miniaturas. Também renderiza tarefas e fotos no destaque. |
| `EditHistory.kt` | Agrupamento de ações temporárias, desfazer/refazer e restauração do cursor. |
| `NoteCountSnapshot.kt` | Contagem do texto visível com memória da última leitura e recálculo localizado quando possível. |

## Modelos, armazenamento e índice

| Arquivo Kotlin | Responsabilidade |
| --- | --- |
| `Note.kt` | Modelo completo da nota, nome de exportação, codificação e decodificação Markdown. |
| `NoteHeader.kt` | Cabeçalho leve com identidade, título, datas e revisão. Define a ordem e o tamanho de página de Recentes. |
| `NoteStore.kt` | Leitura e escrita dos Markdown, datas auxiliares, revisão de arquivo e substituição atômica. |
| `DraftStore.kt` | Leitura e gravação do rascunho de recuperação. |
| `NoteLibrary.kt` | Modelo de pastas e vínculos e persistência da organização local. |
| `NoteIndex.kt` | SQLite privado reconstruível. Armazena cabeçalhos, carimbos e prévias e atende paginação, fixação e consulta por revisão. |
| `NoteCatalog.kt` | Enumeração dos Markdown, busca, cálculo das prévias e reconciliação do SQLite em lotes coordenados com as gravações do editor. |
| `IndexedPreview.kt` | Prévia independente do tema com trechos, estilos, tarefas e referências de fotos. Converte entre a representação em memória e o valor armazenado no SQLite. |
| `RecentPreviewCache.kt` | Cache em memória da prévia exibida por revisão, cartão e tema, com preparação adiantada dos próximos cartões. |
| `MarkdownTransfer.kt` | Validação e leitura de Markdown UTF-8 recebido pelo seletor. |
| `NoteArchive.kt` | Montagem do ZIP de exportação e identificação de notas ilegíveis ou anexos ausentes. |
| `AttachmentMaintenance.kt` | Identificação de JPEGs candidatos à limpeza, carência e nova verificação das referências antes de excluir. |

| Caminho privado | Conteúdo |
| --- | --- |
| `filesDir/notes/<uuid>.md` | Markdown da nota. O primeiro cabeçalho guarda o título. |
| `filesDir/notes/.<uuid>.created` | Data de criação da nota. |
| `filesDir/library.properties` | Pastas e vínculos da Biblioteca. |
| `filesDir/pending-note` e `pending-export` | Checkpoint do editor e arquivo temporário de exportação, respectivamente. |
| `filesDir/attachments/` e `workspace-photo.jpg` | JPEGs referenciados nas notas e foto privada do perfil. |
| Preferências `appearance` e `notes` | Aparência, perfil, configuração inicial e preferências das notas. |
| `cacheDir/recent-notes.db` | Índice descartável de Recentes, reconstituído a partir dos arquivos. |

## Recursos, verificações e entrega

| Caminho | Responsabilidade |
| --- | --- |
| `app/src/main/AndroidManifest.xml` e `app/src/main/res/` | Componentes Android, ícones, temas, splash e regras de extração de dados. |
| Variante Gradle `lab` | APK depurável de teste, com sufixo de pacote `.lab` e assinatura de desenvolvimento. |
| `app/src/productionProfiles/baseline-prof.txt` | Regras próprias de início, navegação, edição e criação usadas por Beta, RC e Oficial. |
| `app/src/test/` | Testes locais de persistência, catálogo, concorrência, Markdown, seleção, histórico, rascunho, importação e integridade. |
| `tests/library_ui.py` | Roteiro ADB para a Biblioteca em um emulador sintético. |
| `scripts/package-lab.py` | Verifica o APK Lab e o arquiva por hash em `Lab/`. |
| `scripts/package-update.py` | Valida identificação, assinatura, otimizações e perfil, arquiva o mapa R8 e entrega o APK Beta, RC ou estável na pasta do canal. |
| `tests/test_distribution.py` | Verifica formatos, destinos dos canais e proteção contra colisão de APKs. |
| `scripts/selecionar-baseline-profile.py` | Seleciona e ordena regras do código próprio a partir do dump textual do Lab. |

O estado da 0.13.9.b.3 e os limites das medições em aparelho estão no [relatório de runtime e distribuição](performance-0140/08-runtime-distribuicao.md).
