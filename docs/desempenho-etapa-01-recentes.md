# Etapa 1 · Fluidez de Recentes

10 de dezembro de 2026 · Vibrancy 0.13.9.b.2, código 44 · Galaxy A06 SM-A065M, Android 16

## Referência física

A referência parte de `ad7b56825388e816e11f6abf3f86806e6928c5ba` com as mudanças locais e os recursos de abertura estática existentes no início do ensaio. A [cópia isolada e seu manifesto de hashes](../Temporario/perf-etapa-01/brutos/origem-sha256.txt) permitem conferir o código efetivamente compilado. O [relatório anterior](desempenho-fisico-0.13.9.b.2.md) descreve a build debug e embasa as hipóteses desta etapa. Seus percentis vieram de uma amostra por condição, com gestos distintos nas duas fases.

As builds de medição usam a variante release, `android:profileable` para o shell, e o pacote exclusivo `com.vibrancy.perf.audit`. A assinatura descartável está restrita ao ensaio. O APK debug serve para semear as notas privadas por `run-as` e abrir Recentes até materializar o índice. O APK release é instalado em seguida com os dados sintéticos preservados. Todos os APKs de medição mantêm versão e código 44 e usam ART `speed`, conferido com `pm art dump`. O perfil compilado e seus metadados aparecem em `assets/dexopt/baseline.prof` e `baseline.profm` nas builds release. Os artefatos mesclados vêm das dependências do projeto. A compilação AOT integral controla o estado ART durante as comparações e deixa em aberto o comportamento de uma instalação normal sob JIT ou `speed-profile`.

As bibliotecas usam os mesmos UUIDs, conteúdos, datas e nota fixada da massa sintética anterior. Cada rodada inicia um processo novo, com índice persistido e a lista no topo. O script aguarda a primeira prévia antes do gesto. O movimento dura 350 ms e percorre 720 px de y=1300 a y=580, em x=360. Nas séries de 25 e 200 notas, o segundo gesto segue no mesmo sentido e o terceiro inverte o segundo. Cada gesto é uma janela de `gfxinfo` separada para evitar saturar o buffer de 120 quadros. O piloto foi arquivado à parte porque o gesto inverso começou no cabeçalho. O A06 operou em 720 × 1600, densidade efetiva 320 dpi, 60 Hz e fonte 0,9, com alimentação USB e verificação térmica antes e depois de cada janela. Os gestos em série continuaram enquanto o Android reportou estado térmico 0. [Coleta física](../Temporario/perf-etapa-01/medir.py)

