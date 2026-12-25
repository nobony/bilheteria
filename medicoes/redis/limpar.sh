#!/usr/bin/env bash
# Apaga o pod de medição, o volume dele e as senhas sorteadas. As imagens ficam.
set -euo pipefail
. "$(dirname "$0")/comum.sh"
[ -f "$TRABALHO/dono" ] || { echo "nada a apagar: o preparar.sh não criou o pod $POD" >&2; exit 1; }
if podman pod exists "$POD" && [ "$(podman pod inspect --format '{{.Id}}' "$POD")" != "$(cat "$TRABALHO/dono")" ]; then
    echo "recusado: o pod $POD não é o que o preparar.sh criou" >&2
    exit 1
fi
podman pod rm -f -t 0 "$POD" >/dev/null 2>&1 || true
podman volume rm "$POD-dados" >/dev/null 2>&1 || true
rm -rf "$TRABALHO"
