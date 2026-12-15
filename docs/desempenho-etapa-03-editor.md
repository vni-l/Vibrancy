# Etapa 3 · Abertura do editor Markdown

10 de dezembro de 2026 · Vibrancy 0.13.9.b.2, código 44 · Galaxy A06 SM-A065M, Android 16

## Referência e protocolo

A referência usa o checkout local na branch `test`, sobre `ad7b568`, com as modificações preexistentes. As fontes de `app/src` e a configuração de build conferem com a referência da Etapa 2. A instrumentação e o experimento ficam em cópias isoladas sob `Temporario/perf-etapa-03`. O APK de ensaio é release, sem depuração, profileable para o shell e com o mesmo código de versão. O ART foi fixado em `speed` e verificado no aparelho. A massa sintética reutiliza os UUIDs e os Markdown da Etapa 2, inclusive a fixada com tarefas e a nota de 100 parágrafos. A abertura fria é a primeira visita ao editor depois de iniciar um processo novo e aguardar a Home. A quente reabre a mesma nota no mesmo PID, após voltar à Home. O SQLite já está persistido em ambas e os caches de disco e shaders do Android seguem o ciclo normal do aparelho. [Manifesto de origem](../Temporario/perf-etapa-03/brutos/origem-sha256.txt) · [Coleta](../Temporario/perf-etapa-03/medir-editor.py)

A coleta usa ADB, Perfetto, FrameTimeline, `gfxinfo` e sondas no APK sintético. Ela registra início da navegação, pedido e retorno da leitura, publicação do rascunho, entrada da composição, primeiro layout, desenho da estrutura, desenho do corpo com o texto preparado, desenho do campo habilitado e callback de commit do quadro. Os trechos de seções, parser, offsets, apresentação e leitura têm slices próprios. A correlação usa o `doFrame` do desenho e o token de display no SurfaceFlinger. O desenho habilitado indica que o campo foi montado em modo editável. A resposta a foco, teclado e alteração de texto é verificada separadamente com entrada real. O commit mede submissão à cadeia de renderização. A apresentação exige correspondência válida no FrameTimeline. [Sondas](../Temporario/perf-etapa-03/sondas) · [Correlação](../Temporario/perf-etapa-03/resumir-editor.py)

O protocolo mantém escala de fonte 0,9, 720 × 1600, densidade efetiva 320 dpi, 60 Hz, animações em 1,0 e alimentação USB, com verificação térmica em cada janela. A bateria estava em 95% no início do piloto. As comparações com as etapas anteriores levam em conta a instrumentação, estado térmico, bateria, modo ART e sequência dos gestos. Reutilizamos as fórmulas de duração CPU e overrun da Etapa 1 no Trace Processor, sem pacote adicional. A telemetria inclui os traces gerais do Compose disponíveis na build, sem o detalhamento de cada composable oferecido pelo Composition Tracing.

## Caminho crítico

| Fase | Trabalho observado no código |
| --- | --- |
| Navegação e estado | `navigate()` marca a interface ocupada, cancela manutenção de fotos e autosave agendados e serializa a navegação com as escritas. Se houver edição anterior, salva antes de mudar de nota. Lê a nota em IO. Se a revisão diferir da do cabeçalho, atualiza o índice antes de publicar o rascunho. |
| Seções | `EmbeddedEditor` calcula o índice por corpo e monta uma lista preguiçosa. Tarefas e referências separam campos. Uma nota de 100 parágrafos sem esses blocos continua em um único campo de texto. |
| Markdown | Cada `MarkdownField` analisa o texto da seção. A apresentação constrói as marcas de substituição, mapeia os offsets, calcula estilos e produz o `AnnotatedString`. A seleção e a composição do teclado determinam quais delimitadores permanecem visíveis. |
| Interface | A troca de Home por editor invalida o conteúdo da tela. A composição externa e a subcomposição da lista sucedem a publicação. A medição produz o layout do campo. O desenho segue para a RenderThread e o SurfaceFlinger. |
| Interação | O campo habilitado aceita toque, aplica os offsets do layout e solicita foco. Notas existentes esperam uma ação do usuário. A nota nova solicita foco no título pelo fluxo existente. |

