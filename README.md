<p align="center">

## Lab experimental 0.13.9-b.6-lab.8

A pasta aberta é a raiz. Na falta de acesso, selecione a raiz no diálogo. Para testar, use uma pasta sintética exclusiva. ZIPs são importados em pasta nova. As opções de migração, galeria e lixeira da Lab.4 foram removidas. As imagens continuam disponíveis pelo editor.
  <img src="https://raw.githubusercontent.com/vni-l/Vibrancy/9d4429d871a69c72b2ca022a4fdd58e42e2725fa/docs/imagens/logo-vibrancy.svg" width="96" alt="Logotipo do Vibrancy"></p>

<h1 align="center"><em>Vibrancy.</em></h1>

Seu espaço pessoal para escrever, organizar ideias e conectar notas no Android. O Vibrancy guarda o conteúdo no aparelho, funciona offline e permite levar seus arquivos em Markdown e ZIP para outros aplicativos.

<p align="center"><a href="https://github.com/vni-l/Vibrancy/releases/latest">Baixar a release principal</a> · <a href="https://github.com/vni-l/Vibrancy/releases">Ver todas as versões</a></p>

<div align="center">
  <img src="docs/imagens/recentes-perfil-suave.png" width="300" alt="Tela inicial do Vibrancy com notas recentes, busca e nota em destaque">
  <img src="docs/imagens/editor.png" width="300" alt="Nota aberta no editor do Vibrancy, com texto e tarefas">
</div>

As imagens mostram dados de exemplo.

## O que você pode fazer

- **Escrever em Markdown** com formatação ao digitar, menu `/`, desfazer e refazer por palavra e um modo de leitura que oculta os marcadores.
- **Reunir texto, fotos, tarefas e notas vinculadas** na mesma página. Amplie imagens, abra prévias de outras notas e volte à página de origem.
- **Organizar e encontrar ideias** com pastas, busca por título ou conteúdo e uma nota fixada em destaque com miniaturas e tarefas pendentes.
- **Personalizar seu espaço** com nome, foto, cinco fundos e temas claro e escuro.
- **Trabalhar offline e levar seus arquivos com você** usando importação e exportação Markdown ou um ZIP com as notas e suas fotos.

## O que acontece em segundo plano

| Quando você… | O Vibrancy… |
| --- | --- |
| Escreve ou sai do editor | Salva automaticamente e mantém um rascunho local para retomar a edição. Na pasta compartilhada, a gravação confere a revisão por SHA-256 e usa um temporário com recuperação. Se houver conflito, você pode preservar a edição como outra nota. |
| Renomeia ou move uma nota | Mantém o mesmo identificador, preservando vínculos e permitindo que notas diferentes tenham títulos iguais. |
| Abre uma nota longa ou volta aos Recentes | Reaproveita análises de Markdown e contagens de trechos intactos quando possível. Prepara as prévias em segundo plano e as mantém em memória por nota, revisão, tipo de cartão e tema. |
| Remove uma foto do texto | Aguarda pelo menos sete dias e confere novamente as referências nas notas e no rascunho antes de limpar a imagem privada. |
| Exporta a coleção | A coleção compartilhada inclui a hierarquia, os Markdown e as imagens reconhecidas, inclusive as sem referência. Se houver páginas ilegíveis ou imagens ausentes, pede confirmação para gerar uma cópia parcial. |

Na preview **0.13.9-b.4**, escolha uma pasta no aparelho depois de criar seu perfil. Em **Ajustes → Armazenamento**, você pode trocar de pasta sem mover os arquivos. O Vibrancy lê Markdown UTF-8 nas subpastas e guarda novas imagens em `attachments/`. Perfil, rascunho e preferências continuam privados. O app funciona sem conta, com backup automático do Android desativado.

Ao atualizar, mantenha a opção de copiar marcada para migrar e conferir os arquivos privados. Em caso de colisão, use outra pasta ou resolva o nome no destino e repita. Os originais privados permanecem na instalação antiga. Confira as notas antes de desinstalar. Se quiser adiar, escolha **Continuar no espaço privado**. Ativar uma pasta sem copiar encerra a oferta de migração nessa instalação.

Na beta de código 48, a Biblioteca reflete as pastas físicas da coleção compartilhada. Mover uma nota altera a localização do arquivo. Confira os links relativos após mover. O ZIP preserva a hierarquia.

