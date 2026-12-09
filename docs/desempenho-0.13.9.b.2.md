# Recentes na beta 0.13.9.b.2

## Caminho até o primeiro card

Na referência local de código 38, a criação de `NotesViewModel` chamava `NoteStore.list()`. Para cada arquivo, a listagem lia todos os bytes, validava UTF-8, calculava SHA-256, separava título e corpo e consultava a data de criação. A Home recebia a coleção inteira já ordenada. O cache de 48 prévias evitava repetir a apresentação durante a sessão, mas começava vazio a cada processo. O retorno normal do editor já publicava a nota salva diretamente.

Na beta de código 39, a primeira consulta ordenada traz 15 cabeçalhos. Uma consulta por UUID resolve a fixada quando ela está fora desse lote. O app verifica os atributos desses arquivos e publica os cabeçalhos. Os cards obtêm a prévia por ID e revisão. A recuperação do rascunho compara apenas a nota correspondente. A reconciliação continua enquanto a pessoa usa a Home ou o editor.

Em uma instalação sem índice, a fixada pode aparecer antes da enumeração. As demais notas dependem de uma passagem pelos nomes e atributos dos arquivos para determinar a ordem. A reconstrução publica os primeiros 15 resultados e continua em lotes de até 96. O estado de carregamento distingue a biblioteca em reconstrução de uma coleção vazia.

## Dados e concorrência

- O SQLite do Android mantém `cacheDir/recent-notes.db`. A chave primária é o UUID. O índice de ordenação usa data decrescente e as duas metades assinadas do UUID, na mesma ordem de desempate do Kotlin. A versão do esquema cobre também o formato binário das prévias. As transações alteram apenas as linhas afetadas. Essa escolha dispensa regravar um catálogo JSON a cada salvamento e reutiliza as bibliotecas do aplicativo.
- Cada linha contém título, datas, revisão, assinatura leve dos arquivos e texto de apresentação com intervalos de estilo. O parser e a extração de trechos existentes geram os recortes de 160, 240 e 640 unidades UTF-16. Quando os recortes têm a mesma origem, compartilham a interpretação dos estilos. Os detalhes do destaque incluem até três UUIDs de imagens, o contador adicional e até três tarefas pendentes. O índice limita o texto de cada tarefa a 1.024 unidades UTF-16 para seu rótulo de uma linha. A tarefa completa continua no Markdown.
- `RecentPreviewCache` guarda até 48 apresentações e distingue revisão, tipo de card, detalhes e tema. A composição aplica o resultado preparado em segundo plano. A miniatura do destaque mantém a amostragem de 1/8 e o cache de 2 MiB por UUID, tamanho e modificação. O carregador coordena decodificações por anexo e limita a duas as decodificações simultâneas das imagens de notas.
- A reconciliação percorre o diretório uma vez por abertura ou atualização solicitada. Compara tamanho, modificação do Markdown e modificação do arquivo auxiliar de criação. O conteúdo novo ou alterado passa pela leitura UTF-8 e pelo SHA-256. A remoção de linhas órfãs exige confirmação de ausência. Uma alteração externa que conserve tamanho e timestamps pode escapar dessa comparação. Abrir uma nota lê a fonte, e o salvamento e a exclusão conferem a revisão do conteúdo.
- O Markdown e o checkpoint são gravados pelo fluxo de escrita existente. Após o commit, o coordenador registra o cabeçalho atualizado ou a exclusão para prevalecer sobre a varredura em curso. Um produtor prepara os lotes fora do bloqueio de escrita. A publicação do índice usa transações curtas. Uma falha de escrita deixa o Markdown disponível e a entrada ausente ou desatualizada volta a ser candidata à reconciliação. Uma prévia inválida pode ser reconstruída a partir da fonte. O índice só recebe revisões confirmadas.
- A Home cresce de 15 em 15 quando restam cinco cards até o fim do lote. Antes da conclusão da enumeração, pode avançar no SQLite pela última data e UUID. Depois, usa o prefixo do catálogo ordenado de cabeçalhos em memória. A lista preguiçosa mantém as chaves por UUID e o destaque aparece uma única vez. Biblioteca, pesquisa e seletor de vínculos usam o catálogo completo quando a reconciliação termina.
- A busca por corpo lê uma nota por vez em IO, verifica cancelamento entre arquivos e preserva a comparação sem distinguir maiúsculas. A busca por título usa os cabeçalhos. O índice de pastas continua em `library.properties`. Exportar uma nota abre o original e o ZIP conserva o fluxo de leitura dos arquivos e anexos. A manutenção de anexos continua verificando referências reais, inclusive no rascunho, antes de excluir um arquivo. Abrir o editor pode interromper essa manutenção entre leituras para liberar o bloqueio de escrita.

