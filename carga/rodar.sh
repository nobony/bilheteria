#!/usr/bin/env bash
# O teste de carga, do começo ao fim: cria um pod descartável, roda os cenários, confere o banco e apaga tudo.
#
#   bash carga/rodar.sh IMAGEM                  # A, B e C três vezes, a prova, D, E e F uma vez (uns 30 min)
#   bash carga/rodar.sh IMAGEM A1 B1            # só estas rodadas (letra = cenário, número = rodada; P = prova de que a conferência acusa; ponha P logo depois de A ou B)
#
# Variáveis: MANTER=1 não apaga o pod no fim; PESSOAS, DURACAO e SUBIDA encurtam um ensaio;
# RESULTADOS muda a pasta dos CSV. As senhas são sorteadas e ficam fora do repositório.
# POD muda o nome do pod, que precisa começar com tmpclaude-. Sai com código 1 se alguma rodada falhar.
set -euo pipefail
AQUI_CARGA=$(cd "$(dirname "$0")" && pwd)
[ $# -ge 1 ] || { sed -n 2,9p "$0" >&2; exit 1; }
IMAGEM=$1
shift
RODADAS=${*:-A1 A2 A3 B1 B2 B3 P C1 C2 C3 D1 E1 F1}
POD=${POD:-tmpclaude-e9-carga}
# Os nomes e as funções curtas (sql, esperar, cpu_usec) são os das medições da etapa 7.
. "$AQUI_CARGA/../medicoes/redis/comum.sh"
RESULTADOS=${RESULTADOS:-$AQUI_CARGA/resultados}
PESSOAS=${PESSOAS:-500}
mkdir -p "$RESULTADOS"

# A limpeza só apaga o que este script criou, agora ou em uma execução anterior com MANTER=1.
MEU_POD='' MEU_VOLUME='' MINHA_PASTA=''
limpar() {
    [ -z "$MEU_POD" ] || podman pod rm -f -t 0 "$POD" >/dev/null 2>&1 || true
    [ -z "$MEU_VOLUME" ] || podman volume rm "$POD-dados" >/dev/null 2>&1 || true
    [ -z "$MINHA_PASTA" ] || rm -rf "$TRABALHO"
}

# $TRABALHO/manter guarda o número do pod deixado por MANTER=1. Sem essa prova, o que já existe não é tocado.
conferir_dono() {
    if [ -f "$TRABALHO/manter" ] && podman pod exists "$POD" &&
        [ "$(podman pod inspect --format '{{.Id}}' "$POD")" = "$(cat "$TRABALHO/manter")" ]; then
        MEU_POD=1 MEU_VOLUME=1 MINHA_PASTA=1
    elif podman pod exists "$POD" || podman volume exists "$POD-dados" || [ -e "$TRABALHO" ]; then
        echo "recusado: já existe pod, volume ou pasta de $POD que não é de uma execução com MANTER=1" >&2
        exit 1
    fi
}

preparar() {
    mkdir -p "$TRABALHO"; MINHA_PASTA=1
    sortear() { head -c 18 /dev/urandom | od -An -tx1 | tr -d ' \n'; }
    printf 'SENHA_DONO=%s\nSENHA_API=%s\nSENHA_CONTAS=%s\n' "$(sortear)" "$(sortear)" "$(sortear)" > "$TRABALHO/senhas"
    chmod 600 "$TRABALHO/senhas"
    . "$TRABALHO/senhas"
    # Nenhuma porta publicada: o k6 roda dentro do pod e fala direto com a API.
    podman pod create --name "$POD" >/dev/null; MEU_POD=1
    [ -z "${MANTER:-}" ] || podman pod inspect --format '{{.Id}}' "$POD" > "$TRABALHO/manter"
    podman volume create "$POD-dados" >/dev/null; MEU_VOLUME=1
    POSTGRES_PASSWORD=$SENHA_DONO podman run -d --pod "$POD" --name "$POD-db" -v "$POD-dados:/var/lib/postgresql" \
        --env POSTGRES_USER=bilheteria --env POSTGRES_PASSWORD --env POSTGRES_INITDB_ARGS=--auth-host=scram-sha-256 \
        "$PG" >/dev/null
    esperar podman exec "$POD-db" pg_isready -h 127.0.0.1 -U bilheteria
    DB_SENHA=$SENHA_DONO podman run --rm --pod "$POD" --env DB_SENHA \
        --env SPRING_PROFILES_ACTIVE=migracao,demo "$IMAGEM" >/dev/null
    echo "alter role bilheteria_api login password '$SENHA_API'" | sql
    # 500 contas e umas 3.000 compras delas, como na etapa 7.
    { echo "\\set senha '$SENHA_CONTAS'"; cat "$AQUI_CARGA/../medicoes/redis/dados.sql"; } | sql
    echo "create table carga_base as select distinct codigo from reserva" | sql
}

# A API nova em cada rodada, como depois de uma atualização. Com "reais", os limites de pedidos do site.
subir() {
    . "$TRABALHO/senhas"
    local limites=()
    if [ "${1:-}" != reais ]; then
        for r in LOGINPOREMAIL LOGINPORIP CRIARCONTA ENVIOS LEITURAS; do
            limites+=(--env "BILHETERIA_LIMITE_${r}_MAXIMO=100000000")
        done
    fi
    podman rm -f -t 5 "$POD-api" >/dev/null 2>&1 || true
    DB_API_SENHA=$SENHA_API podman run -d --pod "$POD" --name "$POD-api" --env DB_API_SENHA "${limites[@]}" \
        "$IMAGEM" >/dev/null
    esperar podman exec "$POD-api" curl -fs http://localhost:8080/actuator/health
}

# Volta o banco ao estado de antes das rodadas e escolhe as sessões.
arrumar() {
    sql <<'S'
delete from pagamento where codigo not in (select codigo from carga_base);
delete from reserva where codigo not in (select codigo from carga_base);
delete from reserva_temporaria;
delete from spring_session;
vacuum analyze;
checkpoint;
S
    echo "select json_agg(id order by horario, id) from sessao
        where horario > now() + interval '2 hours' and not cancelada" | sql > "$TRABALHO/sessoes.json"
}

# A sessão da abertura de vendas: a de sala maior, esvaziada.
abrir_vendas() {
    SESSAO=$(echo "select s.id from sessao s where s.horario > now() + interval '1 day' and not s.cancelada
        order by (select count(*) from assento a where a.sala_id = s.sala_id) desc, s.horario limit 1" | sql)
    sql <<S
delete from pagamento where codigo in (select codigo from reserva where sessao_id = $SESSAO);
delete from reserva where sessao_id = $SESSAO;
S
}

# A cada 3 s: memória dos dois containers e as conexões da API no banco (ativas, abertas, esperando trava).
vigiar() {
    while :; do
        a=$(podman exec "$POD-api" cat /sys/fs/cgroup/memory.current 2>/dev/null || echo 0)
        d=$(podman exec "$POD-db" cat /sys/fs/cgroup/memory.current 2>/dev/null || echo 0)
        c=$(echo "select count(*) filter (where state <> 'idle'), count(*),
                  count(*) filter (where wait_event_type = 'Lock')
                  from pg_stat_activity where usename = 'bilheteria_api'" | sql 2>/dev/null || echo "0|0|0")
        echo "$a|$d|$c"
        sleep 3
    done > "$TRABALHO/vigia"
}

agora() { date +%s%3N; }

# O caos do cenário E: congela o banco por 10 s aos 60 s e o reinicia aos 120 s.
atrapalhar() {
    sleep "${CAOS_1:-60}"
    local i1 f1 i2
    i1=$(agora); podman pause "$POD-db" >/dev/null; sleep 10; podman unpause "$POD-db" >/dev/null; f1=$(agora)
    sleep "${CAOS_2:-50}"
    i2=$(agora); podman restart -t 10 "$POD-db" >/dev/null
    esperar podman exec "$POD-db" pg_isready -h 127.0.0.1 -U bilheteria
    echo "congelado $i1 $f1 reiniciado $i2 $(agora)" > "$TRABALHO/marcos"
}

csv() { [ -s "$RESULTADOS/$1" ] || echo "$2" > "$RESULTADOS/$1"; cat >> "$RESULTADOS/$1"; }

# O caos do cenário F: mata a API aos 50 s e de novo 40 s depois, e a sobe em seguida.
matar_api() {
    local espera i marcos=''
    for espera in 50 40; do
        sleep "$espera"
        i=$(agora); podman kill "$POD-api" >/dev/null; podman start "$POD-api" >/dev/null
        esperar podman exec "$POD-api" curl -fs http://localhost:8080/actuator/health
        marcos+="api_morta $i $(agora) "
    done
    echo "$marcos" > "$TRABALHO/marcos"
}

# Estraga o banco da rodada anterior, confere e desfaz (provar.sql). Toda conferência "falha_" estragada precisa acusar.
provar() {
    { python3 "$AQUI_CARGA/resumir.py" sql "$TRABALHO/eventos.log"
      cat "$AQUI_CARGA/provar.sql" "$AQUI_CARGA/conferir.sql"; echo "rollback;"; } \
        | sql | grep '|' | tr '|' ',' > "$TRABALHO/prova"
    { echo conferencia,quantidade; cat "$TRABALHO/prova"; } > "$RESULTADOS/prova.csv"
    grep '^falha_' "$TRABALHO/prova" | tr '\n' ' '
    echo
    local cegas
    cegas=$(grep '^falha_.*,0$' "$TRABALHO/prova" | cut -d, -f1 | tr '\n' ' ' || true)
    if [ -z "$cegas" ] && grep -q '^falha_' "$TRABALHO/prova"; then
        echo "P | toda falha_ acusou o estrago | passou" >> "$TRABALHO/resumo"
    else
        echo "P | toda falha_ acusou o estrago | NÃO PASSOU: em zero: $cegas" >> "$TRABALHO/resumo"
        FALHAS+="P "
    fi
}

rodada() {
    local cenario=${1:0:1} numero=${1:1} roteiro=dia.js limites='' SESSAO=0
    local duracao=${DURACAO:-180}
    case $cenario in
        P) provar; return ;;
        A | E) ;;
        F) duracao=${DURACAO:-90} ;;
        B) roteiro=abertura.js ;;
        C) roteiro=corrida.js ;;
        D) limites=reais duracao=${DURACAO:-60} ;;
        *) echo "cenário desconhecido: $1" >&2; return 1 ;;
    esac
    arrumar
    if [[ $cenario == [BC] ]]; then abrir_vendas; fi
    subir $limites
    . "$TRABALHO/senhas"

    vigiar & local vigia=$!
    local caos=''
    if [ "$cenario" = E ]; then atrapalhar & caos=$!; fi
    if [ "$cenario" = F ]; then matar_api & caos=$!; fi
    local antes_api antes_db t0
    antes_api=$(cpu_usec "$POD-api"); antes_db=$(cpu_usec "$POD-db"); t0=$(agora)
    : > "$TRABALHO/eventos.log"
    SENHA_CONTAS=$SENHA_CONTAS podman run --rm --pod "$POD" --name "$POD-k6" --user 0 --memory 2g \
        -e SENHA_CONTAS -e CENARIO="$cenario" -e SESSAO="$SESSAO" -e PESSOAS="$PESSOAS" -e DURACAO="$duracao" \
        -e SUBIDA="${SUBIDA:-30}" -e ENTRADA="${ENTRADA:-25}" -e PRAZO_CURTO="${PRAZO_CURTO:-11ms}" -v "$AQUI_CARGA:/roteiro:ro" -v "$TRABALHO:/trabalho" \
        --entrypoint sh "$K6" -c "k6 run -q --no-usage-report --log-format raw \
            --console-output /trabalho/eventos.log /roteiro/$roteiro >/trabalho/k6.log 2>&1; s=\$?
            awk '/^usage_usec/{print \$2}' /sys/fs/cgroup/cpu.stat > /trabalho/k6.cpu
            cat /sys/fs/cgroup/memory.peak > /trabalho/k6.mem; exit \$s" || { tail -n 30 "$TRABALHO/k6.log"; return 1; }
    local t1 depois_api depois_db
    t1=$(agora); depois_api=$(cpu_usec "$POD-api"); depois_db=$(cpu_usec "$POD-db")
    [ -z "$caos" ] || wait "$caos"
    kill "$vigia" 2>/dev/null || true; wait "$vigia" 2>/dev/null || true

    python3 "$AQUI_CARGA/resumir.py" rotas "$cenario,$numero" "$TRABALHO/resumo.json" > "$TRABALHO/rotas"
    csv < "$TRABALHO/rotas" rotas.csv \
        cenario,rodada,rota,p50_ms,p95_ms,p99_ms,max_ms,pedidos,inesperados,erro500,erro503,sem_resposta,ocupado_409,limite_429

    # A conferência do banco, em uma sessão só do psql.
    { python3 "$AQUI_CARGA/resumir.py" sql "$TRABALHO/eventos.log"; cat "$AQUI_CARGA/conferir.sql"; } \
        | sql | tr '|' ',' | sed "s/^/$cenario,$numero,/" > "$TRABALHO/conf"
    if [ "$cenario" = F ]; then
        echo "$cenario,$numero,achadas_depois_de_perder_a_resposta,$(grep -c '"k":"achou"' "$TRABALHO/eventos.log" || true)" \
            >> "$TRABALHO/conf"
    fi
    csv < "$TRABALHO/conf" conferencia.csv cenario,rodada,conferencia,quantidade

    # Memória em MiB (pico) e processadores ocupados em média, do começo ao fim do k6.
    local mem_api cpu_db
    mem_api=$(podman exec "$POD-api" cat /sys/fs/cgroup/memory.peak)
    # Em F, o contador e o pico da API são só os de depois da última subida.
    # O contador do banco zera quando ele reinicia: no cenário E não há número.
    cpu_db=$([ "$cenario" = E ] || python3 -c "print(f'{($depois_db-$antes_db)/1000/($t1-$t0):.2f}')")
    python3 - "$TRABALHO/vigia" <<P | csv maquina.csv cenario,rodada,segundos,cpu_api,cpu_db,cpu_k6,mem_api_pico_mib,mem_db_max_mib,mem_k6_pico_mib,conexoes_ativas_max,conexoes_abertas_max,conexoes_em_trava_max
