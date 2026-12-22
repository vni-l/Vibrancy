# Ensaio da fundação do espaço

Execute na raiz do projeto no Dev-main. A instrumentação é um APK auxiliar testOnly, assinado com a chave Debug local existente, sem Activity ou permissões próprias. A única instalação alvo é a Lab depurável. A sonda não inicia MainActivity. Não execute se a Lab estiver em uso, com trabalho pendente ou sem a concessão de leitura e escrita exclusiva de VibLab62. Não execute na Beta. A sonda usa o provedor SAF real através da concessão persistida e subpastas novas. Não altera a seleção do aplicativo.

## Preparar e conferir

1. Confira o modelo, SDK, versão, SHA-256 instalado e pacote. Use `adb devices -l`, `adb -s SERIAL shell getprop ro.product.model`, `adb -s SERIAL shell getprop ro.build.version.sdk`, `adb -s SERIAL shell dumpsys package com.local.notedesk.android.lab` e `adb -s SERIAL shell pm path com.local.notedesk.android.lab`. Calcule `sha256sum` do APK apontado pelo último comando no aparelho. Confira a concessão no serviço de permissões, filtrando por VibLab62. Não examine a coleção pai.
2. Para uma nova reprodução, preserve os arquivos existentes de `Temporario/b64/etapa1`. Use os conjuntos já validados. Para gerar do zero em diretório novo, rode `python3 tests/b64/corpus.py`. O gerador recusa sobrescrever pastas. Semente 6401, UUID v4 determinístico, profundidades 0 a 5. Cada nota aponta para as duas seguintes em anel e três imagens compartilhadas. A nota de índice zero recebe dois vínculos. Há cinco arquivos grandes em `large`, 21 PNGs de entrada inéditos no conjunto separado e casos inválidos em `adversarial`.
3. Rode `python3 tests/b64/corpus.py 1000 CAMINHO_DA_COPIA` para conferir arquivos e referências da coleção inalterada por um leitor POSIX independente. Repita para 25, 200 e large. A única entrada adicional aceita é attachments/.nomedia. O leitor confere bytes e caminhos originais e não valida renomeações portáteis.
4. Execute `./gradlew --offline :app:testDebugUnitTest :app:lintDebug`, `bash tests/b64/saf.sh` e `python3 -B tests/test_distribution.py`. O simulador usa as classes Debug e um provedor local de teste com arquivos reais em disco. Não participa do build do aplicativo. Guarde os resultados separadamente das medições Android.

## Executar no A06

Com as classes Kotlin Lab correspondentes ao APK já geradas, `bash tests/b64/build.sh` monta apenas a sonda em `Temporario/b64/etapa1/probe-build/`. Para a coleta original, o fonte exato está em `runner-used/` e o auxiliar em `probe/probe.apk` sob a mesma etapa. O roteiro atualizado aceita os construtores das duas etapas. Não confunda a sonda com uma distribuição. Confira o certificado dos dois APKs com apksigner. Instale com `adb -s SERIAL install -t CAMINHO_DA_SONDA` somente em dispositivo de teste autorizado sem auxiliar prévio. Nunca substitua a Lab para obter a base anterior.

Com o aparelho reservado para os ensaios, rode `python3 tests/b64/measure.py SERIAL`. O padrão é uma verificação curta de 25 notas, uma reconstrução, uma reabertura e uma exportação por formato. Não basta para conclusões estatísticas. A bateria de referência com várias rodadas requer a opção explícita `--full` e uma janela longa autorizada. A configuração exige o hash da Lab.3 por padrão. Para a candidata autorizada na etapa de comparação, use LAB_SHA256 com o hash aprovado do artefato daquela etapa. Confirme a compatibilidade da sonda antes de reutilizá-la. Preserve cópias separadas dos resultados. A sonda pode levar horas quando o provedor é lento. Ela inicia processos de instrumentação, usa somente diretórios novos dentro de VibLab62 e escreve bancos e arquivos auxiliares com nomes da execução. Cada diretório B64 iniciado por este roteiro é sintético. Evite abrir o pai na Lab.3 enquanto ele contiver as cópias, pois a versão antiga percorre a árvore inteira.

Cada execução registra comandos, retornos, duração externa, condições e saídas por cenário. Após cada série rode `python3 tests/b64/summary.py B64_ID [B64_OUTRO_ID]` com os identificadores daquela versão. Separe raw.csv e summary.csv por versão antes de processar a próxima. Grupos incompletos ou aquecimento não entram no cálculo. P95 por posto superior, mediana convencional, mínimo, máximo e desvio absoluto mediano (MAD). Cronômetro monotônico interno em nanossegundos. Os tempos externos incluem ADB e inicialização da instrumentação.

| Métrica | Delimitação |
| --- | --- |
| E01 | Processo de instrumentação novo, índice da rodada anterior, refresh, primeira página e reconciliação. Não mede a Activity até o desenho do primeiro quadro. |
| E02 | Banco de cache novo por cópia, contador de notas, primeiro lote publicado e reconciliação. Sem contadores internos de bytes ou consultas. |
| E03 | Leitura da nota zero e decodificação serial das três fotos, seguida de ampliação da primeira. Os tempos são cumulativos. Sem cache de bitmaps da interface. |
| E04 | Salvar uma linha com revisão. A reversão do texto é preparação fora do tempo medido. Sem latência de teclado ou navegação. |
| E05 | Ida da raiz a d0 com dois vínculos recebidos. Volta fora da amostra. A Lab.3 atualiza o inventário ao mover. Sem injeção de índice obsoleto. |
| E06 | Bytes preparados de cada PNG, gravação inédita e segunda inserção com o mesmo nome devolvido. A coleção cresce igualmente a cada rodada. Sem seletor. |
| E07 | Preparação local a partir do SAF e inspeção por formato. Restauração em destino novo pelo SAF com validação e releitura por revisão. A medição não inclui o seletor nem a cópia final do pacote para outro provedor. |
| E08 | PSS pontual do processo após operações. Não equivale a pico contínuo ou a medida de rolagem. Não inferir leituras nem ausência de ANR dessas amostras. |

Na bateria completa, operações curtas e movimentações usam uma passagem de aquecimento e vinte medições. As operações longas usam cinco cópias. Compare no mesmo A06, registrando viés da ordem, bateria, temperatura, espaço disponível e carga. As metas prévias são integridade integral, mediana de abertura, salvamento e movimento até +10%, p95 até +20%, reconstrução, transferência e PSS até +20% em cenários equivalentes. Exija ausência de perdas, associação silenciosa, ANR ou queda e confira separadamente se houve varredura ou rehash alheio. Não extrapole uma fase parcial para o fluxo completo. Os ensaios de interface exigem base sintética selecionada pelo SAF sem inventariar o pai, medições separadas e registro do estado final.

## Etapa 2 em JVM

Com as classes Debug de `./gradlew --offline :app:testDebugUnitTest` e o corpus de 25 já preparado, rode `bash tests/b64/saf.sh`. O simulador grava uma árvore nova em Temporario/b64/etapa2. Passe o caminho impresso em evidence para `python3 tests/b64/check_content.py CAMINHO`. O leitor independente verifica os destinos Markdown simples, bytes, SHA-256, dados PNG e a edição externa. O tempo e o RSS são do processo Java inteiro. Nenhum dispositivo é necessário.