A [preview 0.13.9-b.4](https://github.com/vni-l/Vibrancy/releases/tag/v0.13.9-b.4) reúne as melhorias de arquivos e pastas. A [release principal 0.13.8](https://github.com/vni-l/Vibrancy/releases/tag/v0.13.8) permanece disponível para download. As funcionalidades descritas abaixo acompanham o código atual; algumas estão nas previews posteriores e podem não estar na 0.13.8.

## Histórico da Lab 0.13.9-b.6-lab.4

Use apenas uma pasta sintética isolada. Em pastas SAF da Lab, o título confirmado vira nome do arquivo e o corpo inteiro é Markdown. Uma nota antiga pode aparecer com o UUID no título até a migração assistida. Em Armazenamento, selecione a conversão apenas se reconhecer os arquivos UUID.md como notas antigas do Vibrancy. Crie outra pasta e preserve a origem. Importações de ZIP também exigem uma pasta nova. Veja [contratos e limites](docs/espacos-lab.md).

## Biblioteca da beta 0.13.9-b.4 (código 48)

Use uma cópia da coleção para experimentar. O pacote Lab tem dados privados separados, mas pode modificar qualquer pasta que você autorizar. Na Biblioteca compartilhada, toque para selecionar uma pasta e abrir seu conteúdo. O mesmo botão muda de **Nova pasta** para **Nova subpasta**. As pastas principais e as notas soltas continuam na lista. Toque na pasta destacada para recolher o conteúdo. A Biblioteca oculta o prefixo Vibrancy e pastas chamadas attachments em qualquer nível. A seleção de pasta e de tema usa verde oliva no modo claro e areia no escuro. É possível abrir várias subpastas juntas. Fechar ou trocar a pasta principal recolhe suas subpastas. Segure uma nota ou pasta e arraste até a pasta de destino. Pause sobre uma pasta para revelar as subpastas. Para retirar uma nota da pasta, solte abaixo de **Sem pasta** quando a área estiver destacada. Soltar fora dos destinos cancela o movimento. Use **⋯** para ver uma prévia da nota ou a contagem de notas e subpastas. Toque em uma das cores para mudar o ícone da pasta. A cor aplicada aparece contornada e a escolha fecha o menu. A escolha é local por coleção e não integra o ZIP.

Após escolher o armazenamento no primeiro acesso, ou em **Ajustes → Restaurar coleção ZIP**, confira o resumo. Na b.5, a importação permite cancelar, reaproveita arquivos idênticos no mesmo caminho e interrompe a integração se houver divergência de conteúdo ou identidade. O ZIP permite recuperar UUIDs canônicos únicos pelo nome. Para nomes livres, os vínculos privados não acompanham a cópia. Prefira uma pasta vazia para reproduzir o backup. Após uma interrupção, selecione o mesmo ZIP novamente. Confira os arquivos antes de remover a origem. Use apenas pastas dedicadas ao Vibrancy, pois o ZIP inclui todas as imagens reconhecidas da árvore.

## Histórico da 0.13.9.b.3

A beta reduz o APK de 9,993 MB para 1,424 MB em relação à 0.13.9.b.2 local, com R8, redução de recursos e Baseline Profile próprio. A série também otimizou prévias e indexação de Recentes. Confira [mudanças, medições, limitações e instalação](docs/release-0.13.9.b.3.md).

## Canais de desenvolvimento e distribuição

| Canal | Versão | Uso |
| --- | --- | --- |
| Lab | Versão em desenvolvimento | Depuração e testes ADB com pacote isolado; APKs em `Lab/`. |
| Beta | `x.y.z-b.N` | Uso e diagnóstico; APKs em `Beta-teste/`. |
| Candidata estável | `x.y.z-rc.N` | Validação final; APKs em `Beta-teste/Rc-estável/`. |
| Estável oficial | `x.y.z` | Distribuição estável; APKs em `Oficial-release/`. |

As pastas são locais e ignoradas pelo Git. Versões anteriores, incluindo a preview `0.13.9.b.3`, conservam seus identificadores históricos. Beta e RC usam o pacote oficial com assinatura de desenvolvimento compatível; a chave de produção pode exigir migração para a estável. A atualização também exige um `versionCode` superior. Consulte [versões, assinatura e comandos](VERSOES.md).

## Um editor que acompanha a escrita

Digite `/` para abrir o menu de ferramentas. Escolha **Formatação** para negrito, itálico, sublinhado, riscado, código em linha, títulos, citações, listas e tarefas. Em **Anexo**, adicione uma foto ou uma prévia de outra nota.

- **Comece a escrever dentro do estilo.** Ao escolher negrito, o editor insere os dois pares de asteriscos e posiciona o cursor entre eles. O estilo aparece enquanto você escreve.
- **Desfaça a formatação com uma exclusão.** Em `~~texto~~`, apagar um dos tis remove os quatro e conserva `texto`. A regra também cobre os delimitadores dos outros estilos reconhecidos e os prefixos de título, citação e lista.
- **Leia o texto formatado.** Os marcadores ficam ocultos fora do trecho ativo e reaparecem quando você volta a editá-lo.
- **Misture texto e anexos.** Fotos, tarefas e cartões de notas aparecem no corpo da página. Você pode continuar escrevendo abaixo deles.
- **Navegue entre ideias.** Toque num cartão para ler uma prévia rolável. Dois toques na prévia abrem a nota completa. Voltar retoma a página de origem.
- **Veja suas fotos.** Toque para ampliar em um diálogo e segure para remover a referência.
- **Acompanhe tarefas.** Marcar uma caixa risca sua descrição. A nota em destaque mostra até três tarefas pendentes.

A remoção automática de marcação atua sobre estilos reconhecidos e exclusões de um caractere com a composição do teclado encerrada. O editor realça o conjunto de formatos oferecido pelo menu.

Marcadores incompletos escritos manualmente permanecem literais, inclusive ao digitar `**` antes de uma palavra. A marcação completa passa a ser interpretada pelo editor. Prefixos de título, citação e lista são reconhecidos quando há conteúdo após o prefixo.

Com o teclado aberto, as setas do rodapé desfazem e refazem até cinco ações da página. A digitação ou exclusão adjacente é agrupada por palavra, com pausa máxima de 750 ms. Espaços horizontais não criam uma ação isolada e quebras de linha encerram o grupo. Refazer recupera a posição do cursor registrada para a ação. O histórico é temporário e uma nova edição após desfazer invalida as ações de refazer.

No modo de leitura, o contador considera letras, espaços e pontuação do corpo visível e as descrições das tarefas. Delimitadores ocultos, controles e referências de anexos não entram na contagem. Uma palavra é um trecho separado por espaço que contém ao menos uma letra Unicode. Com o teclado aberto, o contador fica oculto e o rodapé mostra as setas e o estado de salvamento. A partir da beta 0.13.6, a última contagem fica em memória enquanto a nota está aberta. Ao voltar à leitura, o app reaproveita o total e recalcula as linhas alteradas quando pertencem ao mesmo bloco de texto. O app faz a contagem completa quando a edição muda a estrutura da nota.


## Organize e personalize

**Recentes** reúne as páginas pela última alteração. A nota mais recente recebe uma prévia maior, miniaturas de até três fotos e um contador para as demais. Segure uma nota para fixá-la no destaque ou apagá-la com confirmação. A beta 0.13.9.b.2 guarda títulos e prévias em um índice SQLite privado e reconstruível. Recentes consulta a primeira página e a nota fixada ao abrir. A biblioteca confere as alterações em segundo plano. O editor abre o Markdown original, e a busca por conteúdo examina o corpo inteiro.

Deslize abaixo da busca para abrir a **Biblioteca**. Crie pastas, expanda uma delas para consultar suas notas e segure uma página para movê-la. O ícone muda para uma pasta aberta enquanto a lista está expandida. Na Biblioteca privada legada, excluir uma pasta devolve suas notas à lista Sem pasta. A busca permite filtrar por título ou conteúdo enquanto o campo está em edição.

No primeiro acesso, o app apresenta suas ferramentas e permite escolher nome, foto de perfil e fundo. Essas opções também ficam em **Ajustes → Perfil**. Os fundos Original, Sálvia, Areia, Névoa azul e Lavanda possuem variantes para os temas claro e escuro.

## Seus arquivos

O salvamento automático mantém um checkpoint de recuperação e usa uma troca recuperável na pasta compartilhada, verificando a revisão antes de sobrescrever. Se houver conflito, o editor oferece salvar a edição como uma nova nota. O rodapé informa alterações pendentes, salvamento e falhas.

Cada nota tem um ID próprio. Títulos iguais podem coexistir, e mudar o título conserva a identidade da página e seus vínculos. Uma nota pode conter apenas título ou apenas corpo. Na coleção compartilhada, esvaziar os dois conserva o arquivo salvo. Uma nova nota abandonada vazia não cria arquivo.

- **Exportar uma nota** gera Markdown UTF-8.
- **Exportar espaço Vibrancy** na Lab.3 da b.6 prepara Vibrancy.me para outra instalação. ZIP antigo continua disponível nessa ação. Confirme a procedência antes de usar **Restaurar ou importar**.
- **Exportar meu conhecimento** na Lab.3 cria você-para-sempre.zip com nomes legíveis quando seguros. Se houver ressalvas, confira o resumo antes de continuar. Extraia com uma ferramenta que respeite nomes UTF-8 e confira os links. [Formatos experimentais e limites](docs/espacos-lab.md).
- **Importar Markdown** aceita arquivos UTF-8 de até 4 MiB no legado e 8 MiB na coleção compartilhada e cria uma nova nota.
- Para abrir fotos e vínculos em outro leitor, extraia o ZIP preservando os nomes dos arquivos e a pasta `attachments/`.

Datas originais, perfil e fixação ficam fora do ZIP. O Android permite restaurar a coleção ZIP na pasta escolhida. Sublinhado usa HTML, e tarefas e riscado dependem das extensões aceitas pelo leitor externo. No espaço compartilhado a limpeza de fotos é manual. No legado, fotos removidas passam por uma carência de pelo menos sete dias e uma nova checagem de referências antes da limpeza.

## Instalar

Baixe o APK da [release principal 0.13.8](https://github.com/vni-l/Vibrancy/releases/tag/v0.13.8) ou escolha uma [preview](https://github.com/vni-l/Vibrancy/releases) e abra-o no Android. O app requer **Android 8.0 ou posterior**. A beta 0.13.9-b.4 usa um APK não depurável e otimizado, com o certificado temporário usado nas betas anteriores. As versões históricas distribuídas como Debug conservam seus APKs originais.

Atualizar uma instalação exige o mesmo pacote e certificado. Exporte as notas antes de desinstalar, pois o Android remove os arquivos privados do aplicativo.

## Compilar e verificar

O projeto usa Kotlin, Jetpack Compose e Material 3. Prepare JDK 21, Android SDK Platform 37 e Build-Tools 36.0.0. Configure `JAVA_HOME` e `ANDROID_HOME`. O Gradle Wrapper 9.3.1 e o Android Gradle Plugin 9.1.1 estão definidos no projeto.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:archiveLab
# Informe uma versão e código novos para packageUpdate; consulte VERSOES.md
```

Os próximos APKs e os atalhos das análises da b.6 ficam em `Lab/Lab-b.6/`. O diretório geral do Lab é `Lab/`; a Beta em `Beta-teste/`; a RC em `Beta-teste/Rc-estável/`; e a estável em `Oficial-release/`. Consulte [a convenção de versões](VERSOES.md) para a numeração e a organização dos arquivos. No Windows, use `gradlew.bat`. A primeira compilação baixa as dependências. O APK Lab usa o identificador isolado `.lab` para testes via ADB.

## Estrutura do código

| Área | Componentes de entrada | O que fazem |
| --- | --- | --- |
| Interface e estado | `MainActivity`, `VibrancyScreen`, `NotesViewModel` | Integram o Android, apresentam as telas e coordenam as operações locais. |
| Recentes e Biblioteca | `HomeNotes`, `LibraryScreen`, `NoteCatalog`, `NoteIndex`, `RecentPreviewCache` | Selecionam o destaque, exibem pastas, mantêm o índice e preparam páginas e prévias. |
| Editor | `NotePreviews`, `MarkdownField`, `MarkdownInput`, `EditorMarkdownParser`, `MarkdownDisplay` | Compõem o editor, tratam entrada e seleção e projetam os estilos sobre o Markdown. |
| Histórico e contagem | `EditHistory`, `EditorValue`, `NoteCountSnapshot` | Restauram ações e cursor e reaproveitam a contagem do texto visível. |
| Dados locais | `NoteStore`, `DraftStore`, `NoteLibrary` | Guardam notas Markdown, checkpoint do editor e organização da Biblioteca. |
| Importação, exportação e imagens | `MarkdownTransfer`, `NoteArchive`, `AttachmentMaintenance`, `WorkspacePhoto` | Leem arquivos selecionados, montam o ZIP, tratam anexos e guardam a foto do perfil. |
| Build e entrega | `app/build.gradle.kts`, `scripts/package-lab.py`, `scripts/package-update.py`, `app/src/productionProfiles/` | Configuram variantes, validam os APKs e mantêm o perfil de execução otimizado. |

Para retomar a reformulação experimental da b.6, consulte a [passagem da Etapa 2 para a Etapa 3](docs/arquitetura.md#passagem-da-etapa-2-para-a-etapa-3).

O código de produção está em `app/src/main/java/com/vibrancy/android/` e os testes em `app/src/test/`. O [mapa completo da arquitetura](docs/arquitetura.md) explica cada arquivo, o fluxo de abertura e salvamento, a localização dos dados e a stack. O [relatório da 0.13.9.b.3](docs/performance-0140/08-runtime-distribuicao.md) documenta a entrega e as medições em aparelho.
