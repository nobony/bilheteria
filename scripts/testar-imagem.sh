#!/usr/bin/env bash
# Confere a imagem pronta em um banco vazio e descartável, como na primeira implantação:
# a API se recusa a subir antes da migração, a migração termina bem, e só então a API responde.
# Uso: bash scripts/testar-imagem.sh IMAGEM. Não publica portas e apaga tudo no fim.
set -euo pipefail
imagem=$1
pod=${POD:-teste-da-imagem}

falhar() {
    echo "FALHOU: $1" >&2
    exit 1
}

# Espera até 60 s o comando dar certo.
esperar() {
    for _ in $(seq 60); do
        "$@" >/dev/null 2>&1 && return
        sleep 1
    done
    return 1
}

podman pod create --name "$pod" >/dev/null
trap 'podman pod rm --force --time 0 "$pod" >/dev/null' EXIT

podman run --detach --pod "$pod" --name "$pod-db" --tmpfs /var/lib/postgresql \
    --env POSTGRES_USER=bilheteria --env POSTGRES_PASSWORD=dono-descartavel \
    --env POSTGRES_INITDB_ARGS=--auth-host=scram-sha-256 docker.io/library/postgres:18 >/dev/null
esperar podman exec "$pod-db" pg_isready -h 127.0.0.1 -U bilheteria || falhar "o banco não iniciou"

echo "1. A API para sozinha em um banco sem migração"
codigo=0
saida=$(timeout 60 podman run --rm --pod "$pod" --env DB_API_SENHA=api-descartavel "$imagem" 2>&1) || codigo=$?
[ "$codigo" -eq 1 ] || falhar "a API deveria sair com o código 1, e foi $codigo"
grep -q "O banco não está pronto para a API" <<<"$saida" || falhar "a API não explicou o motivo"

echo "2. A migração termina com o código 0"
podman run --rm --pod "$pod" --env DB_SENHA=dono-descartavel \
    --env SPRING_PROFILES_ACTIVE=migracao,demo "$imagem" >/dev/null || falhar "a migração saiu com o código $?"

echo "3. A API sobe com o papel dela e lista as sessões"
podman exec "$pod-db" psql -q -U bilheteria -c "alter role bilheteria_api login password 'api-descartavel'"
podman run --detach --pod "$pod" --name "$pod-api" --env DB_API_SENHA=api-descartavel "$imagem" >/dev/null
esperar podman exec "$pod-api" curl -fs http://localhost:8080/actuator/health || falhar "a API não respondeu"
sessoes=$(podman exec "$pod-api" curl -fs http://localhost:8080/sessoes)
[[ $sessoes == *'"id"'* ]] || falhar "a API não listou as sessões"

echo "Tudo certo."
