# Arquitetura e estrutura do código do Vibrancy

## Beta 0.13.9-b.6 · compatibilidade de leitura e gravação

A Beta e a Lab usam TreeStorage em modo físico. Markdown.physicalNote reconhece a combinação de UUID.md com H1 inicial da b.5 e separa o título do corpo. O nome confirmado continua sendo o UUID.md. O editor não agenda uma troca de nome para essa combinação. Markdown.sharedBytes recompõe o cabeçalho com o separador original ao editar. Nos demais arquivos, o nome físico fornece o título e o corpo inclui todo o Markdown. A seleção da raiz não dispara conversão.

## Lab.5 · raiz única

A inicialização consulta a concessão SAF e a pasta selecionada. Sem raiz ou com falha de leitura, StorageSetup apresenta um diálogo. A Biblioteca vem da árvore física. Uma pasta sem marcador pode ser aberta sem conversão. Novas raízes criadas pelo app recebem marcador. A restauração usa TreeStorage.importSpace e recusa uma coleção ocupada. A interface de migração, o planejamento de conversão, a galeria, a lixeira e a rota antiga de mesclagem de ZIP foram retirados. A manutenção privada antiga e a persistência da biblioteca lógica sobrevivem somente em testes. Os registros históricos abaixo descrevem a Lab.4.

## Experimental · b.6 Lab.4

O pacote com sufixo `.lab` ativa o modelo físico em TreeStorage. O legado privado mantém NoteStore. A chave UUID continua técnica para o editor, a Biblioteca e o SQLite. Não é gravada no Markdown novo. O vínculo de caminho e revisão fica em preferências privadas por instância do espaço. O marcador de raiz não identifica uma nota. A reconstrução sem dados privados não garante continuidade de fixação, datas ou cores.

O título em edição fica separado de `confirmedName`. O checkpoint v2 conserva diretório, nome confirmado, revisão, título e corpo, com leitor do layout anterior. No caminho físico, Markdown.sharedBytes não cria cabeçalho. A perda de foco ou saída confirma o título. O salvamento do corpo pode avançar no caminho anterior. A substituição e o movimento usam diários separados. LinkMove usa PortableReferences para conferir os alvos antes e depois, com leitura integral nas mudanças estruturais.

Preferências `activity-<escopo>` guardam revisão, atividade, criação conhecida, data física observada e caminho. O índice v5 em cacheDir é reconstruível. A página de 15 mantém a ordem por atividade e pelos dois inteiros assinados do UUID. As prévias usam título, diretório e revisão. Veja [espaços](espacos-lab.md) para os limites desta experiência. As seções históricas abaixo descrevem também contratos de outras variantes.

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
4. **Salvar ou recuperar.** `DraftStore` mantém o checkpoint local. `NoteStore` confere a revisão. O legado usa substituição atômica e o SAF usa temporário verificado, renomeação e recuperação. Depois da gravação, o ViewModel atualiza o cabeçalho e o índice. Se houver conflito, a interface oferece salvar uma cópia ou voltar à versão do disco.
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
| `NoteStore.kt` | Entrada comum de persistência e implementação privada legada. |
| `SpaceRoot.kt` | Perfil estrito do marcador, publicação verificada, escopo e regras de fronteira da b.6 experimental. |
| `TreeStorage.kt` | Provedor local SAF, inventário, revisão, migração, anexos e substituição recuperável. |
| `StorageSetup.kt` | Seleção e criação pelo seletor Android, migração explícita e recuperação de acesso. |
| `DraftStore.kt` | Leitura e gravação do rascunho de recuperação. |
| `NoteLibrary.kt` | Modelo de pastas e vínculos e persistência da organização local. |
| `NoteIndex.kt` | SQLite privado reconstruível. Armazena cabeçalhos, carimbos e prévias e atende paginação, fixação e consulta por revisão. |
| `NoteCatalog.kt` | Enumeração dos Markdown, busca, cálculo das prévias e reconciliação do SQLite em lotes coordenados com as gravações do editor. |
| `IndexedPreview.kt` | Prévia independente do tema com trechos, estilos, tarefas e referências de fotos. Converte entre a representação em memória e o valor armazenado no SQLite. |
| `RecentPreviewCache.kt` | Cache em memória da prévia exibida por revisão, cartão e tema, com preparação adiantada dos próximos cartões. |
| `MarkdownTransfer.kt` | Validação e leitura de Markdown UTF-8 recebido pelo seletor. |
| `NoteArchive.kt` | Planejamento, leitura verificada e gravação dos ZIPs de coleção. |
| `SpaceManifest.kt` | Emissão e validação do inventário versionado de [Vibrancy.me](espacos-lab.md). |
| `PortableCollection.kt` | Alocação de nomes e ajuste de referências somente na cópia portátil. |
| `AttachmentMaintenance.kt` | Identificação de JPEGs candidatos à limpeza, carência e nova verificação das referências antes de excluir. |

