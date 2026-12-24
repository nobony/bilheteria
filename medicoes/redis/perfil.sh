#!/usr/bin/env bash
# Onde o tempo é gasto: consultas mais caras (pg_stat_statements) e o que as conexões da API esperam.
# Não é medição de velocidade: ligar a extensão reinicia o banco. Uso: perfil.sh [X]
set -euo pipefail
. "$(dirname "$0")/lib-medir.sh"
religar() { podman restart "$POD-db" >/dev/null; esperar podman exec "$POD-db" pg_isready -h 127.0.0.1; }
echo "alter system set shared_preload_libraries='pg_stat_statements'" | sql
religar
echo "create extension if not exists pg_stat_statements" | sql
variante atual
rodada aquecimento 5 1 25 "$TRABALHO/aquecimento.csv" >/dev/null
echo "select pg_stat_statements_reset()" | sql >/dev/null
(
    sleep 8
    for _ in $(seq 15); do
        echo "select coalesce(wait_event_type,'CPU')||'/'||coalesce(wait_event,'-')||' '||state
              from pg_stat_activity where usename='bilheteria_api'" | sql
        sleep 1
    done | sort | uniq -c | sort -rn | head -8 >"$TRABALHO/esperas.txt"
) &
rodada perfil "${1:-12}" 1 30 "$TRABALHO/perfil.csv"
wait
echo "### esperas (amostras)"; cat "$TRABALHO/esperas.txt"
echo "### consultas: chamadas | total ms | média ms"
echo "select calls, round(total_exec_time::numeric), round(mean_exec_time::numeric, 3),
      left(regexp_replace(query, '\s+', ' ', 'g'), 90)
      from pg_stat_statements order by total_exec_time desc limit 8" | sql
echo "drop extension pg_stat_statements; alter system reset shared_preload_libraries" |
    podman exec -i "$POD-db" psql -q -U bilheteria -f -
religar
