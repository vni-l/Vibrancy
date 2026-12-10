<p align="center">
  <img src="https://raw.githubusercontent.com/vni-l/Vibrancy/9d4429d871a69c72b2ca022a4fdd58e42e2725fa/docs/imagens/logo-vibrancy.svg" width="96" alt="Logotipo do Vibrancy"></p>

<h1 align="center"><em>Vibrancy.</em></h1>

Seu espaço pessoal para escrever, organizar ideias e conectar notas no Android. O Vibrancy guarda o conteúdo no aparelho, funciona offline e permite levar seus arquivos em Markdown e ZIP para outros aplicativos.

<p align="center"><a href="https://github.com/vni-l/Vibrancy/releases/latest">Baixar a versão estável</a> · <a href="https://github.com/vni-l/Vibrancy/releases">Ver versões e correções</a></p>

## Conheça o Vibrancy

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
