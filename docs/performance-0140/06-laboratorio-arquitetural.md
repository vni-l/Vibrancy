# Etapa 6 · Laboratório de arquiteturas de apresentação

10–11 de dezembro de 2026 · Galaxy A06 SM-A065M, Android 16 · [Protocolo](protocolo.md) · [Benchmark competitivo](04-benchmark-competitivo.md) · [Auditoria arquitetural](05-auditoria-arquitetural.md) · [Proposta de decisão](06-proposta-arquitetura.md)

## Referência e hipóteses

O laboratório usa o checkout `test` sobre `ad7b568`, com as alterações locais anteriores. As fontes e a configuração foram copiadas e verificadas por hash. Um APK release, não debuggable e profileable, contém os modos do ensaio, com um identificador passado na criação da Activity. A troca entre modos parte de um processo novo. A fonte de verdade continua sendo o Markdown. Os modos integrados ao editor experimental reaproveitam `NotesViewModel`, SQLite derivado, UUID, revisão, checkpoint, gravação atômica e histórico existentes. A assinatura de teste é descartável. [Origem](../../Temporario/performance-0140/fontes.sha256) · [Configuração original](../../Temporario/performance-0140/build.sha256) · [Patch do laboratório](../../Temporario/performance-0140/laboratorio.patch) · [Identificação do APK](../../Temporario/performance-0140/brutos/apk.sha256)

| Modo | Hipótese testada e implementação | Custo funcional e limite |
| --- | --- | --- |
| Controle | Código atual com pacote de auditoria, semeadura e sondas comuns. Home, navegação e edição preservam o fluxo real. | Referência para variantes. As sondas e o pacote sintético diferem do APK de produção. |
| A, Compose atual | A Home recebe projeção dos campos que ela e a Biblioteca leem. O editor adia a filtragem do catálogo de vínculos até abrir o seletor, excluindo a nota atual também na consulta do vínculo. | A projeção começa no conteúdo da Home, abaixo da raiz que coleta o `NotesState`. Usa o campo contínuo e a transformação Markdown atuais. |
| B, seções de apresentação | Para o corpo sem tarefas e sem anexos ou vínculos incorporados, o índice agrupa linhas completas a partir de aproximadamente 650 unidades UTF-16. O `LazyColumn` existente materializa sua janela com os campos e parser atuais. Edições locais usam ranges do corpo integral e o ViewModel conserva gravação e undo/redo globais. | A seleção e a composição IME ainda são locais ao campo materializado. Chaves por ordinal podem deslocar-se ao editar fronteiras. Linha única longa continua indivisível. As notas com blocos especiais seguem pelo controle. Prova técnica de redução de medida, sem paridade de edição contínua entre campos. |
| C, campo nativo | `AndroidView` hospeda um `EditText` único para um corpo simples. A ponte mantém o `Editable` e aplica uma diferença por intervalo em atualizações externas, preserva seleção dentro do texto e encaminha mudanças ao ViewModel. Mantém o restante da tela em Compose. | Apresenta sintaxe Markdown visível e usa o comportamento nativo de entrada e seleção. Tarefas/anexos continuam no editor atual. Decoração híbrida, seleção sobre delimitadores, ações por comandos e TalkBack equivalente precisam ser demonstrados. |
| Pisos de custo | Cinco degraus com navegação sintética. Introduzem estrutura com `Text`, estado com texto fixo, corpo completo da massa, parser e mapeamento Markdown e, por fim, os mecanismos de entrada de `MarkdownField`. | Controles de diagnóstico com scaffold simplificado e dados em memória. A Home sintética aproxima dimensões e tipografia do cartão. |

A segmentação conserva o corpo Markdown como unidade de persistência. A redução de trabalho só é aceitável se seleção, IME, comandos de edição, acessibilidade e revisão permanecerem corretos em escala.

## Método e desfechos