### Biblioteca física da beta 0.13.9-b.4 (código 47)

A beta incorpora os Labs 1 a 8. A árvore mantém a seleção separada das subpastas abertas. A apresentação omite o prefixo Vibrancy e os ramos attachments, preservando os caminhos físicos para operações de arquivo.

A sessão SAF deriva a Biblioteca de `TreeStorage.initialLibrary()` a cada inventário. `selectedFolder` é o único destino contextual. Os caminhos internos são relativos à coleção. A seleção não provoca consultas. O movimento nativo é precedido pela verificação dos links dos Markdown e por um plano privado `move-<escopo>`. A abertura tenta concluir o plano com revisão por documento. Se o destino for ambíguo ou a revisão divergir, interrompe o ajuste. Não há transação global.

`PortableLinks.kt` trata caminhos, escape de URL e mudanças em destinos locais reconhecidos. Na beta, `NoteEmbeds` reconhece imagens locais em linhas próprias. Na pasta compartilhada, o anexo mantém os bytes do arquivo validado. `Note.directory` e `headingBreak` também acompanham o rascunho. A versão 2 do índice inclui caminhos de imagens nas prévias.

Na Lab.12 da b.4, `NoteEmbeds.kt` também projeta imagens locais entre trechos de texto e com espaços em linhas próprias. Os cartões conservam os intervalos no Markdown e respeitam trechos literais. A versão 3 do índice refaz somente as prévias derivadas e os cabeçalhos em cache. `imagePaths` resolve o destino relativo à nota e admite como segunda opção apenas `attachments/nome` na raiz da coleção quando a referência usa diretamente essa forma. A leitura consulta o inventário SAF fora da composição. A prévia de importação conta referências de imagem sem arquivo previsto na coleção após considerar conflitos. Essa verificação não decodifica as imagens nem altera os arquivos do ZIP.

`CollectionZip.kt` aceita ZIP clássico com pastas, Markdown UTF-8 e imagens. Verifica o diretório central, rejeita caminhos inseguros e colisões, e confere CRC e SHA-256 por arquivo. Limites de 20 mil itens incluindo diretórios implícitos, 1 GiB por pacote e por conteúdo expandido, 8 MiB por nota e 16 MiB por imagem. A importação prepara uma cópia em cache, registra a operação no armazenamento privado e só adiciona arquivos. Não há garantia de snapshot contra escritores externos. O exportador compara inventários e passa a cópia pelo leitor antes de oferecê-la.

A seção seguinte documenta a base b.4 anterior ao experimento.

### Anexos compartilhados na Lab 0.13.9-b.5-lab.1

Quando uma nota já contém um caminho novo e o inventário ainda não conhece a imagem, `TreeStorage.image` consulta os diretórios que faltam pelo SAF em IO. Usa somente os filhos do caminho permitido por `imagePaths`, com a mesma prioridade local e a exceção legada descrita acima. A consulta não reescreve a nota nem reconstrói o catálogo inteiro. O editor, a ampliação e Recentes passam por `attachmentPreview`. O conteúdo de um rascunho já aberto continua sujeito à proteção de revisão.

