#!/usr/bin/env bash
# Sobe a carga em degraus até o p95 de todas as rotas passar de 300 ms. Uso: quebra.sh ARQUIVO.csv variante rodada X...
set -euo pipefail
. "$(dirname "$0")/lib-medir.sh"
saida=$1; v=$2; n=$3; shift 3
[ -s "$saida" ] || echo "$CSV_CABECALHO" > "$saida"
variante "$v"
rodada "aquecimento-$v" 5 "$n" 40 "$TRABALHO/aquecimento.csv" >/dev/null
for x in "$@"; do
    linha=$(rodada "$v" "$x" "$n" "${SEGUNDOS:-30}" "$saida")
    echo "$linha"
    p95=$(echo "$linha" | cut -d, -f6)
    if python3 -c "import sys; sys.exit($p95 <= 300)"; then break; fi
done