- Instalação sintética normal via ADB, sem forçar ART. `pm art dump` é arquivado em cada sessão. A massa vem da Etapa 4 com arquivos novos de 10.000 caracteres e nota de Unicode misto, emojis, combinantes, acentos, bidi e markup incompleto. Os arquivos de cada biblioteca têm manifesto de hash e comprimento.
- A Home e o editor são medidos por janelas distintas. O primeiro cartão com prévia útil é marcado no desenho do texto da prévia. No editor a âncora é `navigate()`, com marcos de desenho, habilitação e commit. Um alvo acessível serve apenas para achar a coordenada fora da janela. O token de desenho só gera métrica de apresentação quando pareado com quadro efetivo. Sem correlação válida, a cobertura fica explícita. As capturas finais confirmam conteúdo e comportamento no fim da janela.
- `gfxinfo` e FrameTimeline fornecem os tempos de quadro. O PSS representa o fim da janela. Os slices de recomposição, medição, layout de texto, apresentação Markdown e shaders podem se sobrepor.
- A coleta alterna a ordem por rodada e registra as condições do aparelho antes e depois. Os ensaios exploratórios informam a triagem. As metas da Etapa 4 incluem 350 ms para apresentação da Home, 100/150/70 ms de commit e P95 <16,7 ms para rolagem. [Script de coleta](../../Temporario/performance-0140/medir.py) · [Correlação e resumo](../../Temporario/performance-0140/resumir.py)

## Home e Recentes

Três rodadas por modo e tamanho, em ordem alternada, com processo frio e índice previamente preparado. A coluna principal começa na sonda de `onCreate` após `super.onCreate` e termina na apresentação do quadro em que a prévia útil foi desenhada. O Activity Manager mede outro ponto. Houve correspondência com apresentação nas 12 aberturas aceitas.

| Biblioteca | Primeiro cartão apresentado, controle → A | `TotalTime`, controle → A | PSS ao fim da janela, controle → A |
| --- | ---: | ---: | ---: |
| 25 | **528,0 → 527,6 ms** | 438 → 450 ms | 68,11 → 68,04 MiB |
| 200 | **531,4 → 504,3 ms** | 436 → 446 ms | 62,05 → 61,89 MiB |

Com 25 notas, os deltas pareados A menos controle foram **+27,2, −0,4 e −55,9 ms**. O primeiro par foi refeito após uma sobreposição do sistema no momento da captura de controle. As imagens dessa série foram removidas e o script passou a exigir a janela sintética em foco antes de preservar capturas. Com 200, os deltas foram **−14,8, +18,8 e −76,3 ms**. O primeiro cartão ficou acima da meta de 350 ms nas seis rodadas da variante. O ganho mediano é insuficiente diante da dispersão dos pares. [Par de reposição](../../Temporario/performance-0140/brutos/home-25-reprise/medicoes.jsonl)

Os slices de medição na janela da primeira apresentação somaram, em mediana, **175,7 → 99,5 ms** com 25 notas e **107,7 → 90,5 ms** com 200. Os slices de recomposição mudaram de **136,5 → 135,2 ms** e **127,5 → 133,8 ms**, respectivamente. O controle de 25 notas incluiu uma rodada de 93,0 ms de medição, e a projeção conservou a coleta do estado na raiz. Esses recortes variaram mais do que a recomposição e não se traduziram em um primeiro cartão consistentemente mais rápido.

Na Home com 25 notas, o par capturado na reposição teve **zero pixels divergentes** na área do app, fora das barras do Android. No editor de 100 parágrafos, A e B tiveram zero divergências nas três capturas iniciais contra o controle. C diferiu em **152.889 de 1.046.880 pixels** em cada captura, coerente com a exibição de fonte. A comparação cobre apenas o primeiro viewport estático. [Comparação das capturas](../../Temporario/performance-0140/brutos/equivalencia-visual.txt)

| Rolagem com 200 notas | P95 mediano, controle → A | Perda de deadline mediana, controle → A | Pareamento, controle e A |
| --- | ---: | ---: | ---: |
| Gesto rápido | **38,95 → 41,82 ms** | **28,57% → 34,69%** | 146/146 e 145/145 |
| Volta | **29,76 → 31,81 ms** | 16,67% → 16,00% | 154/167 e 151/151 |

A fica fora de integração após ganho instável de abertura e regressão na rolagem rápida. Se a hipótese for retomada, deslocar a coleta para baixo do scaffold é o próximo fator a isolar. A ampliação da projeção atual para 1.000 e 5.000 notas tem prioridade menor. [Amostras de 25 notas](../../Temporario/performance-0140/brutos/home-25/medicoes.jsonl) · [Amostras de 200 notas](../../Temporario/performance-0140/brutos/home-200/medicoes.jsonl)

