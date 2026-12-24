# Uma rodada de carga e o login. Usado por medir.sh e quebra.sh.
. "$(dirname "${BASH_SOURCE[0]}")/comum.sh"
CSV_CABECALHO=variante,x,rodada,rota,p50_ms,p95_ms,p99_ms,pedidos,erros,descartadas,segundos,cpu_api,cpu_db,cpu_valkey,cpu_k6

k6() {
    . "$TRABALHO/senhas"
    SENHA_CONTAS=$SENHA_CONTAS podman run --rm --pod "$POD" --name "$POD-k6" --user 0 --cpus 8 --memory 1g \
        -e SENHA_CONTAS -e X -e DURACAO -e SO -v "$AQUI:/roteiro:ro" -v "$TRABALHO:/trabalho" \
        --entrypoint sh "$K6" -c "k6 run -q --no-usage-report /roteiro/$1 >/trabalho/k6.log 2>&1; s=\$?
            awk '/^usage_usec/{print \$2}' /sys/fs/cgroup/cpu.stat > /trabalho/k6.cpu; exit \$s"
}

# Volta o banco ao mesmo estado antes de cada rodada e escolhe os lugares que a carga vai comprar.
arrumar() {
    sql <<'S'
delete from pagamento p using reserva r where r.codigo = p.codigo and r.nome_cliente = 'Carga';
delete from reserva where nome_cliente = 'Carga';
delete from reserva_temporaria;
vacuum analyze reserva, pagamento, reserva_temporaria, spring_session, spring_session_attributes;
checkpoint;
S
    echo "select json_agg(id) from sessao where horario > now() + interval '1 day' and not cancelada" | sql > "$TRABALHO/sessoes.json"
    echo "select json_agg(json_build_array(sessao_id, assento_id)) from (
        select s.id sessao_id, a.id assento_id from sessao s join assento a on a.sala_id = s.sala_id
        where s.horario > now() + interval '1 day' and not s.cancelada
          and not exists (select 1 from reserva r where r.sessao_id = s.id and r.assento_id = a.id)
        order by md5(a.id || '/' || s.id) limit 12000) l" | sql > "$TRABALHO/lugares.json"
}

entrar_todos() {
    k6 login.js
}

# rodada VARIANTE X RODADA SEGUNDOS ARQUIVO
rodada() {
    arrumar
    local antes_api antes_db antes_v
    antes_api=$(cpu_usec "$POD-api"); antes_db=$(cpu_usec "$POD-db"); antes_v=$(cpu_usec "$POD-valkey")

    X=$2 DURACAO=${4}s k6 carga.js
    
    # Núcleos ocupados em média, contando o intervalo da carga (sem os segundos de abrir o k6).
    local cpu
    cpu=$(python3 -c "s=$4
print(','.join(f'{x/1e6/s:.2f}' for x in [$(cpu_usec "$POD-api")-$antes_api, $(cpu_usec "$POD-db")-$antes_db,
  max(0,$(cpu_usec "$POD-valkey")-$antes_v), $(cat "$TRABALHO/k6.cpu")]))")
    python3 "$AQUI/linhas.py" "$TRABALHO/resumo.json" "$1,$2,$3" "$4,$cpu" >> "$5"
    grep "^$1,$2,$3,todas," "$5" | tail -n 1
}

# Deixa o ambiente pronto para uma variante. "acessos-sem-wal" é a imagem atual com as tabelas do acesso em UNLOGGED:
# o PostgreSQL não espera o disco para gravar o último uso, e as tabelas ficam vazias se o banco cair.
variante() {
    local imagem="localhost/$POD-$1"
    parar_valkey
    local tipo=logged
    case $1 in
        acessos | catalogo-redis) subir_valkey ;;
        acessos-sem-wal) tipo=unlogged imagem=$IMAGEM ;;
    esac
    [ "$1" = atual ] && imagem=$IMAGEM
    subir_api "$imagem"
    echo "delete from spring_session" | sql
    # A ordem importa: uma tabela que fica não pode apontar para uma UNLOGGED.
    if [ $tipo = unlogged ]; then
        printf 'alter table spring_session_attributes set unlogged;\nalter table spring_session set unlogged;\n' | sql
    else
        printf 'alter table spring_session set logged;\nalter table spring_session_attributes set logged;\n' | sql
    fi
    entrar_todos
}
