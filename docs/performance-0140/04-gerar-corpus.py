"""Gera bibliotecas sintéticas independentes, sem acessar Android ou notas reais."""
import argparse
from hashlib import sha256
import json
from pathlib import Path


SIZES = (25, 200, 1000)


def exact_body(length):
    """Preserva âncoras únicas perto de 0%, 50% e 100% do corpo."""
    starts = ("AncoraInicio", "AncoraMeio", "AncoraFim")
    marker = "\n\nAncoraFim"
    ending = "\n"
    left = length // 2
    paragraph = "Texto sintético para medir digitação e seleção, com **ênfase** e `código`. "
    sections = []
    for anchor, target in zip(starts[:2], (left, length - left - len(marker) - len(ending))):
        prefix = anchor + " revisaoAlvo\n\n"
        pattern = "\n\n".join(f"Parágrafo {number:04d}. {paragraph * 3}".rstrip()
                              for number in range(1, 260))
        repeated = pattern[:target - len(prefix)]
        # Conserva o tamanho mesmo se o recorte cair em sintaxe incompleta.
        sections.append(prefix + repeated.rstrip("*`\n ").ljust(len(repeated), "."))
    return "".join(sections) + marker + ending


def body(index):
    if index == 1:
        return "Planejamento da semana e **próximas entregas**.\n"
    if index == 2:
        return "\n\n".join(
            f"Parágrafo {number:03d}. Uma nota longa para medir **formatação**. "
            "A equipe revisou o roteiro e registrou os próximos passos."
            for number in range(1, 101)
        ) + "\n"
    if index == 3:
        return "Resumo com **destaque**.\n\n## Execução\n\n- Planejar\n- Validar\n\n- [ ] Revisar\n- [x] Conferir\n\n```kotlin\nprintln(42)\n```\n"
    if index in (4, 5):
        return exact_body(50_000 if index == 4 else 100_000)
    return f"Resumo sintético {index:04d}. A equipe vai revisar a proposta amanhã.\n"


def generate(output):
    output.mkdir(parents=True, exist_ok=False)
    manifest = {}
    for size in SIZES:
        folder = output / str(size)
        folder.mkdir()
        manifest[size] = {}
        for index in range(1, size + 1):
            # Três dígitos para conservar os nomes do ensaio anterior nos alvos.
            title = f"Nota {index:03d}"
            content = body(index)
            filename = title + ".md"
            data = f"# {title}\n\n{content}".encode()
            (folder / filename).write_bytes(data)
            manifest[size][filename] = {
                "caracteres_corpo": len(content),
                "unidades_utf16_corpo": len(content.encode("utf-16-le")) // 2,
                "bytes_arquivo": len(data),
                "sha256": sha256(data).hexdigest(),
            }
    (output / "manifesto.json").write_text(json.dumps(manifest, indent=2) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destino", type=Path, help="diretório novo de saída")
    generate(parser.parse_args().destino)
