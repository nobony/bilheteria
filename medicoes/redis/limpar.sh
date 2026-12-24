#!/usr/bin/env bash
# Apaga o pod de medição, o volume dele e as senhas sorteadas. As imagens ficam.
set -euo pipefail
. "$(dirname "$0")/comum.sh"
podman pod rm -f -t 0 "$POD" >/dev/null 2>&1 || true
podman volume rm "$POD-dados" >/dev/null 2>&1 || true
rm -rf "$TRABALHO"
