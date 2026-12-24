# Versões e distribuição do Vibrancy

## Beta 0.13.9-b.7

24/12/2026 · Preview, código 70, pacote `com.local.notedesk.android`. Promoção da Lab.3 com R8, redução de recursos e Baseline Profile. APK em `Beta-teste/Vibrancy-0.13.9-b.7.apk`. Mantém a organização da b.6. Os resultados abaixo foram medidos em builds de teste, com dados sintéticos. Lint Beta com zero erros e nove avisos.

SHA-256 · `67a83057bc9802a01726daef9063413773de4d3b8e4aefcf96ef40db6abbf4da`

## Lab.3 da b.7

24/12/2026 · `0.13.9-b.7-lab.3`, código 69, arquivada em `Lab/Lab-b.7/` e instalada no A06 sobre a Lab.2. A exportação lê até quatro notas pequenas por vez e grava imagens de pelo menos 64 KiB sem recompressão, exceto BMP. A leitura do ZIP usa o tamanho declarado com conferência de limites, fim do arquivo e CRC. O editor evita validar o formato duas vezes e a gravação reutiliza o SHA-256 do anexo no registro de recuperação.

Em builds Lab temporárias no A06 com 500 notas e 24 PNGs sintéticos, a mediana de três preparações do ZIP caiu de 20,50 s para 11,56 s. O ZIP cresceu 1,4%. Os 524 arquivos da cópia final coincidiram byte a byte com o conjunto original. Uma rodada por versão para inserir os 24 anexos (11,82 s → 10,41 s) e reinseri-los (2,38 s → 2,22 s), sem duplicação. A leitura verificada dos 24 PNGs passou de 2,22 s para 2,28 s na mediana de três rodadas. Medições do armazenamento, sem seletor ou renderização do editor. 153 testes unitários e 142 verificações SAF aprovados.

SHA-256 · `6350f4927b0f7a847cf69b67973599f737befe9cc6ecdeeaeba90414170f6506`

## Lab.2 da b.7

24/12/2026 · `0.13.9-b.7-lab.2`, código 68, arquivada em `Lab/Lab-b.7/` e instalada no A06. Importação de até três notas de 256 KiB cada por lote, com recuperação independente. Imagens e notas maiores seguem em série. O inventário confere todas as pastas, consulta até quatro em paralelo e reaproveita entradas e mapas de identidade válidos.

No A06, os testes em raízes isoladas com 250, 500 e 1.000 notas passaram na b.6 e nas duas Labs da b.7. Os arquivos coincidiram por SHA-256. Com 1.000 notas e 40 PNGs, a Lab.2 importou em 170,33 s e atualizou o inventário após edição externa em 1,47 s (mediana de três consultas). Uma importação por tamanho e versão em builds de teste equivalentes.

SHA-256 · `6957e86febfb304f904c6b2850aec1b957878dfb22242ecbeb7d4102e5c5e6df`

## Lab.1 da b.7

24/12/2026 · `0.13.9-b.7-lab.1`, código 67, arquivada em `Lab/Lab-b.7/`. Pacote depurável separado da Beta. Leituras SAF em pares na varredura, na exportação e na validação final da restauração. Consultas reduzidas para conferir nomes e localizar anexos. A série b.7 começa com os padrões Gradle atualizados. Informe outro número de Lab e código para o próximo APK.

SHA-256 · `b2bf841ff3c570f7b86c5ac68b6979a2f0a4c17e23836547bc8de10fc185f5c8`

## Beta local 0.13.9-b.6 e Lab.10

24/12/2026 · Beta otimizada, código 66, em Beta-teste/Vibrancy-0.13.9-b.6.apk. Arquivos novos usam o título físico. Notas UUID.md da b.5 com cabeçalho inicial preservam o título interno. O pacote independente de validação com código 65 foi removido. O código 63 identificou a candidata interna anterior, não distribuída.

24/12/2026 · 0.13.9-b.6-lab.10 arquivada com código 64. Compatibilidade de títulos da b.5 sem conversão.

22/12/2026 · 0.13.9-b.6-lab.9 arquivada com código 62. Removida a importação avulsa de Markdown dos Ajustes.

