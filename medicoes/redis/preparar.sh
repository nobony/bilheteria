#!/usr/bin/env bash
# Cria o pod de medição: banco em volume, migração com a programação da demonstração, vendas, 500 contas e a API.
# Uso: bash medicoes/redis/preparar.sh   (na raiz do repositório; constrói a imagem se ela não existir)
set -euo pipefail
. "$(dirname "$0")/comum.sh"
podman image exists "$IMAGEM" || podman build -q -t "$IMAGEM" "$AQUI/../.."
podman pod exists "$POD" && { echo "o pod $POD já existe: rode limpar.sh" >&2; exit 1; }
podman volume exists "$POD-dados" && { echo "o volume $POD-dados já existe: não foi criado agora" >&2; exit 1; }
mkdir -p "$TRABALHO"
sortear() { head -c 18 /dev/urandom | od -An -tx1 | tr -d ' \n'; }
printf 'SENHA_DONO=%s\nSENHA_API=%s\nSENHA_CONTAS=%s\n' "$(sortear)" "$(sortear)" "$(sortear)" > "$TRABALHO/senhas"
chmod 600 "$TRABALHO/senhas"
. "$TRABALHO/senhas"

podman pod create --name "$POD" -p "127.0.0.1:$PORTA_DB:5432" -p "127.0.0.1:$PORTA_API:8080" >/dev/null
# A marca de quem criou: o limpar.sh só apaga o que tiver esta.
podman pod inspect --format '{{.Id}}' "$POD" > "$TRABALHO/dono"
POSTGRES_PASSWORD=$SENHA_DONO podman run -d --pod "$POD" --name "$POD-db" -v "$POD-dados:/var/lib/postgresql" \
    --env POSTGRES_USER=bilheteria --env POSTGRES_PASSWORD --env POSTGRES_INITDB_ARGS=--auth-host=scram-sha-256 \
    "$PG" >/dev/null
esperar podman exec "$POD-db" pg_isready -h 127.0.0.1 -U bilheteria
DB_SENHA=$SENHA_DONO podman run --rm --pod "$POD" --env DB_SENHA \
    --env SPRING_PROFILES_ACTIVE=migracao,demo "$IMAGEM" >/dev/null
echo "alter role bilheteria_api login password '$SENHA_API'" | sql
# \set não vale dentro de texto: a senha entra pela entrada padrão, e não nos argumentos do processo.
{ echo "\\set senha '$SENHA_CONTAS'"; cat "$AQUI/dados.sql"; } | sql
subir_api
echo "pronto"
