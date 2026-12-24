"""Transforma o resumo do k6 em linhas de CSV. Uso: linhas.py resumo.json prefixo,das,colunas "cpu,..."."""
import json
import sys

m = json.load(open(sys.argv[1]))["metrics"]
descartadas = m.get("dropped_iterations", {}).get("values", {}).get("count", 0)


def linha(rota, sufixo):
    d = m.get("http_req_duration" + sufixo, {}).get("values")
    n = m.get("http_reqs" + sufixo, {}).get("values")
    c = m.get("checks" + sufixo, {}).get("values")
    if not d or not n or not n["count"]:
        return
    print(",".join([sys.argv[2], rota, f"{d['med']:.2f}", f"{d['p(95)']:.2f}", f"{d['p(99)']:.2f}",
                    str(n["count"]), str(c["fails"]), str(descartadas), sys.argv[3]]))


linha("todas", "")
for r in ["mapa", "guardados", "eventos", "sessoes", "conta", "guardar", "comprar"]:
    linha(r, "{rota:%s}" % r)