Em um piloto com índice vazio e 200 notas, A apresentou o primeiro cartão em **937,0 ms** e o PSS ao fim da janela foi de 77,8 MiB. Quatro gestos atravessaram o primeiro lote de 15 e mostraram as notas 034–038. O controle do par foi invalidado por temperatura após a janela. O piloto verifica a travessia em A e não isola o custo da reconciliação ou a diferença entre variantes. [Traços do piloto](../../Temporario/performance-0140/brutos/home-vazio/) · [Correlação](../../Temporario/performance-0140/brutos/home-vazio.json)

## Piso de custo do editor

Em 25 notas, as **três rodadas por degrau** abriram a posição da nota de 100 parágrafos. Os dois primeiros degraus exibem o mesmo texto fixo curto. Os demais usam o corpo da nota longa. A apresentação conta desde a ação de navegação interna e teve correlação nas 15 aberturas. Estes são controles de custo, com mudança de carga entre degraus.

| Degrau | Apresentado, mediana [amostras] | Commit mediano | PSS mediano |
| --- | ---: | ---: | ---: |
| Estrutura e texto fixo | **87,5 ms** [88,1, 82,2, 87,5] | sem callback observado | 57,6 MiB |
| Campo com estado e texto fixo | **102,3 ms** [114,3, 102,0, 102,3] | 64,9 ms | 58,6 MiB |
| Campo com conteúdo integral bruto | **126,8 ms** [141,8, 122,0, 126,8] | 95,8 ms | 60,1 MiB |
| Mesmo corpo com transformação Markdown | **160,9 ms** [160,9, 160,3, 168,1] | 134,6 ms | 69,2 MiB |
| Campo completo com mecanismos interativos | **183,5 ms** [183,5, 214,7, 170,9] | 158,0 ms | 69,5 MiB |

A maior diferença entre medianas consecutivas ocorreu ao incluir a transformação Markdown no controle integral, cerca de **34 ms**. A leitura do corpo e a medida do texto maior já haviam acrescentado cerca de **25 ms** no degrau anterior. Os deltas descrevem caminhos completos de abertura. O último degrau carrega as funções de menu e digitação e mede só a abertura. O campo bruto de C ainda precisa incorporar as funções híbridas para ser comparado em equivalência. [Série dos pisos](../../Temporario/performance-0140/brutos/pisos-25/medicoes.jsonl)

## Equivalência estrutural dos protótipos

| Requisito | Controle | A | B | C |
| --- | --- | --- | --- | --- |
| Home, prévias, tarefas, página e visual | Referência | Mesma árvore e ações, projeção de estado | Controle na Home | Controle na Home |
| Documento integral, revisão, UUID e salvamento | Referência | Preserva | Preserva via comandos do editor original | Preserva via ponte do `Editable` para o mesmo ViewModel |
| Parser e apresentação híbrida | Referência | Preserva | Parser atual por recorte de linha; tarefas e referências retornam ao controle | Exibe fonte nas notas simples; tarefas e referências retornam ao controle |
| Seleção e composição ao cruzar regiões | Referência em corpo contínuo | Mesmo campo | **Lacuna eliminatória** entre campos. Não há seleção lógica global contínua | Um `Editable` conserva seleção nativa. Falta paridade na transição para edição híbrida |
| Undo/redo global e persistência | Referência | Mesmo histórico | Mesmo histórico lógico; restauração e foco entre regiões ainda exigem validação | Mesmo histórico aplicativo, com ponte de offsets. Comandos nativos e integração com IME exigem validação adicional |
| Acessibilidade | Semântica atual | Mesmos campos/cartões | Cada recorte expõe seu próprio campo; sem documento acessível contínuo | Descrição do corpo e widget nativo, sem prova de equivalência em TalkBack |
| Escalabilidade e manutenção | Medição integral em corpo contínuo | Pequena mudança, ainda mede integralmente | Potencial de medir só a janela. Maior risco no contrato de entrada e na âncora | Interop pequena no controle de fonte. Materializar formatação e comandos sem relayout global é o próximo teste |

Os testes JVM totalizaram **92 casos, sem falhas**. Três verificações do laboratório cobriram reconstrução exata do texto UTF-16, equivalência dos spans por faixa, offset absoluto de inserção e preservação de uma linha longa indivisível. A primeira expectativa sobre ordem da lista de spans falhou porque o parser integral agrupa tipos globalmente. A conferência foi corrigida para comparar por posição no documento, preservando a comparação de conteúdo e offsets. Essa cobertura não substitui composição de IME, seleção entre regiões, TalkBack ou verificação física de revisão gravada. [Testes](../../Temporario/performance-0140/brutos/testes-laboratorio-final.log)