## Lab.8 da b.6

0.13.9-b.6-lab.8 arquivada em 22/12/2026 com código 61 e vibrancyLab=8. Capturas JPEG e PNG com metadados finais.

## Lab.7 da b.6

0.13.9-b.6-lab.7 arquivada em 22/12/2026 com código 60 e vibrancyLab=7. Recentes sem caminho da pasta.

## Lab.6 da b.6

0.13.9-b.6-lab.6 arquivada em 22/12/2026 com código 59 e vibrancyLab=6. Aviso de título repetido no topo e nova tela de armazenamento.

## Lab.5 da b.6

0.13.9-b.6-lab.5 arquivada em 22/12/2026 com código 58 e vibrancyLab=5. Ambos ocupados. Os parâmetros foram passados explicitamente.

## Canais e pastas

| Canal | Versão | Pasta local | Finalidade |
| --- | --- | --- | --- |
| Lab | Versão de base seguida de `-lab.N` | `Lab/` | APK depurável com pacote isolado para implementação, diagnóstico e testes via ADB. |
| Beta | `x.y.z-b.N` | `Beta-teste/` | Build otimizada para uso e diagnóstico. |
| Candidata estável (RC) | `x.y.z-rc.N` | `Beta-teste/Rc-estável/` | Build otimizada para validação final antes da estável. |
| Estável oficial | `x.y.z` | `Oficial-release/` | Distribuição estável após aprovação. |

`N` é um inteiro positivo sem zero inicial. Essas pastas são locais e ignoradas pelo Git. A partir de `0.13.9-b.4-lab.1`, o Lab enumera os experimentos da mesma base com `-PvibrancyLab=N` (padrão 1). Avance o número a cada novo APK. O arquivador preserva o SHA-256 no nome e recusa reutilizar o número com bytes diferentes. Os Labs 1 a 8 usaram o código 46. A beta local `0.13.9-b.4` passou de 46 para 47 ao incorporar a Lab.8. A preview final `0.13.9-b.4` usa código 48. A série `0.13.9-b.5` usou os códigos 49 (Lab.1), 50 (Lab.2), 51 (Lab.3), 52 (Beta local inicial) e 53 (atualização da Beta).

O `versionCode` Android deve crescer a cada build distribuída, inclusive entre Beta, RC e estável. A preview `0.13.9.b.3` usou código 45 e a `0.13.9-b.4` usa código 48. O número de versão do app deve corresponder ao do APK; a transição de canal não implica que os APKs sejam byte a byte iguais.

## Arquivo local da b.6

A partir da preparação da Lab.4, use `Lab/Lab-b.6/` para os novos APKs experimentais de `0.13.9-b.6` e para acesso às análises da série. O relatório de cada estudo fica na Vault, com um link local em `Lab/Lab-b.6/Analises/`. As evidências sintéticas desta reformulação ficam em `Temporario/b64/`, separadas por etapa. As Labs 1, 2 e 3 permanecem nos caminhos antigos em `Lab/`. O arquivador consulta a árvore inteira ao verificar colisões. A preparação da Lab.4 não reserva o código 57 nem constitui distribuição.

## Gerar e arquivar

A 0.13.9-b.6-lab.4 foi arquivada em 22/12/2026 com código 57, usando explicitamente `-PvibrancyLab=4 -PvibrancyVersionCode=57`. O número está ocupado. Os padrões do Gradle foram preservados.

A 0.13.9-b.6-lab.3 foi arquivada com código 56 e vibrancyLab=3, padrões atuais do Gradle. A Lab.2 usou 55 e vibrancyLab=2. Esses valores já estão ocupados.

A primeira Lab da b.6 usa a base `0.13.9-b.6`, código 54 e `-PvibrancyLab=1`. Esses valores geraram `0.13.9-b.6-lab.1` na variante Lab. O código 54 está reservado para esse APK já arquivado. A Beta b.6 continua aberta. Para um novo artefato de distribuição, informe ambos explicitamente nas propriedades do Gradle ou atualize os valores padrão em `app/build.gradle.kts`. Os exemplos abaixo usam `x.y.z` e `N` como marcadores: substitua-os por números reais e escolha um código superior ao de todas as instalações que receberão a atualização.

