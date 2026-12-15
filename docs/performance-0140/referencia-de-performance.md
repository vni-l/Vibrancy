# Vibrancy · Referência reproduzível de performance

[Protocolo do ciclo](protocolo.md) · [Metas e jornadas](04-benchmark-competitivo.md) · [Resultados do ciclo](relatorio-consolidado-0140.md)

## Identificação e condições

1. Registre `git rev-parse HEAD`, `git status --porcelain=v1 -uall` e hashes de `app/src`, `app/build.gradle.kts`, `settings.gradle.kts`, `gradle.properties` e wrapper. Preserve patches locais de entrada. Faça a build em cópia isolada fiel ao checkout.
2. Registre SHA-256 do APK, variante, pacote, versão/código, se é release/profileable, `baseline.prof`/`.profm`, presença de Startup Profile, configuração R8, mapeamento e tamanho. Guarde `badging` e manifesto mesclado. O controle de referência do ciclo usa o pacote sintético `com.vibrancy.perf.audit`.
3. Use o Galaxy A06 autorizado `R9XX901CBAM`, Android 16, 720 × 1600, 320 dpi, 60 Hz, fonte 0,9, animações 1,0, alimentação USB e estado térmico 0. Se a configuração observada divergir, registre o desvio e forme nova série. Preserve configurações globais e dados reais. Confirme o pacote sintético em foco antes de qualquer input. Concorrentes e APK adicional de instrumentação exigem autorização específica.
4. Separe instalação normal, instalação com metadados de perfil ou `speed-profile`, `verify` controlado e `speed` diagnóstico. Arquive `pm art dump` antes/depois. Em comparações R8/Startup, mantenha a mesma arquitetura, massa e contrato de UI. Em comparações de perfis, documente artefato, layout de DEX e modo ART como fatores independentes. [Auditoria ART e build](08-runtime-distribuicao.md)

## Matriz representativa para a próxima candidata

| Biblioteca | Documentos e cenários essenciais | Evidência de referência disponível |
| ---: | --- | --- |
| 10 | Curta. Primeira instalação, índice vazio, voltar e rolar dentro de um lote. | Piloto em debug. |
| 25 | Curta, 25 parágrafos e 100 parágrafos. Processo frio/quente, índice vazio/persistido, seleção e histórico. | Home e editor release, além de prova funcional. A nota de 25 parágrafos foi explorada na Etapa 3. |
| 50 | Curta e blocos complexos. Cruzar lote, inversão e reabertura. | Piloto em debug. A matriz release está pendente. |
| 100 | Curta, 25 parágrafos e blocos complexos. Cache frio/aquecido, importação e exclusão. | Piloto em debug. A matriz release está pendente. |
| 200 | Curta, 100 parágrafos, blocos complexos, 10 mil e 50 mil caracteres. Comparação de instalação, três gestos, troca rápida, 30 teclas a 8 Hz e posições inicial, média e final. | Referência física mais ampla. Digitação correlacionada por tecla segue pendente. |
| 500 | Curta e 10 mil caracteres. Índice vazio/persistido, paginação durante escrita, conflito externo e revisão. | Diagnóstico de catálogo. |
| 1.000 | Curta e 50/100 mil caracteres. Rolagem durante reconciliação, pico, retorno e repouso. | Referência física e pilotos de escala. |
| 5.000 | Curta, 50/100 mil caracteres. Semeadura, primeira página, nota fixada antiga, edição nos extremos, repetição de navegação e sessão de 20–30 min. | Aberturas exploratórias com uma rodada por condição. |

