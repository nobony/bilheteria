# Nomes e funções dos outros scripts. Tudo descartável: troque por variáveis de ambiente se quiser.
POD=${POD:-tmpclaude-redis}
# Os scripts apagam o pod, o volume e a pasta com este nome. Só um nome descartável passa: nunca o da instalação.
[[ $POD =~ ^tmpclaude-[A-Za-z0-9_.-]+$ ]] || { echo "recusado: POD=$POD não começa com tmpclaude-" >&2; exit 1; }
PORTA_API=${PORTA_API:-18540}
PORTA_DB=${PORTA_DB:-55453}
IMAGEM=${IMAGEM:-localhost/$POD-atual}
PG=docker.io/library/postgres:18
K6=docker.io/grafana/k6:2.4.0
VALKEY=docker.io/valkey/valkey:8.0.14-alpine
AQUI=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
# Senhas sorteadas, guardadas fora do repositório até o limpar.sh.
# Não se troca por variável: esta pasta é apagada no fim.
TRABALHO=$HOME/.cache/$POD

sql() { podman exec -i "$POD-db" psql -v ON_ERROR_STOP=1 -q -U bilheteria -At "$@"; }

esperar() {
    for _ in $(seq 90); do "$@" >/dev/null 2>&1 && return; sleep 1; done
    echo "não respondeu: $*" >&2
    return 1
}

# Sobe (ou troca) a API, com os limites de pedidos enormes, iguais em todas as variantes.
subir_api() {
    . "$TRABALHO/senhas"
    local limites=()
    for r in LOGINPOREMAIL LOGINPORIP CRIARCONTA ENVIOS LEITURAS; do
        limites+=(--env "BILHETERIA_LIMITE_${r}_MAXIMO=100000000")
    done
    podman rm -f -t 5 "$POD-api" >/dev/null 2>&1 || true
    DB_API_SENHA=$SENHA_API podman run -d --pod "$POD" --name "$POD-api" --env DB_API_SENHA "${limites[@]}" \
        --env SPRING_DATA_REDIS_HOST=localhost "${1:-$IMAGEM}" >/dev/null
    esperar podman exec "$POD-api" curl -fs http://localhost:8080/actuator/health
}

subir_valkey() {
    podman rm -f -t 0 "$POD-valkey" >/dev/null 2>&1 || true
    podman run -d --pod "$POD" --name "$POD-valkey" "$VALKEY" valkey-server --save '' --appendonly no >/dev/null
    esperar podman exec "$POD-valkey" valkey-cli ping
}
parar_valkey() { podman rm -f -t 0 "$POD-valkey" >/dev/null 2>&1 || true; }

# Processador gasto por um container até agora, em microssegundos (cgroup v2).
cpu_usec() {
    { podman exec "$1" cat /sys/fs/cgroup/cpu.stat 2>/dev/null || echo "usage_usec 0"; } | grep '^usage_usec' | cut -d' ' -f2
}
