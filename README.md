<img src="docs/imagens/logo-vibrancy.svg" width="96" alt="Logotipo do Vibrancy">

# Vibrancy.

Seu espaço pessoal para escrever, organizar ideias e conectar notas no Android. O Vibrancy guarda o conteúdo no aparelho, funciona offline e permite levar seus arquivos em Markdown e ZIP para outros aplicativos.

[Baixar a versão estável](https://github.com/vni-l/Vibrancy/releases/latest) · [Ver versões e correções](https://github.com/vni-l/Vibrancy/releases)

## Conheça o Vibrancy

<table>
  <tr>
    <td align="center"><img src="docs/imagens/recentes-perfil-suave.png" width="300" alt="Tela inicial do Vibrancy com notas recentes, busca e nota em destaque"></td>
    <td align="center"><img src="docs/imagens/editor.png" width="300" alt="Nota aberta no editor do Vibrancy, com texto e tarefas"></td>
  </tr>
</table>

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
| Escreve ou sai do editor | Salva automaticamente e mantém um rascunho local para retomar a edição. A gravação substitui o arquivo de forma atômica e confere a revisão por SHA-256. Se houver conflito, você pode preservar a edição como outra nota. |
| Renomeia ou move uma nota | Mantém o mesmo identificador, preservando vínculos e permitindo que notas diferentes tenham títulos iguais. |
| Abre uma nota longa ou volta aos Recentes | Reaproveita análises de Markdown e contagens de trechos intactos quando possível. Prepara as prévias em segundo plano e as mantém em memória por nota, revisão, tipo de cartão e tema. |
| Remove uma foto do texto | Aguarda pelo menos sete dias e confere novamente as referências nas notas e no rascunho antes de limpar a imagem privada. |
| Exporta a coleção | Preserva os arquivos Markdown e seus caminhos relativos no ZIP. Se houver páginas ilegíveis ou imagens ausentes, pede confirmação para gerar uma cópia parcial. |

As notas, fotos e preferências ficam no armazenamento privado do Android. O app funciona sem conta, e o backup automático do Android está desativado. Use a exportação para guardar uma cópia independente.

## Beta, preview e versão oficial

| Canal | Exemplo | Identificação no GitHub |
| --- | --- | --- |
| Beta de teste | Vibrancy 0.13.9.b.1 e seguintes | Preview no título e Pre-release |
| Oficial estável | Vibrancy 0.13.9, 0.14.0 e seguintes | Número com três componentes |

As novas betas usam o sufixo `.b.N`, como 0.13.9.b.1. Versões estáveis usam três componentes, como 0.13.9. As versões históricas 0.13.1, 0.13.2 e 0.13.0 continuam classificadas como previews.

Os APKs disponíveis até o momento pertencem ao canal de teste. Consulte [as versões publicadas](https://github.com/vni-l/Vibrancy/releases) para o APK e as correções de cada preview.

A tela de Ajustes mostra o número da versão. O aplicativo mantém o identificador Android usado pelas versões já instaladas. O contador interno `versionCode` aumenta a cada atualização, inclusive ao promover uma beta para oficial. A beta local 0.13.9.b.2 usa o contador 39. Atualizar exige o mesmo identificador, o mesmo certificado e um contador superior ao da versão instalada.

A [convenção completa](VERSOES.md) também descreve as pastas locais Beta-teste e Oficial-release.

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

Deslize abaixo da busca para abrir a **Biblioteca**. Crie pastas, expanda uma delas para consultar suas notas e segure uma página para movê-la. O ícone muda para uma pasta aberta enquanto a lista está expandida. Excluir uma pasta devolve suas notas à lista Sem pasta. A busca permite filtrar por título ou conteúdo enquanto o campo está em edição.

No primeiro acesso, o app apresenta suas ferramentas e permite escolher nome, foto de perfil e fundo. Essas opções também ficam em **Ajustes → Perfil**. Os fundos Original, Sálvia, Areia, Névoa azul e Lavanda possuem variantes para os temas claro e escuro.

## Seus arquivos

O salvamento automático mantém um checkpoint de recuperação e grava cada página por substituição atômica, verificando a revisão antes de sobrescrever. Se houver conflito, o editor oferece salvar a edição como uma nova nota. O rodapé informa alterações pendentes, salvamento e falhas.

Cada nota tem um ID próprio. Títulos iguais podem coexistir, e mudar o título conserva a identidade da página e seus vínculos. Uma nota pode conter apenas título ou apenas corpo. Esvaziar os dois remove a página salva.

- **Exportar uma nota** gera Markdown UTF-8.
- **Exportar todas** gera um ZIP com os Markdown e suas imagens. Uma cópia parcial pede confirmação quando existem notas ilegíveis ou fotos ausentes.
- **Importar Markdown** aceita arquivos UTF-8 de até 4 MiB e cria uma nova nota.
- Para abrir fotos e vínculos em outro leitor, extraia o ZIP preservando os nomes dos arquivos e a pasta `attachments/`.

A organização da Biblioteca e as datas locais de criação ficam no dispositivo. A restauração de ZIP no Android está pendente. Sublinhado usa HTML, e tarefas e riscado dependem das extensões aceitas pelo leitor externo. Fotos removidas passam por uma carência de pelo menos sete dias e uma nova checagem de referências antes da limpeza.

## Instalar

Baixe o APK na página de releases e abra-o no Android. O app requer **Android 8.0 ou posterior**. As builds disponíveis são de depuração, assinadas com a chave de desenvolvimento usada nas atualizações anteriores.

Atualizar uma instalação exige o mesmo pacote e certificado. Exporte as notas antes de desinstalar, pois o Android remove os arquivos privados do aplicativo.

## Compilar e verificar

O projeto usa Kotlin, Jetpack Compose e Material 3. Prepare JDK 21, Android SDK Platform 37 e Build-Tools 36.0.0. Configure `JAVA_HOME` e `ANDROID_HOME`. O Gradle Wrapper 9.3.1 e o Android Gradle Plugin 9.1.1 estão definidos no projeto.

```sh
./gradlew testDebugUnitTest lintDebug packageUpdate
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

O APK de teste fica em `Beta-teste/Vibrancy-<versão>.apk`. Versões oficiais usam a pasta `Oficial-release`. Consulte [a convenção de versões](VERSOES.md) para a numeração e a organização dos arquivos. No Windows, use `gradlew.bat`. A primeira compilação baixa as dependências. A instalação via ADB requer um aparelho autorizado ou emulador.

## Estrutura do código

| Componente | Responsabilidade |
| --- | --- |
| `VibrancyScreen`, `LibraryScreen`, `WorkspaceSetup`, `MobileSettings` | Telas, navegação, perfil e personalização |
| `MarkdownField`, `EditorTap`, `NotePreviews` | Teclado, seleção, comandos e blocos integrados |
| `MarkdownEditing`, `MarkdownDisplay`, `MarkdownPresentation` | Inserção e remoção dos estilos, mapeamento do cursor e apresentação |
| `EditorMarkdownParser`, `NoteEmbeds` | Análise incremental de estilos e identificação dos anexos e tarefas |
| `EditHistory`, `EditorValue` | Histórico temporário, posição do cursor e sincronização dos campos |
| `Note`, `NoteCountSnapshot`, `RecentPreviewCache` | Modelo Markdown, contagem incremental do texto visível e reutilização de prévias |
| `NotesViewModel` | Estado e coordenação das operações locais |
| `NoteHeader`, `NoteIndex`, `NoteCatalog`, `IndexedPreview` | Cabeçalhos da lista, índice descartável de Recentes, reconciliação e prévias independentes do tema |
| `NoteStore`, `DraftStore`, `NoteLibrary` | Persistência das notas, recuperação e índice de pastas |
| `MarkdownTransfer`, `NoteArchive`, `AttachmentMaintenance` | Importação, exportação e limpeza de fotos sem referência |

Os Markdown ficam em `filesDir/notes/<uuid>.md`, com o título no primeiro cabeçalho. As datas ficam em arquivos auxiliares `.<uuid>.created`. Pastas e vínculos da Biblioteca ficam em `filesDir/library.properties`. Fotos usam caminhos relativos em `attachments/`.

Os testes unitários cobrem persistência, conflitos, recuperação, pastas, mapeamento de cursor, formatação e exportação, incluindo páginas acima de 100 mil caracteres. A fluidez do teclado e dos gestos exige avaliação em aparelho.

A arquitetura, a validação de integridade e as medições desta beta estão no [relatório de desempenho da 0.13.9.b.2](docs/desempenho-0.13.9.b.2.md).
