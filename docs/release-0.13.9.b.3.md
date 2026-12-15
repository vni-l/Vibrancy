# Vibrancy 0.13.9.b.3 — Preview

Esta beta reúne o ciclo de desempenho iniciado na 0.13.9.b.1 e prepara o aplicativo para uso e diagnóstico final. A principal mudança é um APK muito menor, com otimizações de compilação e um perfil de execução próprio. A versão continua sendo uma prévia; a versão estável será uma publicação separada.

## Evolução do desempenho

- **0.13.9.b.1:** preparo antecipado das prévias, extração com parada segura e reaproveitamento de miniaturas para reduzir trabalho em Recentes.
- **0.13.9.b.2:** índice SQLite privado e reconstruível para cabeçalhos e prévias, primeira página de 15 notas, busca direta da fixada e reconciliação em segundo plano com os arquivos Markdown, que continuam sendo a fonte de verdade. Os estudos seguintes investigaram Home, rolagem e editor em aparelhos e com bibliotecas sintéticas.
- **0.13.9.b.3:** R8 para otimização e redução do código, remoção de recursos não utilizados e Baseline Profile próprio cobrindo abertura, navegação, edição e criação. A build Beta é não depurável. O Startup Profile e as arquiteturas experimentais de edição não foram incorporados: as medições disponíveis não sustentaram sua adoção.

A série também inclui refinamentos da Biblioteca, ações de notas e pastas, identidade visual e tela de abertura. Os relatórios de experimentos distinguem o código entregue das propostas que permaneceram no laboratório.

## Tamanho do APK

| Artefato | Tamanho em bytes | Tamanho em MB decimais |
| --- | ---: | ---: |
| Beta 0.13.9.b.1 local | 9.926.634 | 9,927 |
| Beta 0.13.9.b.2 local, código 44, Debug | 9.993.257 | 9,993 |
| Beta 0.13.9.b.3, código 45 | 1.424.447 | 1,424 |

A redução em relação à `.b.2` local é de **8.568.810 bytes (85,75%)**. A comparação reúne uma build Debug D8 e uma Beta otimizada com R8 e redução de recursos; não atribui todo o ganho a uma única técnica. Em um controle Lab com o mesmo código, D8 ocupou 7.296.659 bytes, R8 1.791.328 e R8 com redução de recursos 1.424.483 bytes.

## Testes e medições

No Galaxy A06 com Android 16, a série Lab percorreu navegação, edição, salvamento e reabertura, temas, menus e importação/exportação com Markdown idêntico. Com ART `verify`, a mediana de cinco inícios frios da Activity foi de **551 ms no Lab D8 e 412 ms no Lab otimizado**. Com o perfil aplicado explicitamente, o Lab otimizado registrou 319 ms. Esses números medem `TotalTime` da Activity, não o tempo até a primeira prévia; a ordem de execução foi fixa e o efeito individual de cada otimização não foi isolado.

Em uma coleta de rolagem de nota com cerca de 10 mil caracteres, o P95 passou de **13,03 ms para 11,26 ms**, com 120 e 119 quadros respectivamente e nenhum acima do prazo em cada amostra. É um recorte limitado do Lab, não uma garantia de desempenho ou estabilidade universal. A medição de rolagem da Home foi insuficiente e os testes com massas controladas de 25 e 200 notas, assim como a atualização sobre dados reais, permanecem pendentes nesta candidata.

A validação registrada da candidata passou por 89 testes unitários, lint Debug e Beta, verificação da assinatura, integridade ZIP, metadados, R8 e perfis do APK. As medições físicas citadas são do pacote isolado Lab, não de uma instalação da Beta pública. [Relatório técnico e condições](performance-0140/08-runtime-distribuicao.md#consolidação-da-0139b3--referência) · [Referência das análises de Home, Recentes e editor](desempenho-consolidado.md)

## Instalação e integridade

O APK usa `com.local.notedesk.android`, `versionCode` 45, Android 8.0 ou posterior e assinatura de desenvolvimento compatível com a Beta local anterior. A atualização exige mesmo pacote e certificado e código instalado menor que 45. Antes de atualizar, exporte suas notas e anexos em **Ajustes → Exportar todas**; se o Android pedir desinstalação, cancele e preserve os dados.

SHA-256 de `Vibrancy-0.13.9.b.3.apk`:

```text
0194d0bc03195a2b34f6f1c1f64342ac07e2aeba6a434c6932f7428741ce990b
```

O APK foi gerado antes de uma revisão posterior de legibilidade em `HomeNotes.kt`, `NoteCatalog.kt` e `NoteIndex.kt`; portanto o checkout atual contém alterações de fonte posteriores ao binário. Os mapas e verificações originais ficam no arquivo local `Artefatos-build/0.13.9.b.3/beta/<sha256>/`.

## Canais na época da entrega

A convenção atual está em [VERSOES.md](../VERSOES.md). À época desta entrega, **Development** apoia depuração; **Lab** usa o pacote isolado `.lab` para testes iniciais e ADB; **Beta/Preview** é a candidata de distribuição para uso e diagnóstico final; **Oficial** é a versão estável com credenciais de produção. [Comandos, assinatura e política de canais](../VERSOES.md)