import sys
v = [list(map(int, l.strip().split("|"))) for l in open(sys.argv[1]) if l.count("|") == 4]
maior = lambda i: max(x[i] for x in v)
s = ($t1 - $t0) / 1000
print(f"$cenario,$numero,{s:.0f},{'' if '$cenario' == 'F' else f'{($depois_api-$antes_api)/1e6/s:.2f}'},$cpu_db,{$(cat "$TRABALHO/k6.cpu")/1e6/s:.2f},"
      f"{$mem_api/2**20:.0f},{maior(1)/2**20:.0f},{$(cat "$TRABALHO/k6.mem")/2**20:.0f},{maior(2)},{maior(3)},{maior(4)}")
P
    if [[ $cenario == [EF] ]]; then
        python3 "$AQUI_CARGA/resumir.py" caos "$TRABALHO/eventos.log" $(cat "$TRABALHO/marcos") | sed "s/^/$numero,/" \
            | csv caos.csv rodada,interrupcao,fora_s,respostas_erradas,por_status,ultima_errada_s_depois,ultima_lenta_s_depois
    fi
    # O que houve de inesperado, para ler na hora. O registro inteiro fica só até a limpeza.
    grep '"k":"err"' "$TRABALHO/eventos.log" | head -n 5 || true
    podman logs "$POD-api" 2>&1 | grep -E ' (ERROR|WARN) ' | sed -E 's/^[^ ]+ +//' | cut -c1-160 | sort | uniq -c \
        | sort -rn | head -n 5 || true
    cp "$TRABALHO/eventos.log" "$TRABALHO/eventos-$1.log"
    cut -d, -f3,4 "$TRABALHO/conf" | tr '\n' ' '
    echo
    cut -d, -f3,5,8,9 "$TRABALHO/rotas"
    python3 "$AQUI_CARGA/resumir.py" julgar "$cenario" "$TRABALHO/rotas" "$TRABALHO/conf" "$PESSOAS" \
        > "$TRABALHO/julgado" || FALHAS+="$1 "
    sed "s/^/$1 | /" "$TRABALHO/julgado" >> "$TRABALHO/resumo"
}

conferir_dono
# Só a partir daqui há algo para limpar.
[ "${MANTER:-}" ] || trap limpar EXIT
[ -n "$MEU_POD" ] || preparar
FALHAS=''
: > "$TRABALHO/resumo"
for r in $RODADAS; do
    echo "== $r $(date +%T)"
    rodada "$r"
done
echo "== Resumo (rodada | meta | resultado)"
cat "$TRABALHO/resumo"
if [ -n "$FALHAS" ]; then
    echo "FALHOU: $FALHAS" >&2
    exit 1
fi
echo "Tudo certo."