No ensaio automatizado em 100 parágrafos, controle e B registraram foco e evento de edição após a entrada de um marcador sintético. A sequência interrompeu-se ao procurar nós da interface depois da inserção. Em C houve apresentação, mas a árvore acessível não forneceu ao roteiro o alvo esperado para iniciar a digitação. A última tentativa de controle e B foi encerrada quando a janela sintética perdeu o foco. Undo/redo, preservação após reabertura, seleção até o fim, IME cruzando regiões e TalkBack ficaram sem confirmação ponta a ponta. [Tentativas de interação](../../Temporario/performance-0140/brutos/funcional-n2-reprise/) · [Interrupção da última tentativa](../../Temporario/performance-0140/brutos/funcional-integridade/r1-controle-n25-n2-fria-foco-invalido.txt)

## Editor com 100 parágrafos e 25 notas

Abertura fria do editor a partir da Home já carregada. Cada modo teve três rodadas e o commit foi observado em todas. A coluna de apresentação contém a cobertura de associação do quadro marcado com o SurfaceFlinger. As medianas dessa coluna só descrevem os quadros associados.

| Modo | Commit mediano [amostras] | Apresentação associada | PSS mediano | Medição na janela, mediana |
| --- | ---: | ---: | ---: | ---: |
| Controle | **269,55 ms** [260,22, 276,79, 269,55] | 281,55 ms (1/3) | 82,12 MiB | 102,5 ms |
| A | **268,06 ms** [208,99, 268,06, 271,19] | 233,78 ms (1/3) | 81,57 MiB | 101,6 ms |
| B | **194,74 ms** [194,74, 138,30, 225,77] | 179,64 ms (2/3) | 72,32 MiB | 50,5 ms |
| C | **191,79 ms** [207,35, 191,79, 137,11] | 227,00 ms (3/3) | 74,21 MiB | 39,5 ms |

A preservação do campo integral em A manteve praticamente o mesmo commit mediano. B reduziu em **28%** o commit mediano e aproximadamente à metade os intervalos de medição observados. C reduziu em **29%** o commit com outro campo e sem transformação híbrida equivalente. B e C ainda ficaram acima da meta de 150 ms no conjunto. A cobertura de apresentação é insuficiente para ordenar os modos pela primeira visualização. [Amostras e janelas aninhadas](../../Temporario/performance-0140/brutos/editor-25.json) · [Coleta física](../../Temporario/performance-0140/brutos/editor-25/medicoes.jsonl)

## Editor com 10.000 caracteres e 200 notas

Três aberturas frias por modo, em ordem alternada. O cenário parte da mesma Home e usa o corpo exato da nota 006. A cobertura da apresentação é apresentada por modo. PSS foi amostrado ao fim de cada janela.

| Modo | Commit mediano [amostras] | Apresentação associada, mediana e cobertura | PSS mediano | Medição na janela, mediana |
| --- | ---: | ---: | ---: | ---: |
| Controle | **289,68 ms** [257,67, 293,43, 289,68] | **322,89 ms** (3/3) | 89,28 MiB | 136,8 ms |
| A | **265,57 ms** [265,57, 250,69, 269,64] | **301,00 ms** (3/3) | 90,66 MiB | 131,7 ms |
| B | **143,46 ms** [202,24, 143,46, 137,51] | **180,67 ms** (3/3) | 77,69 MiB | 44,8 ms |
| C | **172,90 ms** [208,47, 172,90, 139,30] | **180,37 ms** (2/3) | 77,94 MiB | 31,4 ms |

B reduziu a mediana em **50% no commit** e **44% na primeira apresentação associada**. O commit de B ficou perto de 202 ms em uma das três rodadas, e os 143,46 ms são deste documento, distinto dos 100 parágrafos usados na meta de 150 ms. A vantagem física justifica o próximo protótipo com sessão única. O teste de C mantém a apresentação em sintaxe visível, com cobertura de apresentação incompleta. A ganhou menos de 9% no commit e teve PSS mediano ligeiramente maior. [Série de 200 notas](../../Temporario/performance-0140/brutos/editor-200/medicoes.jsonl) · [Dados correlacionados](../../Temporario/performance-0140/brutos/amostras.json)

