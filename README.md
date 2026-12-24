<p align="center">
  <img src="https://raw.githubusercontent.com/vni-l/Vibrancy/9d4429d871a69c72b2ca022a4fdd58e42e2725fa/docs/imagens/logo-vibrancy.svg" width="96" alt="Logotipo do Vibrancy"></p>

<h1 align="center"><em>Vibrancy.</em></h1>

Seu espaço pessoal para escrever, organizar ideias e conectar notas no Android. O Vibrancy guarda o conteúdo no aparelho, funciona offline e permite levar seus arquivos em Markdown e ZIP para outros aplicativos.

<p align="center"><a href="https://github.com/vni-l/Vibrancy/releases/latest">Baixar a release principal</a> · <a href="https://github.com/vni-l/Vibrancy/releases">Ver todas as versões</a></p>

<div align="center">
  <img src="docs/imagens/recentes-perfil-suave.png" width="300" alt="Tela inicial do Vibrancy com notas recentes, busca e nota em destaque">
  <img src="docs/imagens/editor.png" width="300" alt="Nota aberta no editor do Vibrancy, com texto e tarefas">
</div>

As imagens mostram dados de exemplo.

## Preview 0.13.9-b.7

[Baixar a preview para Android](https://github.com/vni-l/Vibrancy/releases/tag/v0.13.9-b.7) · [Consultar o código desta versão](https://github.com/vni-l/Vibrancy/tree/v0.13.9-b.7)

Este guia descreve a **b.7**. A [release principal 0.13.8](https://github.com/vni-l/Vibrancy/releases/tag/v0.13.8) continua disponível separadamente. A b.7 mantém a estrutura de pastas da b.6 e acelera a restauração em lote, a atualização do inventário e a exportação de coleções com imagens. A Biblioteca continua acompanhando as pastas do Android. [Veja os resultados no Galaxy A06](https://github.com/vni-l/Vibrancy/releases/tag/v0.13.9-b.7).

## O que você pode fazer

- **Escrever em Markdown** com formatação ao digitar, menu `/`, desfazer e refazer por palavra e um modo de leitura que oculta os marcadores.
- **Reunir texto, fotos, tarefas e notas vinculadas** na mesma página. Amplie imagens, abra prévias de outras notas e volte à página de origem.
- **Organizar e encontrar ideias** com pastas, busca por título ou conteúdo e uma nota fixada em destaque com miniaturas e tarefas pendentes.
- **Personalizar seu espaço** com nome, foto, cinco fundos e temas claro e escuro.
- **Levar sua coleção para outro aparelho** em um ZIP com as pastas, os arquivos Markdown e as imagens.

## Comece pela pasta raiz

Depois de configurar seu perfil, escolha uma pasta dedicada às notas no armazenamento local ou no cartão SD. Confirme a permissão de leitura e gravação no seletor do Android. Se já usa uma coleção, abra a pasta que contém as notas e as subpastas. O Vibrancy aceita uma pasta existente mesmo sem marcador criado pelo app.

Em **Ajustes → Armazenamento**, confira o caminho atual antes de trocar de coleção.

| Ação | Resultado |
| --- | --- |
| Selecionar uma pasta existente | O app abre essa pasta como raiz e lê a árvore disponível. |
| Criar uma raiz | O app prepara uma nova coleção vazia. As notas anteriores continuam na pasta original. |
| Voltar à coleção anterior | Selecione novamente a raiz anterior. Se a permissão expirou, conceda acesso no Android. |

Se a raiz ficar indisponível, o Vibrancy pede uma seleção. Confira se o cartão está montado e se escolheu a pasta certa antes de criar outra coleção.

## Como as páginas aparecem no Android

Suponha que você escolha a pasta `Vibrancy`, crie duas pastas na Biblioteca e escreva uma página chamada **Viagem** em cada uma. Uma coleção pode ficar assim, com o nome da imagem abreviado para facilitar a leitura.

```text
Vibrancy/
├── Ideias.md
├── Planos/
│   └── Viagem.md
├── Diário/
│   └── Viagem.md
└── attachments/
    └── foto.png
```

- **Título.** Nas páginas novas, o título confirmado determina o nome do arquivo. Digite `Viagem` sem a extensão. O app acrescenta `.md`. O corpo é Markdown UTF-8 e pode começar com um cabeçalho próprio.
- **Nomes repetidos.** As duas páginas do exemplo podem coexistir. Ao criar outra **Viagem** em **Planos**, o aviso “nome já utilizado nesta pasta” pede que você escolha outro título. Use um nome válido no Android, com até 240 bytes em UTF-8.
- **Imagens.** O editor grava anexos em `attachments/`. Para os novos anexos, o nome deriva do conteúdo e o app verifica os bytes antes de reutilizar uma cópia. Na nota dentro de Planos, a referência do exemplo seria `![Imagem](../attachments/foto.png)`. Remover a referência do texto pode deixar a imagem na coleção.
- **Vínculos.** Para mover ou renomear páginas, prefira a Biblioteca e o editor. O app confere os destinos e ajusta os caminhos relativos reconhecidos. Uma referência ambígua ou uma imagem indisponível pode impedir a operação. Ao mover arquivos por outro app, confira também os links nas páginas que apontam para eles.

### Atualização da b.5

Instale a preview sobre a Beta anterior. Mantenha a pasta que já usa. Não há uma etapa de migração.

O Vibrancy reconhece uma nota antiga quando o nome é um UUID seguido de `.md` e o arquivo começa com `# `. Por exemplo, a primeira linha `# Viagem antiga` fornece o título **Viagem antiga**. O restante aparece no corpo. Ao editar essa página, o app atualiza o cabeçalho e conserva o nome físico, inclusive quando você altera o título.

A mesma regra vale para arquivos externos que sigam esse padrão. Sem o cabeçalho inicial, o nome físico fornece o título. Em `Viagem.md`, uma linha como `# Primeiro dia` faz parte do conteúdo. Abrir a pasta não renomeia as notas em lote.

## Backup, exportação e restauração

Em **Ajustes → Arquivos**, escolha o que deseja transportar.

| Ação | Conteúdo e destino |
| --- | --- |
| Exportar uma nota | Um ZIP com o Markdown da página e as imagens vinculadas que o app conseguiu reunir. |
| Exportar espaço | Um ZIP com a hierarquia, as notas e as imagens reconhecidas, inclusive imagens sem referência. Use uma raiz dedicada para evitar incluir fotos alheias à coleção. |
| Restaurar ou importar | Escolha o ZIP ou um pacote .me compatível, confira o resumo e crie uma pasta nova para a restauração. A origem permanece disponível. |

Para abrir Markdown já existente, selecione a pasta que contém os arquivos. A importação avulsa de Markdown foi retirada dos Ajustes. A galeria, a lixeira de imagens e a migração assistida experimentadas durante as Labs também ficaram fora da preview.

O leitor de ZIP aplica limites de 8 MiB por nota, 16 MiB por imagem, 1 GiB para a coleção e 20.000 entradas. Leia os avisos sobre referências sem destino ou cópias parciais antes de continuar. Guarde o original até abrir as notas e conferir as imagens no destino. O ZIP transporta os arquivos da coleção. Preferências de perfil, índice, rascunhos e histórico temporário do editor ficam no aparelho.

## Salvamento e alterações externas

O Android concede acesso à árvore pelo Storage Access Framework (SAF). O Vibrancy mantém um rascunho privado enquanto você escreve. Antes de substituir uma nota, confere a revisão pelo SHA-256. A gravação passa por um arquivo temporário, um backup do original e uma conferência do conteúdo gravado. Um registro local permite concluir a recuperação ao reabrir a coleção.

Se outro aplicativo modificar o mesmo arquivo, preserve a edição pendente antes de resolver o conflito. Evite editar a mesma página em dois aplicativos ao mesmo tempo. Ao voltar ao Vibrancy, aguarde a conferência da pasta. Em coleções grandes, a varredura e a restauração podem levar algum tempo.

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

**Recentes** mostra as páginas pela última alteração, sem exibir o caminho. A nota em destaque pode ser fixada e exibe prévias de fotos e tarefas. Um índice SQLite privado e reconstruível acelera a abertura da lista. Ao abrir a nota, o editor lê o Markdown original.

Deslize abaixo da busca para abrir a **Biblioteca**. Crie pastas e subpastas, expanda uma pasta para ver o conteúdo e segure uma página para movê-la. A busca permite procurar pelo título ou pelo conteúdo. Use a Biblioteca para distinguir páginas homônimas em pastas diferentes.

No primeiro acesso, o app apresenta suas ferramentas e permite escolher nome, foto de perfil e fundo. Essas opções também ficam em **Ajustes → Perfil**. Os fundos Original, Sálvia, Areia, Névoa azul e Lavanda possuem variantes para os temas claro e escuro.

## Instalar

O app requer **Android 8.0 ou posterior**. Baixe o APK nos arquivos da [preview b.7](https://github.com/vni-l/Vibrancy/releases/tag/v0.13.9-b.7) e abra-o no Android. Confira se o instalador oferece uma atualização. Para atualizar, o pacote e o certificado precisam ser compatíveis e o código da versão precisa avançar. Faça um backup antes de trocar de versão. Desinstalar apaga os dados privados do app.

## Canais de desenvolvimento e distribuição

| Canal | Versão | Uso |
| --- | --- | --- |
| Lab | Versão em desenvolvimento | Depuração e testes ADB com pacote isolado; APKs em `Lab/`. |
| Beta | `x.y.z-b.N` | Uso e diagnóstico; APKs em `Beta-teste/`. |
| Candidata estável | `x.y.z-rc.N` | Validação final; APKs em `Beta-teste/Rc-estável/`. |
| Estável oficial | `x.y.z` | Distribuição estável; APKs em `Oficial-release/`. |

As pastas são locais e ignoradas pelo Git. Versões anteriores, incluindo a preview `0.13.9.b.3`, conservam seus identificadores históricos. Beta e RC usam o pacote oficial com assinatura de desenvolvimento compatível; a chave de produção pode exigir migração para a estável. A atualização também exige um `versionCode` superior. Consulte [versões, assinatura e comandos](https://github.com/vni-l/Vibrancy/blob/v0.13.9-b.7/VERSOES.md).

## Compilar e verificar

O projeto usa Kotlin, Jetpack Compose e Material 3. Prepare JDK 21, Android SDK Platform 37 e Build-Tools 36.0.0. Configure `JAVA_HOME` e `ANDROID_HOME`. O Gradle Wrapper 9.3.1 e o Android Gradle Plugin 9.1.1 estão definidos no projeto.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
# Para gerar uma Lab, escolha um número e um código ainda disponíveis.
./gradlew :app:archiveLab -PvibrancyLab="$LAB" -PvibrancyVersionCode="$CODE"
```

Para reproduzir o código desta preview, consulte a tag `v0.13.9-b.7`. A primeira compilação baixa as dependências. No Windows, use `gradlew.bat`. A Lab usa um pacote separado com sufixo `.lab`. O isolamento do pacote não impede que duas instalações acessem os mesmos arquivos se você autorizar a mesma raiz. Use uma pasta exclusiva para testes.

## Estrutura do código

| Área | Componentes de entrada | O que fazem |
| --- | --- | --- |
| Interface e estado | `MainActivity`, `VibrancyScreen`, `NotesViewModel` | Integram o Android, apresentam as telas e coordenam as operações locais. |
| Recentes e Biblioteca | `HomeNotes`, `LibraryScreen`, `NoteCatalog`, `NoteIndex`, `RecentPreviewCache` | Selecionam o destaque, exibem pastas, mantêm o índice e preparam páginas e prévias. |
| Editor | `NotePreviews`, `MarkdownField`, `MarkdownInput`, `EditorMarkdownParser`, `MarkdownDisplay` | Compõem o editor, tratam entrada e seleção e projetam os estilos sobre o Markdown. |
| Histórico e contagem | `EditHistory`, `EditorValue`, `NoteCountSnapshot` | Restauram ações e cursor e reaproveitam a contagem do texto visível. |
| Arquivos e identidade | `TreeStorage`, `NoteStore`, `NoteIdentity`, `PhysicalNotes` | Percorrem a raiz SAF, conferem revisões, resolvem identidades e atualizam links. |
| Edição e recuperação | `Note`, `DraftStore`, `NotesViewModel` | Interpretam os títulos antigos, preservam o corpo e coordenam o salvamento e a retomada. |
| ZIP e anexos | `NoteArchive`, `CollectionZip`, `PortableLinks`, `ContentImage` | Verificam referências e imagens, montam o pacote e validam os arquivos restaurados. |
| Build e entrega | `app/build.gradle.kts`, `scripts/package-lab.py`, `scripts/package-update.py`, `app/src/productionProfiles/` | Configuram variantes, validam os APKs e mantêm o perfil de execução otimizado. |

Consulte a [arquitetura da b.7](https://github.com/vni-l/Vibrancy/blob/v0.13.9-b.7/docs/arquitetura.md) e o [histórico de builds](https://github.com/vni-l/Vibrancy/blob/v0.13.9-b.7/VERSOES.md). O código Android fica em `app/src/main/java/com/vibrancy/android/` e os testes JVM em `app/src/test/`.
