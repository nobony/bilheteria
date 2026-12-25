#!/bin/bash
# Guarda uma cópia do banco. Uso: backup.sh [diario|antes-da-migracao|antes-de-restaurar]
# Com "backup.sh antes-da-migracao N", só faz a cópia se o banco existe e ainda não chegou na migração N.
set -euo pipefail
umask 077
# shellcheck source=/dev/null
. "$(dirname "$0")/instalacao.conf"
motivo=${1:-diario}
case $motivo in diario | antes-da-migracao | antes-de-restaurar) ;; *) echo "motivo desconhecido: $motivo" >&2; exit 2 ;; esac
[ "$MANTER" -ge 1 ] || { echo "é preciso guardar pelo menos um backup" >&2; exit 2; }

consultar() { podman exec "$DB_CONTAINER" psql -U bilheteria -d bilheteria -v ON_ERROR_STOP=1 -At -c "$1"; }

# Logo depois de ligar a máquina, o banco pode ainda estar subindo.
for tentativa in $(seq 30); do
    podman exec "$DB_CONTAINER" pg_isready -q -h 127.0.0.1 -U bilheteria && break
    [ "$tentativa" -lt 30 ] || { echo "FALHOU: o banco não responde; nenhum backup foi feito" >&2; exit 1; }
    sleep 2
done

if [ -n "${2:-}" ]; then
    # Um número errado aqui pularia o backup em silêncio.
    [ "$2" -ge 1 ] || { echo "número de migração inválido: $2" >&2; exit 2; }
    # Banco sem nenhuma tabela é uma instalação nova: não há o que guardar.
    tabelas=$(consultar "select count(*) from pg_tables where schemaname = 'public'")
    [ "$tabelas" -gt 0 ] || exit 0
    if [ "$(consultar "select to_regclass('public.flyway_schema_history') is not null")" = t ]; then
        atual=$(consultar "select coalesce(max(version::int), 0) from flyway_schema_history where success")
        [ "$atual" -lt "$2" ] || exit 0
    fi
fi

mkdir -p "$PASTA_BACKUP"
chmod 700 "$PASTA_BACKUP"
# Um backup por vez. Quem chega depois espera, mas não para sempre.
exec 9> "$PASTA_BACKUP/.trava"
flock -w 300 9 || { echo "FALHOU: outro backup está em andamento há mais de 5 minutos; nenhum backup foi feito" >&2; exit 1; }

data='[0-9]{8}T[0-9]{6}\.[0-9]{3}Z'
# Lista os arquivos desta instalação cujo nome termina no padrão pedido.
listar() {
    find "$PASTA_BACKUP" -maxdepth 1 -type f -printf '%f\n' | { grep -xE "${INSTALACAO}-${data}-$1" || true; }
}
# Com a trava na mão ninguém está escrevendo: um ".parcial" é sobra de um backup morto à força.
listar '(diario|antes-da-migracao|antes-de-restaurar)\.dump\.parcial' |
    while IFS= read -r sobra; do rm -- "${PASTA_BACKUP:?}/${sobra:?}"; done

final="$PASTA_BACKUP/$INSTALACAO-$(date -u +%Y%m%dT%H%M%S.%3NZ)-$motivo.dump"
parcial="$final.parcial"
trap 'rm -f "${parcial:?}"' EXIT
# Sem --lock-wait-timeout, uma tabela travada prenderia o backup sem prazo.
# Quem está conectado (spring_session) não vai na cópia: restaurar não traz acessos antigos de volta.
podman exec "$DB_CONTAINER" pg_dump -U bilheteria -Fc --lock-wait-timeout=60s \
    --exclude-table-data='public.spring_session*' bilheteria > "$parcial" ||
    { echo "FALHOU: o pg_dump não terminou (uma tabela ficou travada por mais de 60 s?); nenhum backup foi feito" >&2; exit 1; }
# Lê o arquivo inteiro de volta: um backup cortado não passa daqui, e não ganha o nome final.
podman exec -i "$DB_CONTAINER" pg_restore -f /dev/null < "$parcial" ||
    { echo "FALHOU: o arquivo gerado não pôde ser lido de volta; nenhum backup foi feito" >&2; exit 1; }
sync "$parcial"
mv "$parcial" "$final"
echo "backup feito: $final"

# Só depois de um backup novo e bom os mais velhos saem, e só os que têm o nome que este programa dá.
listar "${motivo}\.dump" | sort -r | tail -n +"$((MANTER + 1))" |
    while IFS= read -r velho; do rm -- "${PASTA_BACKUP:?}/${velho:?}"; done