```sh
# Teste isolado, com depuração e assinatura local de desenvolvimento
./gradlew :app:archiveLab -PvibrancyVersion=x.y.z-b.N -PvibrancyVersionCode=CODIGO -PvibrancyLab=NUMERO

# Beta, candidata RC ou estável: o formato seleciona o canal
./gradlew :app:packageUpdate -PvibrancyVersion=x.y.z-b.N -PvibrancyVersionCode=CODIGO
./gradlew :app:packageUpdate -PvibrancyVersion=x.y.z-rc.N -PvibrancyVersionCode=CODIGO
./gradlew :app:packageUpdate -PvibrancyVersion=x.y.z -PvibrancyVersionCode=CODIGO

# AAB estável assinado
./gradlew :app:bundleOfficial -PvibrancyVersion=x.y.z -PvibrancyVersionCode=CODIGO
```

`archiveLab` compila `lab`, valida pacote, depuração, assinatura e integridade e copia o APK para o diretório da série em `Lab/` quando definido; `assembleLab` isoladamente gera apenas `app/build/outputs/apk/lab/app-lab.apk`. O Lab usa D8, é depurável e usa `com.local.notedesk.android.lab`, com armazenamento separado do aplicativo instalado. Para testes via ADB em aparelho de uso cotidiano, use o APK Lab. `assembleDebug` continua disponível para desenvolvimento, mas não é um canal de distribuição.

Beta e RC usam variantes distintas com R8, redução de recursos e Baseline Profile próprio, pacote oficial e o certificado local compatível com as betas existentes. Configure `VIBRANCY_BETA_KEYSTORE` quando a chave estiver fora do local de desenvolvimento padrão. A RC emprega a mesma chave de desenvolvimento da Beta para permitir atualização entre elas; isso não constitui assinatura de produção. O empacotador verifica esse certificado, os metadados, a ausência de depuração, a assinatura, o R8 e os perfis, e executa testes unitários e lint. O APK vai à pasta do canal, e mapeamento e verificações a `Artefatos-build/<versão>/<variante>/<sha256>/`. Um APK existente com nome igual e bytes diferentes nunca é substituído.

O canal estável exige credenciais de produção locais em `VIBRANCY_OFFICIAL_KEYSTORE`, `VIBRANCY_OFFICIAL_STORE_PASSWORD`, `VIBRANCY_OFFICIAL_KEY_ALIAS` e `VIBRANCY_OFFICIAL_KEY_PASSWORD`. O empacotador rejeita a chave de desenvolvimento no canal oficial. **Uma assinatura de produção diferente impede a atualização direta das Betas e RCs existentes pelo Android**; será necessário planejar migração ou importar um backup, salvo solução de continuidade de assinatura suportada. `assembleRelease` e `bundleRelease` sem credenciais geram somente artefatos de inspeção, não uma release distribuível.

O empacotamento usa Python 3.11 ou posterior e `aapt2`, `apksigner` e `profgen` do SDK. Configure `VIBRANCY_PYTHON` quando necessário. [Arquitetura](docs/arquitetura.md) · [Medições históricas do Lab anterior](docs/performance-0140/08-runtime-distribuicao.md)

## GitHub e histórico

A [0.13.8](https://github.com/vni-l/Vibrancy/releases/tag/v0.13.8) é a release principal atual no GitHub. A [0.13.9-b.4](https://github.com/vni-l/Vibrancy/releases/tag/v0.13.9-b.4) é uma preview posterior, sem substituir a principal. As novas Betas e RCs são publicadas como Pre-release, com tags correspondentes aos novos nomes, como `vx.y.z-b.N` e `vx.y.z-rc.N`. Estáveis usam `vx.y.z`. A decisão de publicar uma versão estável e substituir a principal cabe ao responsável pelo projeto. As releases e tags antigas conservam seus identificadores originais.

O identificador Android `com.local.notedesk.android` é legado técnico indispensável para atualizar instalações existentes e acessar seus dados; ele não é o nome do projeto. O certificado também precisa coincidir e o `versionCode` ser superior. Evidências transitórias ficam em `Temporario/`; APKs e chaves não são enviados ao Git.
