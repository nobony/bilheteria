#!/usr/bin/env python3
"""Confere a documentação: links internos, títulos apontados, decisões fora do índice e etapas sem registro."""

import os
import re
import sys
from pathlib import Path
from urllib.parse import unquote

RAIZ = Path(__file__).resolve().parent.parent
DOCS = RAIZ / "docs"


def ler(arquivo):
    """Um link simbólico pode levar para fora do repositório. Se há um no caminho, o arquivo não é lido."""
    if Path(os.path.abspath(arquivo)) != arquivo.resolve():
        return ""
    return arquivo.read_text(encoding="utf-8")


def sem_codigo(texto):
    """Tira blocos e trechos de código, onde colchetes e # não são links nem títulos."""
    texto = re.sub(r"^```.*?^```", "", texto, flags=re.M | re.S)
    return re.sub(r"`[^`\n]*`", "", texto)


def ancoras(arquivo):
    """Monta as âncoras dos títulos como o GitHub: minúsculas, sem pontuação, com hífen no lugar do espaço."""
    texto = re.sub(r"^```.*?^```", "", ler(arquivo), flags=re.M | re.S)
    titulos = re.findall(r"^#+ +(.+)$", texto, flags=re.M)
    return {re.sub(r"[^\w\- ]", "", t.strip().lower()).replace(" ", "-") for t in titulos}


def links(arquivo):
    return re.findall(r"\]\(([^)\s]+)\)", sem_codigo(ler(arquivo)))


def conferir_links(arquivo):
    for link in links(arquivo):
        if re.match(r"[a-z]+:", link):
            continue  # endereço externo
        caminho, _, titulo = unquote(link).partition("#")
        destino = arquivo.parent / caminho if caminho else arquivo
        if not destino.exists() or not destino.resolve().is_relative_to(RAIZ):
            yield f"{arquivo.relative_to(RAIZ)}: não existe no repositório {link}"
        elif titulo and destino.suffix == ".md" and titulo not in ancoras(destino):
            yield f"{arquivo.relative_to(RAIZ)}: não há o título {link}"


def conferir_indice(pasta):
    """Todo arquivo numerado da pasta precisa estar no README dela."""
    no_indice = links(pasta / "README.md")
    for arquivo in sorted(pasta.glob("[0-9]*.md")):
        if arquivo.name not in no_indice:
            yield f"{arquivo.relative_to(RAIZ)}: falta no índice"


def conferir_etapas():
    """Etapa concluída precisa ter link para o registro."""
    indice = ler(DOCS / "etapas" / "README.md")
    for linha in indice.splitlines():
        if re.search(r"\| *concluída *\|", linha) and not re.search(r"\]\(\d+-[^)]+\.md\)", linha):
            yield f"docs/etapas/README.md: etapa concluída sem registro: {linha}"


arquivos = sorted([*RAIZ.glob("*.md"), *DOCS.rglob("*.md")])
erros = [erro for arquivo in arquivos for erro in conferir_links(arquivo)]
erros += [*conferir_indice(DOCS / "decisoes"), *conferir_indice(DOCS / "etapas"), *conferir_etapas()]

print("\n".join(erros) or f"{len(arquivos)} arquivos conferidos, nenhum problema.")
sys.exit(1 if erros else 0)