Use arquivos sintéticos idênticos nos pares. O corpus das Etapas 4 e 6 traz curta, 100 parágrafos, blocos interativos, 10/50/100 mil caracteres e uma nota de Unicode misto. Para a nota de 25 parágrafos e os blocos adicionais, registre tamanho em UTF-16, bytes UTF-8, número de linhas e hash por UUID. Assegure cobertura de emojis, combinantes, bidi, CRLF, Markdown incompleto, tarefas, vínculos e anexos. [Gerador](04-gerar-corpus.py) · [Corpora da Etapa 6](../../Temporario/performance-0140/corpus.py) · [Exploração com 25 parágrafos](../desempenho-etapa-03-editor.md#escalabilidade-da-preparação)

## Execução mínima e comandos

```bash
git rev-parse HEAD
git status --porcelain=v1 -uall
sha256sum --quiet -c Temporario/performance-0140/fontes.sha256 Temporario/performance-0140/build.sha256
```

O comando de hashes comprova equivalência à origem histórica. Para uma candidata nova, gere seus próprios manifestos e registre a diferença. Na cópia de teste execute `./gradlew --offline :app:testDebugUnitTest :app:lintDebug :app:lintRelease`. A suspensão da autorização ou a ausência do dispositivo impede o teste físico dependente. Os comandos seguintes reproduzem séries já definidas sobre o APK específico de cada roteiro.

```bash
stage=Temporario/performance-0140
python "$stage/medir.py" "$stage/brutos/referencia-home-AAAAMMDD" \
  --scope home --modes controle --size 200 --index persistido --rounds 3 --scroll
python "$stage/medir.py" "$stage/brutos/referencia-editor-AAAAMMDD" \
  --scope editor --modes controle --size 25 --index persistido --notes 1 2 --rounds 3 --warm
python "$stage/resumir.py" "$stage/brutos/referencia-AAAAMMDD.json" \
  "$stage/brutos/referencia-home-AAAAMMDD" "$stage/brutos/referencia-editor-AAAAMMDD"
```

Use nomes inéditos de saída e mantenha os traces. O roteiro da Etapa 6 valida o hash do APK do laboratório. Para aplicar a mesma medição a uma candidata, gere um APK isolado com sondas equivalentes e os guardas de serial, pacote, hash e tela. Registre hash da configuração Perfetto e do script. [Coleta da Etapa 6](../../Temporario/performance-0140/medir.py) · [Correlacionador](../../Temporario/performance-0140/resumir.py) · [Infraestrutura da Etapa 8](../../Temporario/performance-0140/etapa-08/runtime.py)

## Pontos temporais e integridade

- Para Home, registre toque externo, primeiro quadro da Activity, `onCreate`, publicação de página, desenho do cartão, quadro apresentado e retorno interativo. Prepare séries separadas para a primeira instalação, índice vazio, índice persistido e retomada no mesmo PID.
- Para Recentes, fixe gesto, caminho inicial, cache e velocidade. Registre P95 entre VSync previsto e fim da produção, deadlines do FrameTimeline, pior quadro, perdas consecutivas, PSS e relação com a reconciliação. Mantenha percursos de topo, após lote, inversão e fling em séries separadas.
- Para editor, correlacione `navigate()`, commit, primeiro corpo apresentado e tecla→caractere apresentado. Dê cobertura por tipo de documento e condição. Em quadros descartados registre o primeiro posterior com conteúdo confirmado. Marque ausência de correlação explicitamente. Para as metas externas use evento de toque ou teclado na mesma base de tempo ou vídeo de pelo menos 120 fps com resolução temporal declarada.
- Em integridade, registre montagem da massa, bytes esperados antes/depois, revisão, UUID, checkpoint, arquivo exportado e texto após reabertura. Exercite desfazer/refazer, seleção entre regiões, IME, Unicode, concorrência de escrita e paginação, rascunho sob interrupção, reconstrução de índice, importação/exportação em caminhos suportados e TalkBack. Use notas sintéticas e compare bytes fora da janela cronometrada.
- Para memória, amostre PSS e heap nativo na Home estável, na abertura, após retorno e após 30 s de repouso. Compare três ciclos com o mesmo padrão de navegação. Se viável, repita por 20–30 min e registre CPU, alocações, GC e temperatura. Preserve separadamente amostragem instrumentada e sessões representativas.

Use três rodadas independentes para triagem e ao menos dez pares alternados quando viável para aceite. Preserve cada observação, mediana, intervalo, dispersão, cobertura e ordem. Uma execução interrompida por foco ou térmica fica registrada com seu motivo. Verifique ao fim a ausência do pacote e dos caminhos sintéticos exatos criados na sessão e confirme o caminho do app real. [Formato e fórmulas da Etapa 4](04-benchmark-competitivo.md#coleta-e-interpretação)