Fontes do caminho crítico. [NotesViewModel](../app/src/main/java/com/vibrancy/android/NotesViewModel.kt#L584) · [EmbeddedEditor](../app/src/main/java/com/vibrancy/android/NotePreviews.kt#L60) · [EditorSectionIndex](../app/src/main/java/com/vibrancy/android/NoteEmbeds.kt#L58) · [MarkdownField](../app/src/main/java/com/vibrancy/android/MarkdownField.kt#L72) · [NoteEditor](../app/src/main/java/com/vibrancy/android/VibrancyScreen.kt#L642)

## Piloto e hipóteses

Na primeira abertura da nota fixada, o estado entrou aos 25,7 ms, a composição aos 33,4 ms, o layout aos 119,7 ms e o desenho do corpo aos 160,9 ms. O quadro apareceu aos 438,2 ms. O trace registrou uma compilação de shaders de 154,3 ms na RenderThread antes do desenho inicial do editor e quatro compilações durante a produção do quadro do editor. Main esperou a RenderThread dentro de `postAndWait`. Na reabertura da mesma nota, o desenho ocorreu aos 72,6 ms e a apresentação aos 121,7 ms. Isso confirma um custo de renderização no piloto, com contribuição dependente do estado dos caches do driver. O trace não identifica qual componente introduziu cada shader. [Piloto](../Temporario/perf-etapa-03/brutos/piloto/resumo.txt)

Na nota de 100 parágrafos, `parser.parse()` consumiu 32,3 ms a frio e 20,0 ms na reabertura. A construção final do texto levou cerca de 0,4–0,5 ms. A travessia de medição incluiu parser, subcomposição e layout, com 124,7 e 81,2 ms no piloto. A leitura da nota fixada durou 3,4 ms em IO, dentro de 24,5 ms entre pedido e retomada. Esse intervalo engloba despacho e espera para voltar à thread principal. Nenhuma alteração de dispatcher foi necessária para investigar o custo. [Traces do piloto](../Temporario/perf-etapa-03/brutos/piloto)

O ensaio debug de 9 de dezembro mediu 600/504 ms até composição, 110/86 ms até a atualização do estado e 19,6–31,1 ms de parser na nota de 100 parágrafos. A build, a condição ART e o ponto final da métrica diferem da Etapa 3. Esses valores servem como diagnóstico histórico. [Referência histórica](desempenho-fisico-0.13.9.b.2.md)

## Diagnóstico por impacto

1. **Renderização a frio.** A primeira abertura da nota curta mostrou espera de Main pela RenderThread. Entre o desenho e o commit, Main ficou adormecida por cerca de 235 ms. O trace mostrou `shader_compile` e `driver_link_program` na mesma janela. Reabrir no processo quente reduziu fortemente esse custo no piloto. A origem de cada shader e a contribuição do cache persistente do driver seguem abertas. [Análise das fases do piloto](../Temporario/perf-etapa-03/brutos/piloto/resumo.txt)
2. **Composição e medição.** Na nota longa do piloto, Main executou aproximadamente 187 dos 188 ms entre a publicação e o desenho na abertura fria. Em outra abertura de 100 parágrafos, o quadro do editor fez uma travessia de cerca de 254 ms. O intervalo contém 218 ms de medição, incluindo a subcomposição da lista. A construção de um `StaticLayout` levou 47,9 ms. Um GC concorrente se sobrepôs a essa travessia. As durações aninhadas descrevem a mesma janela e não devem ser somadas. O custo de layout de um corpo inteiro no mesmo campo permanece relevante. [Travessia na nota longa](../Temporario/perf-etapa-03/brutos/nota-longa-travessia.csv)
3. **Análise Markdown.** A preparação volta a rodar quando a seção entra em uma nova instância do campo, com a mesma revisão do arquivo. O parser é relevante na nota longa e é pequeno nas curtas. As seções, o mapeamento e a construção final do texto tiveram menor impacto na amostra inicial. O experimento de reaproveitamento mantém o mesmo campo, as mesmas seções e os mesmos offsets.
4. **Armazenamento e despacho.** As leituras em IO se completaram antes do trabalho de composição. A janela entre pedido e retorno inclui agendamento de IO e retomada em Main. O protocolo abre notas a partir da Home sem alteração pendente. Gravar uma edição ao trocar imediatamente de nota é um cenário funcional separado.

## Baseline Profiles

O APK contém `baseline.prof` e `baseline.profm`. A extração com `profgen dumpProfile` retornou 34.964 regras materializadas e nenhuma definição com o namespace `com/vibrancy/android`. O caminho do editor se beneficia apenas das regras das bibliotecas listadas. As séries executadas usam o mesmo modo `speed`. A compilação de shaders observada pertence à cadeia gráfica, por isso uma comparação de Baseline Profiles não isolaria a causa daquele atraso. O efeito de um perfil específico sobre a instalação padrão continua em aberto. [Perfil decodificado](../Temporario/perf-etapa-03/brutos/baseline-hrf.txt)


## Referência física do editor

Três rodadas por combinação, 36 aberturas. Tempos em ms desde `navigate()`. Colchetes indicam mínimo e máximo observados. A estrutura e o corpo foram desenhados no mesmo quadro nas aberturas da matriz. A ordem dos callbacks dentro do quadro pode registrar o corpo antes de Voltar.

| Notas | Cenário | Processo | Estado | Estrutura | Corpo habilitado | Commit | Conteúdo apresentado |
| ---: | --- | --- | ---: | ---: | ---: | ---: | --- |
| 25 | Fixada com tarefas | frio | 31,2 | 162,7 | 159,8 | 228,9 [195,8–361,5] | 243,7 [214,4–383,8] (3/3) |
| 25 | Fixada com tarefas | quente | 5,8 | 88,3 | 86,3 | 121,1 [94,5–126,1] | 136,5 [120,3–152,6] (2/3) |
| 25 | 100 parágrafos | frio | 30,2 | 222,4 | 221,1 | 264,2 [206,3–395,3] | 266,1 [242,7–424,4] (3/3) |
| 25 | 100 parágrafos | quente | 20,6 | 166,5 | 165,5 | 203,3 [167,1–228,6] | 232,3 [202,3–262,3] (2/3) |
| 25 | Curta sem fixação | frio | 30,8 | 138,7 | 136,3 | 177,0 [160,4–187,4] | 189,8 [189,8–189,8] (1/3) |
| 25 | Curta sem fixação | quente | 3,6 | 59,1 | 57,9 | 78,2 [71,6–82,0] | 112,0 [106,7–112,6] (3/3) |
| 200 | Fixada com tarefas | frio | 30,7 | 167,2 | 163,8 | 220,2 [213,9–245,8] | 229,4 [229,4–229,4] (1/3) |
| 200 | Fixada com tarefas | quente | 23,2 | 92,7 | 90,3 | 121,0 [110,9–136,9] | 135,5 [135,5–135,5] (1/3) |
| 200 | 100 parágrafos | frio | 29,8 | 229,1 | 227,5 | 259,1 [249,4–305,3] | 327,1 [327,1–327,1] (1/3) |
| 200 | 100 parágrafos | quente | 5,1 | 132,9 | 132,1 | 151,8 [151,3–184,4] | 176,1 [172,1–180,0] (2/3) |
| 200 | Curta sem fixação | frio | 29,8 | 143,9 | 140,5 | 171,2 [164,6–189,2] | 191,2 [191,2–191,2] (1/3) |
| 200 | Curta sem fixação | quente | 23,9 | 77,8 | 76,4 | 105,3 [86,1–107,0] | 119,5 [113,3–125,7] (2/3) |

A última coluna inclui apenas o primeiro quadro com o desenho do corpo explicitamente marcado e confirmado pelo SurfaceFlinger. Quando o FrameTimeline marcou esse quadro como descartado, seu tempo ficou fora da coluna. O commit e o desenho continuam disponíveis em todas as rodadas. A correlação de um quadro descartado com o primeiro quadro posterior que exibiu o corpo ficou em aberto. As amostras válidas, especialmente as de tamanho 1, não fundamentam P95 de abertura. Duração CPU do quadro, overrun, PSS e durações por fase estão nas séries por caso. [Resumo de todas as métricas](../Temporario/perf-etapa-03/brutos/matriz/resumo.txt) · [Correlação por rodada](../Temporario/perf-etapa-03/brutos/matriz/correlacao.jsonl)

## Experimento isolado

A candidata reutiliza spans imutáveis nas seções de pelo menos 2.048 unidades UTF-16 de uma revisão gravada. A chave contém UUID, revisão e limites da seção. A LRU tem 16 entradas e cada entrada admite até 1.024 spans. O primeiro campo da reabertura inicializa seu parser próprio com esses spans e segue o processamento normal das edições. A seleção, o mapa de offsets ativo, o `AnnotatedString`, o rascunho e a referência do campo continuam por conta da instância de edição. Uma nota alterada recebe outra revisão após o salvamento. Uma revisão antiga pode permanecer na LRU até a expulsão, sem poder corresponder à chave nova. A candidata evita cache para rascunho sujo e para texto de campo que difere da seção. [Candidata e teste direcionado](../Temporario/perf-etapa-03/variantes)

A triagem da nota de 100 parágrafos registrou um miss em cada abertura fria e um hit em cada reabertura. A busca no cache levou 0,01–0,02 ms nas reaberturas. Com 25 notas, o commit mediano caiu de 203,3 para 130,7 ms e a mediana dos quadros efetivamente apresentados passou de 232,3 para 156,7 ms, com duas apresentações associadas por variante. Com 200 notas, o commit caiu de 151,8 para 140,1 ms e a apresentação passou de 176,1 para 164,3 ms, em duas amostras da referência e três da candidata. As aberturas frias ficaram próximas na mediana de commit. A confirmação adicional é necessária porque a diferença entre as bibliotecas inclui dispersão de composição, escalonamento e renderização. [Triagem da candidata](../Temporario/perf-etapa-03/brutos/comparacao-cache/resumo.txt)

### Confirmação e decisão

Cada tamanho e estado do processo teve cinco rodadas por APK, somando triagem e confirmação. A tabela usa a mediana em ms e informa quantos quadros puderam ser associados diretamente à apresentação em cada variante.

| Biblioteca | Processo | Commit referência → cache | Apresentação referência → cache |
| ---: | --- | ---: | ---: |
| 25 | Frio | 237,7 → 262,3 ms (+10,3%) | 266,1 (3/5) → 266,7 ms (2/5) |
| 25 | Quente | 171,6 → 130,8 ms (−23,8%) | 201,7 (4/5) → 154,6 ms (3/5) |
| 200 | Frio | 249,4 → 261,6 ms (+4,9%) | 281,7 (2/5) → 327,4 ms (2/5) |
| 200 | Quente | 151,8 → 142,1 ms (−6,4%) | 172,1 (3/5) → 166,6 ms (4/5) |

No bloco de confirmação, o commit a quente melhorou 7,6% com 25 notas e 4,8% com 200. Com 200, a única apresentação diretamente associada por variante passou de 170,0 para 176,8 ms. A queda de 23,4% na apresentação agregada da reabertura com 25 notas foi sensível à diferença entre blocos. A referência desse cenário chegou ao commit em 203,3 ms na triagem e em 154,1 ms na confirmação.

Na confirmação de 200 notas a frio, o commit subiu 10,8%. A maior diferença foi anterior à preparação no campo. A publicação do estado aumentou de 17,2 para 35,0 ms. A execução de Main entre a publicação e o desenho durou 177,5 e 178,3 ms, respectivamente. O miss de 31,0 ms ficou próximo dos 30,3 ms de análise da referência. A amostra localiza a maior parte da diferença no trecho anterior ao cache e não estabelece que a estrutura da LRU a causou. O PSS mediano a frio com 25 notas passou de 96,7 para 104,5 MiB no conjunto, com 105,5 e 106,1 MiB no bloco de confirmação. São amostras do processo após a abertura, sem isolamento do tamanho do cache.

O cache foi mantido no ensaio. Ele elimina uma análise na reabertura de seções longas, mas o ganho até a apresentação variou por bloco e tamanho da biblioteca, e as aberturas frias não melhoraram. Nenhuma alteração de produção foi aprovada. As amostras não sustentam antecipar shaders, trocar o modelo de seções ou adicionar um Baseline Profile específico. [Cinco rodadas](../Temporario/perf-etapa-03/brutos/comparacao-cache/resultado-5-rodadas.txt) · [Bloco de confirmação](../Temporario/perf-etapa-03/brutos/comparacao-cache/resultado-confirmacao.txt) · [Proposta isolada](../Temporario/perf-etapa-03/variantes/proposta)

## Testes locais

A referência passou nos 89 testes existentes e no lint sem ocorrências. A verificação integrada repetiu seis casos isolados das etapas anteriores, totalizando 95 testes aprovados. Esses casos cobrem capacidade de 48 entradas, descarte e nova preparação de prévias, revisão, cancelamento, limitação de lotes, revisão externa e retomada de reconciliação interrompida. O conjunto existente também verifica ordenação, conflitos, gravação atômica, tarefas, histórico de edição, seleção e offsets, além de igualdade do Markdown exportado em uma nota longa. A candidata passou em 90 testes, incluindo um teste de equivalência da análise e da apresentação após edições no início, no meio e no fim de um corpo quando o parser começa com spans reaproveitados. O lint da candidata registrou zero erros e dois avisos nas sondas e no manifesto sintético. [Testes integrados](../Temporario/perf-etapa-03/brutos/integridade-jvm.txt) · [Lint da referência](../Temporario/perf-etapa-03/brutos/lint.txt) · [Lint da candidata](../Temporario/perf-etapa-03/brutos/cache-lint.txt)

## Escalabilidade da preparação

No cenário exploratório de 25 notas, foram reabertas três vezes uma nota média de 25 parágrafos e uma nota longa com 180 conjuntos de título, parágrafo, lista, tarefa e trecho de código. A nota média teve commit mediano de 177,5 ms a frio e 90,2 ms a quente. A longa com blocos teve 212,4 e 130,2 ms. Na longa, o cálculo de seções levou 31,8 ms a frio e 24,2 ms a quente, enquanto a análise dos campos materializados até o primeiro desenho ficou abaixo de 3,1 ms. A lista compõe inicialmente parte das seções, ao passo que a nota de 100 parágrafos do cenário principal exige um layout inteiro em um campo. Isso explica por que o tamanho bruto do documento, isoladamente, prevê mal a abertura. O PSS mediano após a abertura da nota longa com blocos foi de 109,9 MiB a frio e 123,7 MiB a quente. [Série exploratória](../Temporario/perf-etapa-03/brutos/escalabilidade/resumo.txt)


## Integridade em aparelho

Com 200 notas, a referência verificou seleção e substituição no corpo da nota fixada, duas ações de desfazer e duas de refazer, salvamento na saída, mudança de estado da tarefa e persistência após alternar com a nota de 100 parágrafos. O número de ações corresponde aos grupos de edição que a injeção do ADB produziu. O teste de edição seguido da abertura enviou os toques e a tecla sem consultar a árvore de acessibilidade entre eles. A sonda observou o campo habilitado aos 93,5 ms, o foco aos 414,0 ms e a tecla aceita aos 1.029,4 ms. O último valor inclui o ritmo de emissão dos comandos e o agendamento da entrada. É uma verificação funcional da disponibilidade, sem estimativa do menor tempo possível até a digitação. [Capturas e eventos da referência](../Temporario/perf-etapa-03/brutos/confirmacao-referencia-retomada)

Na nota de 100 parágrafos, a edição exploratória inseriu e removeu os mesmos três caracteres perto do início, num trecho intermediário e no fim, nos offsets visíveis 1, 3.391 e 11.299. O texto acessível retornou ao valor anterior nos três casos. As medianas de duração dos quadros nas janelas de inserção foram 112,8, 19,5 e 21,9 ms, respectivamente, com 9, 22 e 28 quadros. As janelas incluem o estado da interface e o acompanhamento do cursor. Cada posição tem uma amostra e os valores descrevem essas interações. A verificação do trecho intermediário registrou inserção e remoção. A tentativa de localizar a nota imediatamente após voltar à Home encerrou antes de conferir a reabertura dessa série. [Quadros e comparação do texto visível](../Temporario/perf-etapa-03/brutos/edicao-nota-longa.json)

A passagem rápida por três notas registrou as aberturas em intervalos de 626 e 629 ms no mesmo PID. Cada UUID chegou ao desenho e o corpo final exibiu o texto esperado da terceira nota. [Trocas sem consulta de acessibilidade entre os toques](../Temporario/perf-etapa-03/brutos/troca-rapida/eventos.txt)

## Validação integrada e limites

A Home com índice persistido apresentou o primeiro cartão em 697,2 ms com 25 notas e em 690,2 ms com 200. As passagens de Recentes cruzaram o primeiro lote, avançaram e inverteram a rolagem com prévias disponíveis. O controle sem sondas encontrou 19,55 e 19,23 ms no P95 de topo, frente a 14,39 e 14,00 ms na Etapa 1. O aumento concentrou-se na duração CPU dos quadros e ocorreu com as mesmas fontes de produção. A conciliação do índice com alterações externas e a concorrência com escritas foram verificadas nos testes locais. O teste físico da Home registrou publicação, reconciliação e página visível, sem injetar uma escrita externa simultânea. A referência histórica debug e as condições da primeira coleta de Recentes não se reproduziram integralmente. [Relatório consolidado](desempenho-consolidado.md)

As conclusões de tempo valem para o Galaxy A06 com ART em `speed`. Permanecem abertas a contribuição de um perfil próprio na instalação padrão, a origem exata dos shaders compilados e o custo da primeira apresentação nos casos em que o quadro marcado foi descartado. A integridade de revisão e dos bytes de Markdown foi exercitada por testes do armazenamento, do histórico e da exportação. A inspeção física usa o texto acessível e os comandos da interface.

## Reprodução e estado final

A cópia de origem e o manifesto de hashes ficam sob `Temporario/perf-etapa-03`. Use o Galaxy autorizado, com USB e tela desbloqueada, e etiquetas inéditas por série.

```bash
stage=Temporario/perf-etapa-03
bash "$stage/compilar.sh" referencia
bash "$stage/compilar.sh" cache
bash "$stage/compilar.sh" controle

python3 "$stage/medir-editor.py" nova-matriz --rounds 3 --sizes 25 200 --notes 1 2 3 --integrada
python3 "$stage/resumir-editor.py" "$stage/brutos/nova-matriz"
python3 "$stage/medir-editor.py" nova-cache --apk cache --rounds 3 --sizes 25 200 --notes 2
python3 "$stage/resumir-editor.py" "$stage/brutos/nova-cache"
python3 "$stage/medir-controle-recentes.py" novo-controle
python3 "$stage/resumir-controle-recentes.py" "$stage/brutos/novo-controle"
```

O checkout terminou em `test` sobre `ad7b568`, com os dois relatórios adicionados e as alterações preexistentes preservadas. As fontes do app conferem com o manifesto inicial. As sondas, a candidata, os APKs sintéticos e os dados brutos ficam na pasta isolada do ensaio. [Estado inicial do Git](../Temporario/perf-etapa-03/brutos/git-inicial.txt) · [Estado final do Git](../Temporario/perf-etapa-03/brutos/git-final.txt)

A checagem final no Galaxy A06 confirmou a ausência de `com.vibrancy.perf.audit` e dos arquivos temporários ADB da coleta. O pacote `com.local.notedesk.android` permaneceu instalado no caminho conferido no início. [Limpeza final do Galaxy A06](../Temporario/perf-etapa-03/brutos/limpeza-final-a06.txt)