No único bloco de reabertura, os commits de controle, A e C foram **193,15**, **183,56** e **169,24 ms**. O controle e A apresentaram o quadro marcado em 215,55 e 201,00 ms. Em C não houve associação válida na reabertura. A tentativa quente de B saiu para o launcher e ficou sem amostra. As aberturas frias mantêm suas três observações por modo. [Falha registrada de reabertura](../../Temporario/performance-0140/brutos/editor-200/r3-b-n200-inconclusivo.txt)

## Notas curtas, interativas e Unicode

Uma abertura fria por célula com 200 notas. Cada valor em milissegundos mostra commit / primeira apresentação associada. Depois da primeira tentativa interrompida por perda de foco, a reposição produziu nove amostras válidas.

| Documento | Controle | B | C |
| --- | ---: | ---: | ---: |
| Curta, 48 caracteres | 141,2 / 161,1 | 200,3 / 205,1 | 134,2 / 149,2 |
| Blocos interativos | 373,2 / 393,8 | 347,0 / 370,2 | 304,6 / 331,9 |
| Unicode misto e Markdown incompleto | 184,8 / 184,8 | 197,5 / 222,3 | 112,7 / 152,0 |

A nota interativa usa o editor atual nos três modos. A variação nessa linha mede a dispersão observada de um caminho compartilhado. B usa uma só seção nas duas notas curtas. B e C ficaram acima dos 100 ms de commit na nota curta fria. As aberturas de Unicode incluem emojis, acento combinante e texto bidirecional. Inserção e seleção nesses pontos continuam por validar. [Amostras correlacionadas](../../Temporario/performance-0140/brutos/editor-casos-reprise.json)

## Escala do editor

Piloto de abertura com uma amostra fria por célula. O seletor de notas continua fora da janela. Documentos de 50 mil e 100 mil caracteres têm, respectivamente, 419 e 831 linhas no corpus. Esse formato permite medir materialização parcial. A linha única extrema ficou coberta pelo teste do índice em JVM.

| Biblioteca | Corpo | Commit, controle → B | Apresentação, controle → B | PSS, controle → B |
| --- | --- | ---: | ---: | ---: |
| 1.000 | 50.000 caracteres | 1.252,3 → 323,4 ms | **1.291,2 → 340,2 ms** | 410,9 → 254,6 MiB |
| 1.000 | 100.000 caracteres | 4.201,2 → 149,6 ms | **4.216,6 → 172,6 ms** | 685,9 → 634,3 MiB |
| 5.000 | 50.000 caracteres | 1.331,8 → 197,8 ms | 1.368,6 ms → quadro de B sem associação | 334,3 → 268,2 MiB |
| 5.000 | 100.000 caracteres | 4.241,5 → 150,2 ms | **4.262,4 → 172,2 ms** | 684,9 → 659,7 MiB |

Com 100 mil caracteres, B preservou a vantagem de abertura nos dois tamanhos de biblioteca, com uma amostra por condição, e o PSS ainda passou de **630 MiB**. O heap nativo respondeu por cerca de 582 MiB na fotografia de B com 1.000 notas. O piloto mede abertura e PSS ao fim da janela. Para qualificação, ainda faltam repetição, latência tecla→pixel, rolagem longa, retorno e memória residual. [Amostras de 1.000 notas](../../Temporario/performance-0140/brutos/escala-1000.json) · [Amostras de 5.000 notas](../../Temporario/performance-0140/brutos/escala-5000.json)

