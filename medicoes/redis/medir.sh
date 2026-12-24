#!/usr/bin/env bash
# Mede as variantes em 3 rodadas, em ordem alternada. Uso: medir.sh ARQUIVO.csv variante...
# A imagem de cada variante é localhost/$POD-VARIANTE (veja "variante" em lib-medir.sh).
set -euo pipefail
. "$(dirname "$0")/lib-medir.sh"
saida=$1; shift
variantes=("$@")
[ -s "$saida" ] || echo "$CSV_CABECALHO" > "$saida"
for n in ${RODADAS:-1 2 3}; do
    ordem=("${variantes[@]}")
    # Rodada par: ordem invertida.
    if ((n % 2 == 0)); then mapfile -t ordem < <(printf '%s\n' "${variantes[@]}" | tac); fi
    for v in "${ordem[@]}"; do
        variante "$v"
        rodada "aquecimento-$v" 5 "$n" 40 "$TRABALHO/aquecimento.csv" >/dev/null
        for x in ${CARGAS:-1 5}; do rodada "$v" "$x" "$n" "${SEGUNDOS:-40}" "$saida"; done
    done
done