## Limites da medição

O catálogo completo de títulos e a enumeração de metadados ainda crescem com a biblioteca. Busca por conteúdo, exportação integral e manutenção de anexos também dependem do volume dos arquivos. R8, redução de recursos e Baseline Profiles ficam para um ensaio separado, com uma variante representativa e percursos de inicialização, abertura de nota e rolagem. A beta usa o fluxo de depuração assinado do projeto. O parser incremental do editor, o contador, o debounce de 500 ms e o checkpoint de 150 ms mantêm suas implementações anteriores.

## Arquivos da implementação

| Alteração | Arquivos |
| --- | --- |
| Novos modelos, índice e reconciliação | `NoteHeader.kt`, `IndexedPreview.kt`, `NoteIndex.kt`, `NoteCatalog.kt` |
| Leitura individual, recuperação e coordenação | `Note.kt`, `NoteStore.kt`, `NotesViewModel.kt`, `AttachmentMaintenance.kt` |
| Prévias, ordenação e consumidores | `RecentPreviewCache.kt`, `MarkdownPresentation.kt`, `HomeNotes.kt`, `VibrancyScreen.kt`, `LibraryScreen.kt`, `MarkdownField.kt`, `NotePreviews.kt` |
| Regressões | `NoteIndexTest.kt` (novo), `HomeNotesTest.kt`, `UpdateSafetyTest.kt` |
| Versão e documentação | `app/build.gradle.kts`, `README.md`, `VERSOES.md`, este relatório |

## Tempo até o destaque

AVD Pixel 6 com Android 16/API 36, KVM e renderização por software. Duas cópias de depuração com IDs exclusivos receberam os mesmos Markdown sintéticos, títulos determinísticos, notas longas, tarefas, uma pasta, um vínculo e quatro fotos no destaque. Os timestamps das notas eram iguais. A fixada tinha o último UUID na ordenação. Os dois pacotes incluíam uma sonda temporária de composição, ausente do APK local de entrega.

O relógio parte do início do processo Android e para na primeira composição confirmada do card de destaque com a prévia preparada. A sonda registra o ID exibido. Cada processo foi encerrado antes da próxima abertura. A tabela mostra segundos. As duas primeiras colunas de tempo são medianas de três rodadas com o catálogo já construído. As duas últimas são observações únicas da primeira abertura após preparar ou ampliar o conjunto.

| Notas | Referência | Beta 2 | Primeira abertura da referência | Primeira abertura da beta 2 |
| ---: | ---: | ---: | ---: | ---: |
| 15 | 3,42 | 3,20 | 10,15 | 4,70 |
| 100 | 3,50 | 3,60 | 3,38 | 4,27 |
| 1.000 | 7,16 | 3,97 | 6,87 | 3,89 |
| 10.000 | 92,45 | 3,50 | 46,69 | 4,48 |

