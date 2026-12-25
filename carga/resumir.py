#!/usr/bin/env python3
"""Lê o que o k6 deixou e escreve: as linhas do CSV, o SQL da conferência ou o tempo de volta depois do caos.

resumir.py rotas CENARIO,RODADA resumo.json       linhas de rotas.csv
resumir.py sql eventos.log                        tabelas temporárias para o conferir.sql
resumir.py caos eventos.log nome inicio fim ...   linhas de caos.csv (tempos em milissegundos)
resumir.py julgar CENARIO rotas.csv conf.csv PESSOAS   resumo "meta | resultado"; sai com 1 se a rodada falhou
"""
import json
import re
import sys


def eventos(arquivo):
    """O k6 escreve cada console.log como msg="{...}" dentro de uma linha de registro, ou só a mensagem."""
    for linha in open(arquivo, encoding="utf-8"):
        linha = linha.strip()
        achado = re.search(r'msg=("(?:[^"\\]|\\.)*")', linha)
        texto = json.loads(achado.group(1)) if achado else linha
        if texto.startswith("{"):
            yield json.loads(texto)


def rotas(prefixo, arquivo):
    m = json.load(open(arquivo))["metrics"]

    def valor(nome, chave):
        return m.get(nome, {}).get("values", {}).get(chave, 0)

    for rota in ["tela", "conta", "eventos", "sessoes", "mapa", "guardados", "ingresso", "ingressos",
                 "entrar", "guardar", "comprar", "soltar", "cancelar"]:
        s = "{rota:%s}" % rota
        n = valor("http_reqs" + s, "count")
        if not n:
            continue
        tempos = [f"{valor('http_req_duration' + s, k):.0f}" for k in ("med", "p(95)", "p(99)", "max")]
        contas = [str(int(valor(c + s, "count"))) for c in
                  ("inesperado", "erro500", "erro503", "sem_resposta", "ocupado", "limitado")]
        print(",".join([prefixo, rota, *tempos, str(int(n)), *contas]))


def sql(arquivo):
    tabelas = {"envio": [], "resposta": [], "cancelamento": {}}
    for e in eventos(arquivo):
        if e["k"] == "e":
            tabelas["envio"].append((e["c"], e["u"], e["s"], "{" + ",".join(map(str, e["l"])) + "}"))
        elif e["k"] == "r":
            tabelas["resposta"].append((e["c"], e["st"]))
        elif e["k"] == "x":
            tabelas["cancelamento"].setdefault(e["c"], "\\N")
        elif e["k"] == "y":
            tabelas["cancelamento"][e["c"]] = e["st"]
    print("create temp table envio (codigo uuid, usuario int, sessao bigint, lugares bigint[]);")
    print("create temp table resposta (codigo uuid, status int);")
    print("create temp table cancelamento (codigo uuid, status int);")
    tabelas["cancelamento"] = list(tabelas["cancelamento"].items())
    for nome, linhas in tabelas.items():
        print(f"copy {nome} from stdin;")
        for linha in linhas:
            print("\t".join(map(str, linha)))
        print("\\.")


def caos(arquivo, marcos):
    """Para cada interrupção: erros até a próxima, e quando veio o último depois de o banco voltar."""
    todos = list(eventos(arquivo))
    erros = sorted((e for e in todos if e["k"] == "err"), key=lambda e: e["t"])
    lentos = [e for e in todos if e["k"] == "lento"]
    for i in range(0, len(marcos), 3):
        nome, inicio, fim = marcos[i], int(marcos[i + 1]), int(marcos[i + 2])
        limite = int(marcos[i + 4]) if i + 4 < len(marcos) else 10**15
        meus = [e for e in erros if inicio <= e["t"] < limite]
        if nome == "api_morta":
            # No F, as compras que o próprio roteiro abandona em 11 ms não são efeito da queda.
            meus = [e for e in meus if not e.get("curto")]
        demorados = [e["t"] for e in lentos if inicio <= e["t"] < limite]
        ultimo = (max(e["t"] for e in meus) - fim) / 1000 if meus else 0
        lento = (max(demorados) - fim) / 1000 if demorados else 0
        por_status = {}
        for e in meus:
            por_status[e["st"]] = por_status.get(e["st"], 0) + 1
        resumo = " ".join(f"{k}:{v}" for k, v in sorted(por_status.items()))
        print(f"{nome},{(fim - inicio) / 1000:.1f},{len(meus)},{resumo},{ultimo:.1f},{lento:.1f}")