Em uma série separada com heapprofd, 200 notas, corpo de 10 mil caracteres e amostragem de `libc.malloc` a cada 16 KiB, os bytes nativos alocados desde o início do perfil passaram de **9,35 para 2,94 MiB** no par controle → B. Os bytes vivos estimados no único snapshot utilizável por modo foram **0,79 e 0,91 MiB**. O PSS ao fim da janela foi de **98,5 e 85,0 MiB**. Esses valores descrevem uma janela instrumentada curta. A origem do PSS alto nos documentos extremos e a retenção após o retorno seguem abertas. [Perfil separado](../../Temporario/performance-0140/brutos/heap-200.json) · [Perfetto heapprofd](https://perfetto.dev/docs/data-sources/native-heap-profiler)

## RenderThread e primeira materialização

A abertura fria de 100 parágrafos mostrou custo gráfico variável entre rodadas. O controle registrou 30,2 ms de compilação de shaders na primeira janela e cerca de 0,6 ms nas outras duas. No campo nativo, uma janela acumulou **112,6 ms** de compilação apesar do baixo tempo de medição de C na rodada. Os slices gráficos podem coincidir com outras fases. Na nota de 10.000 caracteres, o controle acumulou 12,2–42,1 ms de compilação nas janelas frias e zero na única janela quente. A contribuição do cache e a atribuição a um elemento ou chave de shader seguem em aberto. Todos os modos foram executados sem preparação gráfica antecipada.

## Reprodução

1. Use a cópia `origem` e preserve os manifestos de hash. Para refazer a árvore modificada, copie a origem para um diretório novo e aplique `laboratorio.patch` a partir da raiz da cópia. `lab` contém a árvore exata da implementação experimental. A identidade de cada variante é o valor de `lab_mode`. `compilar.sh` usa `lab` e verifica o checkout de origem, compila e assina apenas o APK sintético.
2. Gere ou confira o corpus com `corpus.py`. As notas 001–007 incluem curta, 100 parágrafos, blocos, 50 mil, 100 mil, 10 mil e Unicode/markup incompleto. `--sizes` permite preparar tamanhos específicos em diretório novo. A variante de transporte para 5.000 notas reduz o argumento de 167.036 para 88.284 bytes omitindo o diretório central ZIP. A leitura sequencial foi verificada contra os bytes de todos os 5.000 documentos.
3. No Galaxy autorizado, rode uma sessão por conjunto de condições, usando caminho novo de saída. `medir.py` confirma o APK por SHA-256 e verifica o pacote real. Cada execução remove o pacote temporário e o XML próprio, e registra a limpeza.

```bash
p=Temporario/performance-0140
bash "$p/compilar.sh"
python3 "$p/corpus.py" "$p/corpus"
python3 "$p/medir.py" "$p/brutos/rep-home" --scope home --size 200 --modes controle a --rounds 3 --scroll
python3 "$p/medir.py" "$p/brutos/rep-pisos" --scope piso --size 25 --notes 2 --modes minimo estado texto markdown interativo --rounds 3
python3 "$p/medir.py" "$p/brutos/rep-editor" --scope editor --size 25 --notes 2 --modes controle a b c --rounds 3
python3 "$p/medir.py" "$p/brutos/rep-escala" --scope editor --size 5000 --notes 4 5 --modes controle b --rounds 1
python3 "$p/medir.py" "$p/brutos/rep-heap" --scope editor --size 200 --notes 6 --modes controle b --rounds 1 --heap
python3 "$p/resumir.py" "$p/brutos/rep-resumo.json" "$p/brutos/rep-home" "$p/brutos/rep-pisos" "$p/brutos/rep-editor"
```

O consolidado contém **86 janelas** das séries de desempenho, com os dois perfis instrumentados identificados à parte. Quando o primeiro quadro foi descartado, sem outra sonda de conteúdo para identificar o sucessor, o valor de apresentação fica ausente. Os PNGs aceitos exigem foco da janela sintética antes e depois da captura. [Resultados consolidados](../../Temporario/performance-0140/brutos/resultados-etapa6.json)

## Encaminhamento

A permanece fora de integração por ganho inconsistente na Home e regressão na rolagem rápida. B fornece evidência para virtualizar a apresentação, com seleção e IME globais ainda por demonstrar. C permanece como referência de custo de layout em fonte visível. A proposta prioriza uma sessão única que conserva offsets, revisão e checkpoint, com a janela visual reconstruível e retorno ao campo existente ao reabrir a nota. [Proposta de arquitetura e reversão](06-proposta-arquitetura.md)

As verificações de SHA-256 das fontes e do build passaram contra o checkout original. A aplicação do patch foi conferida na cópia de origem. Os arquivos de produção mantiveram as alterações preexistentes. Os scripts, o patch, o APK sintético e as capturas ficam no laboratório ignorado pelo Git. A limpeza final do Galaxy verificou a ausência do APK de auditoria e dos 15 XMLs temporários registrados, além da presença do pacote real. [Estado inicial](../../Temporario/performance-0140/git-inicial.txt) · [Estado final](../../Temporario/performance-0140/git-final.txt) · [Limpeza do aparelho](../../Temporario/performance-0140/brutos/limpeza-final.txt)
