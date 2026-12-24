#!/usr/bin/env bash
# O que acontece quando o Valkey cai no meio, na variante dos acessos. Uso: cair.sh
set -euo pipefail
. "$(dirname "$0")/comum.sh"
. "$TRABALHO/senhas"
subir_valkey
subir_api "localhost/$POD-acessos"

# pedido ROTA [argumentos do curl]: mostra o código e o tempo.
pedido() {
    local rota=$1; shift
    podman exec "$POD-api" curl -s -m ${ESPERA:-10} -o /dev/null -w "  %{http_code} em %{time_total}s  $rota\n" "$@" \
        "http://localhost:8080$rota" || echo "  sem resposta  $rota"
}
entrar() {
    podman exec "$POD-api" curl -s -m ${ESPERA:-10} -D - -o /dev/null -w '  %{http_code} em %{time_total}s  entrar\n' \
        -H 'X-XSRF-TOKEN: a' -H 'Cookie: XSRF-TOKEN=a' --data "email=carga1@exemplo.invalid&senha=$SENHA_CONTAS" \
        http://localhost:8080/conta/entrar
}
tudo() {
    echo " com o cookie de quem já tinha entrado:"
    for r in /conta /eventos /reservas; do pedido $r -b "SESSION=$acesso"; done
    echo " sem cookie:"
    for r in /eventos / /actuator/health; do pedido $r; done
    echo " login novo:"; entrar | grep ' em ' || true
}

acesso=$(entrar | grep -oP 'SESSION=\K[^;]+')
echo "### Valkey no ar"; tudo
echo "### Valkey congelado (podman pause)"; podman pause "$POD-valkey" >/dev/null; tudo
podman unpause "$POD-valkey" >/dev/null
echo "### Valkey parado"; podman stop -t 2 "$POD-valkey" >/dev/null; tudo
echo "### Valkey de volta, sem dados em disco"; subir_valkey; sleep 3; tudo
echo " (200 em /conta é conectado; 204 é desconectado)"