LEITURAS = ["tela", "conta", "eventos", "sessoes", "mapa", "guardados", "ingresso", "ingressos"]


def julgar(cenario, arquivo_rotas, arquivo_conf, pessoas):
    """Só a meta 3 (p95) não muda o código de saída: o tempo depende da máquina."""
    colunas = ["cenario", "rodada", "rota", "p50", "p95", "p99", "max", "pedidos", "inesperados", "erro500",
               "erro503", "sem_resposta", "ocupado", "limitado"]
    r = [dict(zip(colunas, l.strip().split(","))) for l in open(arquivo_rotas)]
    conf = {c[2]: int(c[3]) for c in (l.strip().split(",") for l in open(arquivo_conf))}
    soma = lambda nome: sum(int(x[nome]) for x in r)
    falhou = []

    def linha(meta, resultado, passou):
        if not passou:
            falhou.append(meta)
        print(f"{meta} | {resultado} | {'passou' if passou else 'NÃO PASSOU'}")

    acusadas = [f"{k}={v}" for k, v in conf.items() if k.startswith("falha_") and v]
    linha("banco: toda falha_ em zero", " ".join(acusadas) or "nenhuma",
          not acusadas and any(k.startswith("falha_") for k in conf))
    # No caos, 503 é esperado com o banco fora; com a API morta, também o pedido sem resposta.
    perdoados = soma("erro503") if cenario in "EF" else 0
    if cenario == "F":
        perdoados += soma("sem_resposta")
    cinco = soma("erro500") + (0 if cenario in "EF" else soma("erro503"))
    estranhos = soma("inesperados") - perdoados
    linha("nenhum 5xx fora do caos, nenhum corpo inesperado", f"{cinco} e {estranhos}", not cinco and not estranhos)
    linha("alguma compra no banco", conf.get("compras_no_banco", 0), conf.get("compras_no_banco", 0) > 0)
    if cenario == "C":
        for rota in ["comprar", "guardar"]:
            x = next((x for x in r if x["rota"] == rota), {})
            n, recusados = int(x.get("pedidos", 0)), int(x.get("ocupado", 0))
            linha(f"{rota}: {pessoas} pedidos, 1 aceito e {pessoas - 1} com 409", f"{n} pedidos, {recusados} com 409",
                  n == pessoas and recusados == pessoas - 1)
        gravado = [conf.get(k) for k in ("lugares_vendidos_na_rodada", "lugares_guardados", "contas_com_lugar_guardado")]
        linha("no banco: 4 vendidos, 4 guardados, 1 conta guardando", "/".join(map(str, gravado)), gravado == [4, 4, 1])
    for meta, prazo, rotas_da_meta in [("p95 das leituras até 300 ms", 300, LEITURAS),
                                       ("p95 de entrar, guardar e comprar até 1000 ms", 1000,
                                        ["entrar", "guardar", "comprar"])]:
        tempos = [int(x["p95"]) for x in r if x["rota"] in rotas_da_meta]
        if tempos:
            veredito = ("passou" if max(tempos) <= prazo else "NÃO PASSOU") if cenario in "AB" else "não é meta aqui"
            print(f"{meta} | pior rota: {max(tempos)} ms | {veredito}")
    return 1 if falhou else 0


if sys.argv[1] == "julgar":
    sys.exit(julgar(sys.argv[2], sys.argv[3], sys.argv[4], int(sys.argv[5])))
elif sys.argv[1] == "rotas":
    rotas(sys.argv[2], sys.argv[3])
elif sys.argv[1] == "sql":
    sql(sys.argv[2])
else:
    caos(sys.argv[2], sys.argv[3:])