A referência era o código local anterior à alteração, com versionCode 38. A ordem das variantes alternou entre rodadas. Em 10.000 notas, a referência variou de 24,51 a 158,76 s e a candidata de 3,08 a 3,80 s nas três repetições. A rodada mais longa da referência excedeu a janela de coleta de 120 s. O tempo foi recuperado no registro da mesma sonda e do mesmo PID. A máquina também executou compilações durante parte do ensaio. A medição pareada precedeu os últimos ajustes de cancelamento da manutenção de fotos, limite de concorrência na recuperação de prévias e tratamento de descarte. O ensaio de integridade foi repetido sobre o código final. Esses dados indicam ganho nas bibliotecas maiores. A diferença entre versões com até 100 notas é pequena em relação à variação do AVD.

Antes das mudanças, um ensaio separado em JVM mediu apenas `NoteStore.list()` com dados sintéticos em disco e cinco leituras após aquecimento. As medianas foram 3,92 ms, 6,21 ms, 35,15 ms e 135,49 ms para as quatro escalas. Essa medição exclui Android e Compose.

## Integridade e compatibilidade

O Gradle executou 89 testes unitários, incluindo equivalência das prévias nos temas claro e escuro, Unicode, falha da escrita derivada, corrida com alteração e exclusão, paginação, pesquisa além do trecho, interrupção da manutenção de anexos e os testes anteriores de revisão, rascunho, recuperação e exportação. O AVD também exercitou o SQLite real com 700 notas sintéticas. O ensaio abriu e editou a fixada durante a reconstrução, comparou a segunda página com a ordem esperada, injetou falha em um INSERT, reabriu a fonte salva, reconciliou, apagou a nota e conferiu os hashes das outras 699. Na verificação final, um FileObserver confirmou uma leitura de controle no diretório de notas e registrou **zero aberturas de Markdown** durante a recarga com índice válido e a preparação dos 15 primeiros cards. Bancos com bytes corrompidos e com versão incompatível voltaram a aceitar linhas reconstruídas.

A verificação do APK inclui lint, estrutura ZIP, assinatura Android v2, certificado igual ao da 0.13.9.b.1, ID de instalação `com.local.notedesk.android` e versionCode 39. A instalação existente do Vibrancy ficou fora dos ensaios. Fluidez, pressão de memória e latência de digitação em Android de entrada ainda exigem medições físicas.

O APK local é `Beta-teste/Vibrancy-0.13.9.b.2.apk`, SHA-256 `a1f05259536af0e0538619b000b9c5cb6056cabe197c202eea11a56b47923c16`. Os scripts de ensaio, dados por rodada e registros do AVD estão na pasta local ignorada `Temporario/0.13.9.b.2/`. Os APKs de ensaio têm identificadores sintéticos separados.

## Verificação da Home no código final

Com 10.000 notas e **sem fixada**, uma abertura adicional da candidata levou 3,05 s com o índice construído e 15,71 s na reconstrução a partir de um banco ausente. São observações únicas. A reconstrução sem fixada precisa determinar quais arquivos são os mais recentes antes de publicar o lote.

Com a fixada, as capturas da Home em tema claro tiveram **zero pixels diferentes** nos 2.441.880 pixels da área do app. O destaque mostrava as miniaturas, o contador de fotos e a tarefa. O ensaio abriu o editor, voltou aos Recentes e avançou além do lote inicial em ambas as variantes.

Em uma passagem de quatro gestos no AVD, o P50 de duração de quadro foi de 312,8 ms na referência e 148,2 ms na candidata. O P95 foi de 950,6 ms para 2.149,7 ms, com apenas 29 e 28 quadros válidos, respectivamente. A rolagem ainda apresentou engasgos. Essa passagem não estabelece ganho geral de fluidez. A duração usa FrameCompleted menos IntendedVsync, com Flags igual a zero e timestamps válidos. Uma amostra de memória total PSS na Home registrou 110,3 MiB na referência e 87,3 MiB na candidata. A amostra pontual não mede o pico de memória.

Os itens ainda pendentes de validação em dispositivo físico são o P95 da rolagem em passagens repetidas, o custo sob pressão de memória e a resposta da digitação durante a reconstrução de uma biblioteca grande.