Na preparação da Lab.4, novas fotos SAF usam o SHA-256 integral e a extensão do contêiner. O motor verifica os bytes antes de reutilizar um destino e interrompe conflitos. Consulte [o contrato da Etapa 2](espacos-lab.md#anexos-por-conteúdo-na-etapa-2).

O Vibrancy cria `.nomedia` na pasta reservada `attachments` antes de gravar imagens, inclusive na restauração e na migração. Ao abrir a coleção, também protege `attachments` da raiz quando contém fotos com nome UUID. O marcador controla a indexação por galerias compatíveis, sem restringir acesso aos arquivos. Uma recusa do provedor não bloqueia as notas. O ZIP exportado omite o marcador. Na importação de um ZIP manual, o leitor valida e ignora apenas marcadores de até 4 KiB diretamente em pastas `attachments`.

### Pasta ativa a partir da beta 0.13.9-b.4

A preferência `storage` guarda a árvore concedida e, para criação, o ID da subpasta escolhida. A concessão de criação cobre o pai autorizado. A coleção começa na subpasta. A troca encerra a Activity anterior e abre uma sessão com índice, fixação, organização e checkpoint separados por pasta. A leitura recursiva usa uma projeção por diretório no provedor local do Android. O app consulta tamanho e data antes de preparar as prévias alteradas. Abertura e retorno à lista após sair do app permitem reconciliar o catálogo. Edições externas de mesmo tamanho e data podem escapar ao índice. O editor relê os bytes e protege a gravação com SHA-256.

Os Markdown ficam na árvore compartilhada, com UUID quando disponível ou ID derivado do caminho. Movimentos físicos solicitados na Biblioteca gravam o vínculo do novo caminho. Renomeações externas podem alterar IDs. A Biblioteca inicial representa subpastas por caminho e mantém sua organização lógica privada depois disso. Imagens antigas com nome UUID continuam legíveis. A manutenção automática de anexos só opera no legado.

O diário privado `replace-<escopo>` permite concluir ou desfazer uma troca interrompida. Se o original estiver ausente, o app tenta restaurar o backup. Em divergência, preserve ambos os arquivos fora da pasta antes de resolver o conflito. Não há garantia de atomicidade entre processos. O quadro abaixo descreve a origem legada e os dados locais. Na sessão SAF, os nomes de banco, biblioteca e rascunho recebem um sufixo por pasta.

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

### Identidade e recuperação na 0.13.9-b.5-lab.2

Notas novas, cópias e importações individuais recebem UUID próprio. A edição preserva o nome. No SAF, `identifyNotes` reúne as reivindicações por UUID durante o inventário. Um nome canônico único recupera a chave. Para outros nomes, o vínculo de um movimento exige a revisão no mesmo registro privado `moved-<escopo>`. Sem vínculo, a chave derivada só vale no escopo e caminho atuais. Vínculos antigos sem evidência, revisões divergentes, caminhos livres desocupados observados e UUIDs repetidos impedem associação automática. O aviso indica caminhos a conferir no gerenciador de arquivos. Preserve as versões separadamente e reimporte como nova página se precisar de outra identidade. O índice não decide a associação.

O plano `move-<escopo>` registra a árvore movida, hashes inclusive de notas sem reescrita e revisões previstas de referências inline. Só um lado completo permite cancelar ou retomar. Ambiguidade mantém o plano. Planos antigos insuficientes podem exigir intervenção. Os marcadores de endereço e as revisões ficam fora do ZIP. A verificação de uma edição pelo app mantém a revisão do vínculo pelo diário de substituição. Edições externas de nomes vinculados podem exigir confirmação externa. Uma substituição entre inventários sem evidência distinguível continua indetectável.

Na b.5, o ZIP mantém caminhos e bytes, sem manifesto de identidade. A restauração exige correspondência de caminhos, tipos e hashes para reaproveitar entradas. Repita a seleção do ZIP após interrupção. Um conflito divergente impede a integração. A exportação verifica o ZIP preparado e relê o destino Android. Falha nessa leitura impede confirmar sucesso. Definições de referência, wikilinks e sintaxes desconhecidas continuam sem reescrita. Títulos não movem arquivos.

Na Lab.3 e na Beta local, o primeiro inventário da sessão confere os vínculos privados por SHA-256. Um inventário seguinte pode reutilizar a associação conferida se a entrada inteira permanecer igual, com data conhecida e mesmo vínculo. Abrir a nota confere os bytes, inclusive quando o carimbo coincide. Uma divergência observada suspende a associação. O plano de movimento também verifica a revisão vinculada ao ler os arquivos. Não há leitura adicional de toda a coleção a cada edição.

### Revisão assistida na b.5 código 53

Na tela inicial, **Revisar vínculos** aparece para conflitos e possíveis movimentos externos de arquivos com vínculo privado. A lista é montada com o inventário em memória. Um movimento externo é sugerido quando o endereço anterior está livre, existe uma única origem vinculada ausente com o mesmo nome e o UUID não foi reivindicado. Ao selecionar o arquivo, o app lê até o limite de nota e mostra os primeiros 600 caracteres. Para reconectar em outro endereço, a revisão deve coincidir com a registrada. Uma edição externa no mesmo endereço exige confirmação explícita para atualizar um vínculo único. Toda confirmação revalida o inventário e a revisão da prévia. A reconexão altera apenas o registro privado. Referências antigas e organização por caminho podem precisar de intervenção.

Em duplicação canônica, é possível preservar uma cópia com UUID novo na mesma pasta. Os originais continuam intactos e suspensos até a separação manual. A revisão não identifica automaticamente renomeações ou movimentos de arquivos sem vínculo.

O movimento pelo app também reconhece definições Markdown em uma linha com destino local simples, inclusive fragmentos. Mantém wikilinks, títulos opcionais em definições e sintaxes complexas sem ajuste. O leitor de notas e imagens confere o tamanho declarado no descritor SAF quando conhecido. A estimativa de restauração considera os bytes ainda ausentes, após conferir os destinos existentes. A reserva de espaço no armazenamento primário é conferida na prévia e na confirmação. O cartão SD continua sujeito ao erro de gravação informado pelo provedor.

### Fundação experimental da b.6 em preparação para a Lab.4

A [especificação dos espaços](espacos-lab.md#fundação-local-em-preparação) distingue a concessão SAF da base efetiva. O escopo privado é definido antes de abrir o índice e o rascunho. Na seleção explícita, `TreeStorage.authorize` valida a raiz e reconhece a identidade. A escolha só é registrada depois do inventário. No reinício, o ViewModel usa os valores privados da instância e `refresh` confere a identidade física antes de recuperar diários e publicar o catálogo. Uma divergência interrompe a operação. A sessão anterior termina na troca de pasta.

A seleção de uma pasta existente dispensa a antiga criação de um arquivo de sondagem. O app verifica concessão e capacidade declarada. Uma gravação pode ainda falhar quando o provedor efetivamente receber a operação. `auditLegacy` executa a verificação sob demanda e a repete na confirmação de adoção. A operação usa o mutex de escrita existente, em IO. Uma pasta sem identidade não é convertida ao abrir.

A enumeração reconhece fronteiras antes de enfileirar seus descendentes. A área de controle é inspecionada separadamente. Biblioteca, movimentação, restauração e exportação recebem apenas caminhos de conteúdo da instância. O arquivo privado de exportação pendente também usa o sufixo da sessão. O custo extra inclui consultas de presença por diretório e conferência do marcador antes de gravações e leituras de fotos. A auditoria lê os Markdown antes da adoção ou da criação de uma raiz de anexos ausente. A etapa não cria banco, diário de controle ou índice de anexos adicional.

[Ensaios de integração e linha de base](../tests/b64/README.md). Nenhuma promoção de canal decorre destes testes.

### Passagem da Etapa 2 para a Etapa 3

A candidata à 0.13.9-b.6-lab.4 está em desenvolvimento local. A fundação A recebeu aprovação parcial. A camada D passou na simulação JVM. A validação em aparelho e a aprovação definitiva seguem abertas. A Lab.3 é a referência física. Nenhuma Lab.4 foi publicada ou empacotada nestas duas etapas.

| Situação | Componentes e responsabilidade |
| --- | --- |
| Herdado da Etapa 1 | `SpaceRoot.kt` e `TreeStorage.kt` delimitam a raiz. `StorageSetup.kt` e `NotesViewModel.kt` tratam seleção, adoção explícita e isolamento da sessão. |
| Criado na Etapa 2 | `ContentImage.kt` contém `expectedHash`, `imageExtension`, `verifyAddress` e os erros de formato e divergência. Reutiliza `revision` de `NoteStore.kt`. |
| Consolidado | `PortableLinks.kt` fornece `references`, `Reference`, `imageUses`, `ImageUse` e `rebaseLinks`. `NoteEmbeds.kt` projeta blocos e prévias. `PortableCollection.kt` conserva a política de exportação e os avisos de ambiguidade. |
| Eliminado | Saíram os reconhecedores separados de cartões, imagens inline e destinos portáteis, o recorte especial `previewExcerptAcrossBlocks` e a geração de UUID alternativo em colisão de novas fotos SAF. O UUID de interface e a compatibilidade histórica permanecem. |
| Modificado | `TreeStorage.addImage` publica e compara bytes. `resolveImage` verifica o alvo ou busca cópia de um endereço ausente. `candidate` examina o inventário existente. `provenCandidate` identifica prova interna para diagnóstico, exercitada pelo simulador. O editor continua bloqueando saídas da raiz. |
| Integrado | `NotesViewModel.kt` coordena seleção, leitura em IO, cache e recuperação assistida. `NotePreviews.kt` trata a ampliação. `NoteArchive.kt` e `CollectionZip.kt` verificam endereços durante exportação e inspeção. Não houve mudança de manifesto. |
| Verificação | `ContentImageTest.kt`, `tests/b64/saf/ContentChecks.java`, `Integration.java`, provedor simulado e `check_content.py`. [Roteiro JVM](../tests/b64/README.md#etapa-2-em-jvm). |

**Ponto de partida do catálogo.** Ler [o contrato de integração](espacos-lab.md#contrato-para-o-catálogo-da-etapa-3) e seguir o fluxo de `NotesViewModel` para `CatalogIndex`, `NoteIndex` e `IndexedPreview`. O SQLite atual é cache privado em `cacheDir/recent-notes$suffix.db`, esquema 3 com tabela `notes`, índice `recent` e prévia serializada. A atualização atual descarta e recria a tabela. Não há persistência de ocorrências ou de provas legadas. O endereço gerenciado explicita uma expectativa de conteúdo. Uma observação de bytes, sozinha, não estabelece intenção histórica.

Para a próxima etapa, avaliar a extensão do cache existente antes de criar persistência adicional. Uma reconstrução precisa preservar Markdown, anexos, vínculos privados e rascunhos. Separar falta de prova de ausência de arquivo. Invalidar prévias antigas quando a interpretação mudar. Tratar referências repetidas como ocorrências distintas mesmo quando dividem uma definição. Conter a busca por hash sem tornar o catálogo obrigatório para abrir uma coleção. Esquema futuro, invalidação incremental e política de custo aguardam a especificação da Etapa 3. Reescrita transacional de transferências e retirada do botão de recuperação permanecem para a Etapa 4.