As janelas de topo usam Perfetto e FrameTimeline sem sondas próprias. O relatório usa a duração ponta a ponta do `gfxinfo` (`FrameCompleted − IntendedVsync`) e correlaciona o token de VSync com o trace. A duração CPU segue a janela entre o início de `doFrame` e o fim de `DrawFrame`. O overrun usa o fim efetivo da produção do quadro, considerando também `DrawFrame`, subtraído pelo deadline previsto. A proporção que perdeu o deadline conta os valores positivos desse delta. Os 16,7 ms correspondem ao período nominal de 60 Hz. O corte por período e a perda do deadline medem aspectos diferentes. O Macrobenchmark exigiria um pacote de instrumentação adicional, então a coleta reutiliza ADB e aplica a fórmula no Trace Processor local. [FrameTimeline](https://perfetto.dev/docs/data-sources/frametimeline) · [Cálculo do AndroidX](https://android.googlesource.com/platform/frameworks/support/+/dd97834aa54671ee1f56d65fa46668b4ffeb57e8/benchmark/benchmark-macro/src/main/java/androidx/benchmark/macro/perfetto/FrameTimingQuery.kt)

## Investigação do código

1. **Entrada do cartão e chegada da prévia.** `LazyColumn` compõe itens sob demanda. `rememberRecentPreview` consulta o cache na primeira composição da chave e publica o resultado em estado local. `NoteCardContent` lê esse estado e adiciona a prévia de texto após o retorno. Um compacto passa de zero a até duas linhas, com espaçamento. O destacado pode acrescentar até seis linhas, tarefas e miniaturas. A medição do texto ocorre na interface. A chamada de índice usa `Dispatchers.IO` e a montagem de `AnnotatedString`, `Dispatchers.Default`. A formatação de data roda na composição e é lembrada pelo par de datas. Chave, título de apresentação e estilo de data ainda têm trabalho local alocável, cuja contribuição precisa aparecer no trace para justificar mudanças.
2. **Antecipação e cancelamento.** Em `RecentNotes`, uma mudança nos limites visíveis cancela pelo `collectLatest` toda a iteração anterior, inclusive um UUID que ainda esteja na nova janela. A mesma prévia também pode ser requisitada pelo efeito de um cartão. A segunda leitura dentro do mutex evita duas preparações concluídas simultaneamente para a mesma chave. Há 16 mutexes distribuídos por hash do UUID, o que põe chaves que colidem na mesma fila. Um cancelamento antes da inserção permite que a solicitação seguinte refaça a leitura ou a montagem. A antecipação de prévias e a expansão de página usam hoje a constante 5, por isso as variantes alteram apenas a distância de antecipação.
3. **Custo residual e lotes.** Com prévias prontas, uma passagem ainda cria itens, mede e posiciona linhas e expande o limite em páginas de 15. `homeNotes` roda em `remember` ao mudar as entradas ou o limite. Com fixação, filtra a nota em destaque e materializa apenas a página atual. Sem fixação, usa `subList`. Os itens usam o UUID como chave e o destaque como tipo de conteúdo. No relatório debug, a fase pós-lote registrou quadros lentos mesmo quando a sonda contou zero prévias novas. O dado sustenta medir o custo residual e a paginação separadamente.
4. **Cache.** A cache LRU de 48 chaves inclui UUID, revisão, destaque, detalhes e tema. A consulta SQLite também usa UUID e revisão. Uma revisão nova tem sua própria chave e a recuperação pelo Markdown valida a revisão antes de entregar o conteúdo. Variantes de apresentação e revisões antigas podem ocupar mais de uma entrada por UUID. O percurso de ida e volta acima de 48 UUIDs avalia descartes e repetição com a capacidade atual.

## Experimentos isolados

| Condição | Mudança | Hipótese |
| --- | --- | --- |
| Altura | `NoteCardContent` reserva temporariamente duas linhas em compacto e `rememberRecentPreview` diferencia leitura pendente de prévia ausente. | Cartões que de fato têm duas linhas evitam mudar de altura quando a prévia chega. Cartões vazios ou curtos podem encolher. |
| Prefetch 0 | `RecentNotes` usa janela vazia para antecipação de prévias. | Retirar a concorrência antecipada melhora a cauda se o cartão conseguir preparar sua prévia a tempo. |
| Prefetch 2 | `RecentNotes` reduz para dois itens antecipados por direção. | Uma janela menor limita cancelamentos e trabalho fora da tela sem eliminar a antecipação. |

Os [patches isolados](../Temporario/perf-etapa-01/variantes/) preservam a paginação, as chaves da lista, o tamanho da LRU e o contrato Markdown/SQLite. As sondas de diagnóstico rodam em APK separado. Os nomes de seção distinguem composição do cartão, medição, disponibilidade, janela visível, preparação iniciada, cancelamento, descarte e expansão do limite.

## Altura dos cartões

Os valores são medianas dos percentis de três rodadas por condição. Duração e CPU em ms. A porcentagem acima de 16,7 ms é a mediana por rodada. Deadlines perdidos são contagens somadas dos quadros associados pelo FrameTimeline.

| Notas | Variante | Duração topo P50 / P95 / P99 | CPU topo P50 / P95 / P99 | Overrun topo P50 / P95 / P99 | >16,7 ms no topo | Deadlines perdidos no topo | PSS topo MiB |
| ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 25 | Referência | 11,19 / 14,39 / 15,34 | 7,96 / 11,27 / 12,09 | −8,81 / −5,61 / −4,66 | 1,92% | 0/158 | 80,31 |
| 25 | Altura | 10,88 / 14,38 / 15,07 | 7,87 / 10,93 / 12,10 | −9,12 / −5,62 / −4,93 | 0% | 0/160 | 79,42 |
| 200 | Referência | 11,05 / 14,00 / 14,65 | 7,89 / 10,91 / 12,01 | −8,95 / −6,00 / −5,35 | 1,89% | 1/161 | 80,85 |
| 200 | Altura | 9,76 / 13,08 / 13,91 | 7,50 / 10,84 / 12,08 | −10,24 / −6,92 / −5,97 | 0% | 0/162 | 81,04 |

| Notas | Variante | Duração no segundo gesto P50 / P95 / P99 | Duração na volta P50 / P95 / P99 |
| ---: | --- | ---: | ---: |
| 25 | Referência | 8,77 / 10,73 / 11,79 | 9,33 / 11,92 / 12,76 |
| 25 | Altura | 9,02 / 11,64 / 12,01 | 9,39 / 11,77 / 12,67 |
| 200 | Referência | 9,44 / 11,58 / 12,13 | 9,20 / 11,78 / 12,26 |
| 200 | Altura | 9,45 / 12,10 / 12,55 | 9,46 / 12,65 / 13,22 |

A reserva de altura foi rejeitada. O P95 de topo ficou empatado com 25 notas. Com 200 notas, o ganho mediano foi de 0,92 ms e a diferença por rodada variou de −5,01 a +0,08 ms. A referência de 200 variou de 13,78 a 18,09 ms. O segundo gesto piorou nos seis pares, e a mediana de volta subiu 0,87 ms no cenário de 200. A reserva de duas linhas ainda pode encolher quando chega uma prévia de uma linha. No cartão vazio apareceu também um espaço que persistiu depois da leitura. O patch fica na cópia isolada. [Resumo completo da comparação de altura](../Temporario/perf-etapa-01/brutos/altura-resumo.txt)

Na cauda da referência release, 7 de 12 quadros dedicaram mais de metade da duração ao intervalo entre `IntendedVsync` e `DrawStart`. Nenhum dos 12 quadros da cauda do FrameTimeline passou mais da metade antes de `doFrame`. O P95 por rodada dessa espera ficou entre 2,14 e 2,66 ms. Os dois recortes apontam para trabalho que ainda acontece antes do desenho, inclusive dentro do quadro de UI. A espera de agendamento sozinha ficou pequena no cenário com ART `speed`. As mudanças de build, ART e protocolo impedem atribuir essa diferença a uma alteração de código.

## Condições do aparelho

A triagem de altura completou as 36 janelas com status térmico 0, USB ligado e bateria reportada em 4%. A primeira tentativa de prefetch chegou ao estado 1 antes de registrar uma janela. O sensor de superfície do Android chegou a 45 °C, estado 2, durante a pausa. A coleta posterior também ficou sem amostras válidas. A remoção do pacote de ensaio foi verificada nas duas tentativas. [Registro térmico da retomada interrompida](../Temporario/perf-etapa-01/brutos/prefetch-interrompido/pausas-termicas.txt) · [Limpeza no Galaxy A06](../Temporario/perf-etapa-01/brutos/limpeza.txt)

## Janela de prefetch

As três rodadas da referência de 5 posições também servem ao comparativo de 0 e 2. A retomada agrupou rodadas por variante para reduzir instalações e recompilações, com ordem invertida entre as duas bibliotecas. O sensor de superfície registrou 42 °C e estado térmico 0 nas 36 janelas aceitas dessa retomada. A bateria continuou a 4% com USB, entre 35 e 36 °C, ligeiramente acima da série de altura. Essa diferença e a ordem por bloco limitam a interpretação de diferenças pequenas, especialmente no PSS. A janela de 0 desliga a antecipação explícita de Recentes. A composição antecipada do próprio `LazyColumn` segue ativa.

| Notas | Prefetch | Duração topo P50 / P95 / P99 | CPU topo P50 / P95 / P99 | Overrun topo P50 / P95 / P99 | >16,7 ms topo | Deadlines perdidos | PSS topo MiB |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 25 | 5 | 11,19 / 14,39 / 15,34 | 7,96 / 11,27 / 12,09 | −8,81 / −5,61 / −4,66 | 1,92% | 0/158 | 80,31 |
| 25 | 2 | 10,88 / 14,43 / 15,45 | 7,85 / 10,49 / 11,80 | −9,12 / −5,57 / −4,55 | 1,89% | 0/160 | 74,66 |
| 25 | 0 | 10,38 / 14,60 / 15,00 | 7,79 / 10,98 / 12,55 | −9,62 / −5,40 / −5,00 | 0% | 0/160 | 73,85 |
| 200 | 5 | 11,05 / 14,00 / 14,65 | 7,89 / 10,91 / 12,01 | −8,95 / −6,00 / −5,35 | 1,89% | 1/161 | 80,85 |
| 200 | 2 | 11,48 / 15,42 / 16,82 | 8,68 / 12,15 / 13,83 | −8,52 / −4,58 / −3,18 | 3,77% | 0/159 | 75,74 |
| 200 | 0 | 11,88 / 15,92 / 17,25 | 8,96 / 12,73 / 14,28 | −8,12 / −4,08 / −2,75 | 3,70% | 0/162 | 75,68 |

| Notas | Prefetch | Duração no segundo gesto P50 / P95 / P99 | Duração na volta P50 / P95 / P99 |
| ---: | ---: | ---: | ---: |
| 25 | 5 | 8,77 / 10,73 / 11,79 | 9,33 / 11,92 / 12,76 |
| 25 | 2 | 9,53 / 11,66 / 11,98 | 9,43 / 12,13 / 13,22 |
| 25 | 0 | 10,53 / 13,65 / 14,71 | 10,43 / 13,14 / 13,57 |
| 200 | 5 | 9,44 / 11,58 / 12,13 | 9,20 / 11,78 / 12,26 |
| 200 | 2 | 10,18 / 12,93 / 13,14 | 10,40 / 13,96 / 14,65 |
| 200 | 0 | 10,41 / 13,60 / 15,40 | 10,23 / 12,57 / 13,00 |

As duas reduções de prefetch ficam rejeitadas nesta triagem. Com 25 notas, o P95 de topo variou até 0,21 ms entre as medianas e a janela de 0 piorou 2,91 ms no segundo gesto, cerca de 27%. Com 200 notas, o P95 de topo piorou 1,41 ms com 2 e 1,92 ms com 0, e o P99 subiu em ambas. Os três segundos gestos das duas candidatas com 200 excederam o maior P95 observado entre as três rodadas da referência. O P95 da volta com janela 2 subiu 2,18 ms. O FrameTimeline contabilizou um deadline perdido no total das janelas de topo da referência e zero em ambas as candidatas nesse recorte, portanto a decisão se apoia na distribuição das durações e no custo que se repete ao rolar. [Resumo completo de prefetch](../Temporario/perf-etapa-01/brutos/prefetch-resumo.txt)

A triagem encerrou os três experimentos de implementação. A série de cinco rodadas e a ampliação para 10, 50 e 100 notas ficam reservadas para uma candidata com ganho repetível e acima da dispersão.

## Cache e revisão

Um teste JVM com 64 UUIDs distintos e as mesmas variantes de apresentação fez 64 preparações na ida e 16 na volta, com 48 reaproveitamentos na volta. Em outro teste, uma revisão nova do mesmo UUID carregou o texto atualizado pela chave própria. O terceiro cancelou uma preparação antes da inserção e confirmou nova leitura ao solicitar o mesmo UUID. Esses controles isolam a LRU e o cancelamento. Usar outra capacidade exige medir o custo de memória e o impacto visual no aparelho. [Testes JVM isolados](../Temporario/perf-etapa-01/referencia/app/src/test/java/com/vibrancy/android/RecentesEtapa01Test.kt) · [Resultado dos testes de cache](../Temporario/perf-etapa-01/brutos/cache-testes-jvm.xml)

## Trace de cartões, prévias e memória

O APK de diagnóstico repetiu 12 gestos de ida e 12 de volta para cada janela de prefetch, com 200 notas e aplicativo reiniciado entre condições. As três passagens voltaram à primeira nota e cruzaram 81–82 UUIDs únicos. O estado térmico permaneceu 0, com 42 °C no sensor de superfície e bateria a 37 °C. A primeira captura perdeu eventos por sobrescrita do buffer. A coleta refeita manteve FrameTimeline, as seções da aplicação e eventos Dalvik, com registro completo e zero bytes sobrescritos. As sondas pontuais substituem o Composition Tracing para este recorte. A seção de composição cobre o trecho central de `NoteCardContent`, a partir de `rememberRecentPreview`, e a de medição envolve o conteúdo do cartão. [Resumo das sondas](../Temporario/perf-etapa-01/brutos/diagnostico-resumo.json)

| Prefetch | UUIDs visíveis | Preparações concluídas / cancelamentos | Antecipadas sem visibilidade inicial / sem visibilidade em todo o percurso | Cache hits / misses / descartes | Repreparações na volta |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 5 | 82 | 126 / 1 | 3 / 5 | 1.547 / 261 / 78 | 39 |
| 2 | 81 | 118 / 4 | 1 / 2 | 647 / 251 / 70 | 35 |
| 0 | 82 | 118 / 0 | 0 / 0 | 42 / 354 / 70 | 35 |

Hits e misses contam acessos a `get`, incluindo a segunda leitura sob mutex. Cada variante registrou sete UUIDs na janela inicial. O P95 entre a primeira observação de visibilidade e a composição aplicada com a prévia foi de 18,5 ms com 5 itens, 65,1 ms com 2 e 28,8 ms com 0, em uma passagem instrumentada por condição. Para os novos UUIDs durante a rolagem, todas as primeiras observações registraram a prévia já pronta. Como o `snapshotFlow` observa visibilidade de maneira assíncrona, essa leitura tem granularidade de publicação e pode deixar passar uma transição de altura antes de observar o cartão. Os tempos não quantificam o atraso até o primeiro pixel.

O `collectLatest` cancelou uma solicitação antecipada na janela de 5 e quatro na de 2, seguidas de nova preparação para os respectivos UUIDs. Houve sete solicitações de cartões concorrentes com antecipação em cada uma dessas duas passagens, em UUIDs diferentes segundo as sondas. Com 0, a composição central foi registrada 318 vezes e a medição 305 vezes, ante 207 e 195 com 5. A altura mudou para 82 UUIDs com 0 e para sete com 5. Essa diferença é compatível com a chegada mais tardia das prévias no fluxo de layout e com o P95 maior do segundo gesto sem antecipação. Com 2, foram 208 composições, 194 medições e sete UUIDs com mudança de altura. As sondas confirmam os cancelamentos e o P99 maior na triagem, com causa específica deste último ainda em aberto.

Com a janela de 5, o P95 por chamada foi de 0,41 ms na seção central de composição, 2,34 ms na medição e 0,21 ms na montagem da prévia. Houve cinco expansões de página em cada condição. O retorno por cartões com prévias prontas ainda exige composição e layout. Segmentar textualmente a medição de texto e separar o custo da expansão do estado da lista dentro do quadro permanecem como questões abertas.

| Prefetch | PSS topo → volta (MiB) | Heap Dalvik alocado topo → volta (KiB) | Eventos de GC no trace |
| ---: | ---: | ---: | --- |
| 5 | 81,08 → 89,28 | 4.528 → 4.700 | 15 concorrentes em segundo plano e 1 explícito concorrente |
| 2 | 84,02 → 89,10 | 4.532 → 4.712 | 0 registrados |
| 0 | 82,76 → 89,98 | 4.524 → 4.736 | 0 registrados |

O descarte e a repreparação acima de 48 chaves foram confirmados. O PSS é uma amostra de todo o processo e os eventos de GC são de uma passagem instrumentada. As diferenças incluem renderização e outros estados do app ao percorrer a lista. A capacidade de 48 fica como referência até existir uma comparação que isole o ganho de outra capacidade e seu custo de memória.

## Verificação visual e funcional

No Galaxy A06, a candidata de altura foi exercitada com escala de fonte 0,9 e 1,4 aplicada apenas dentro do APK sintético, em sessão separada das medições. Foram verificados cartões compactos de prévia longa, curta e vazia, o título e a tarefa do destaque, a abertura do menu por toque longo e as ações de desafixar e fixar. A prévia longa manteve a elipse esperada após duas linhas no compacto. A nota sem corpo manteve uma lacuna na captura de fonte 0,9. A variante usava uma prévia vazia como sentinela de carregamento e a política de igualdade estrutural do Compose pode tratar a prévia vazia carregada como o mesmo valor. Um teste JVM confirmou que o estado mantém a mesma instância da sentinela ao receber uma prévia vazia estruturalmente igual. Isso explica a persistência do espaço quando o cartão entrou sem prévia no cache e reforça a rejeição da variante. [Compactos em 0,9](../Temporario/perf-etapa-01/brutos/visual-altura-0.9-compactos.png) · [Compactos em 1,4](../Temporario/perf-etapa-01/brutos/visual-altura-1.4-compactos.png) · [Fixada em 1,4](../Temporario/perf-etapa-01/brutos/visual-altura-1.4-fixada.png)

## Referência para a Etapa 2

- Referência auditável: beta local 0.13.9.b.2, código 44, com o estado de `ad7b568` e as mudanças locais inventariadas. Mantenha o comparativo da próxima etapa na mesma configuração de ART e de perfis entre as variantes que compõem aquela etapa.
- A referência de Recentes apresentou P95 de topo de 14,39 ms com 25 notas e 14,00 ms com 200. O relatório anterior em debug continua como evidência diagnóstica de outro protocolo.
- As variantes de altura, prefetch 0 e prefetch 2 estão isoladas em `Temporario/perf-etapa-01/variantes`. A triagem sustenta conservar a implementação de Recentes. A janela de prefetch de 5 e a cache LRU de 48 chaves continuam sendo os parâmetros da referência.
- Abertura da Home, reconciliação e editor permanecem fora das medições e alterações desta etapa. O comando de reprodução abaixo é específico da rolagem.

## Arquivos e escopo

O relatório é o único arquivo novo desta etapa no checkout versionável. A cópia isolada contém os patches de `NoteCardContent`, `rememberRecentPreview` e `RecentNotes`, além das sondas de `RecentPreviewCache` e do teste controlado de cache. A configuração de pacote profileable, a chave descartável, as opções de diagnóstico e a escala local de fonte pertencem apenas aos APKs sintéticos. Os SHA-256 do código e dos recursos do app continuam iguais aos capturados no início. Os ajustes locais de Biblioteca, exclusão de notas, marca e ícones foram preservados.

O Git terminou na branch `test`, seguindo `origin/test`, com as alterações locais preservadas e o novo relatório disponível para revisão. O ADB confirmou que `com.vibrancy.perf.audit` e os XMLs temporários do ensaio estavam ausentes, com `com.local.notedesk.android` ainda instalado no mesmo caminho. Os traces foram exportados pelo stdout do ADB. [Limpeza do aparelho](../Temporario/perf-etapa-01/brutos/limpeza.txt) · [Estado inicial do Git](../Temporario/perf-etapa-01/brutos/git-inicial.txt) · [Estado final do Git](../Temporario/perf-etapa-01/brutos/git-final.txt)

## Reprodução

Use o Galaxy A06 autorizado, desbloqueado e ligado por USB. Os scripts verificam serial, modelo e pacote de destino antes da semeadura e limpam o pacote sintético e o XML de acessibilidade ao sair. Execute as séries em diretórios de resultados vazios para conservar a rastreabilidade de cada rodada.

```bash
stage=Temporario/perf-etapa-01
bash "$stage/compilar.sh" referencia seed
bash "$stage/compilar.sh" altura
bash "$stage/compilar.sh" prefetch0
bash "$stage/compilar.sh" prefetch2
python "$stage/medir.py" --batch altura --variants referencia altura --sizes 25 200 --rounds 3
python "$stage/resumir.py" "$stage/brutos/altura"
python "$stage/medir.py" --batch prefetch --variants prefetch0 prefetch2 --sizes 25 200 --rounds 3 --grouped
python "$stage/resumir.py" "$stage/brutos/prefetch"
bash "$stage/compilar.sh" diagnostico-ajustavel
python "$stage/diagnosticar.py" diagnostico-ajustavel 200 5 2 0
python "$stage/resumir-diagnostico.py"
bash "$stage/compilar.sh" visual-altura
python "$stage/validar-cartoes.py"
```

A primeira verificação da referência foi executada na cópia inicial com `./gradlew --offline --no-daemon :app:testDebugUnitTest :app:lintDebug`. Passaram 89 testes, sem erros, falhas ou casos ignorados. A verificação final aprovou 93 testes, sendo 89 existentes e quatro da investigação isolada. O lint terminou sem ocorrências. [Contagem dos testes](../Temporario/perf-etapa-01/brutos/jvm-contagem.txt) · [Relatório do lint](../Temporario/perf-etapa-01/brutos/referencia-lint.txt)
