#!/bin/bash
# Troca o banco pelo de um backup. Uso: restaurar.sh ARQUIVO.dump
# O banco atual não é apagado: vai para um arquivo de backup e continua no servidor com outro nome.
# Atenção: o arquivo é executado no banco como dono, antes da confirmação. Só use um arquivo seu.
set -euo pipefail
umask 077
pasta=$(dirname "$0")
# shellcheck source=/dev/null
. "$pasta/instalacao.conf"
arquivo=${1:?"Uso: restaurar.sh ARQUIVO.dump"}
[ -f "$arquivo" ] && [ -s "$arquivo" ] || { echo "Não há backup em $arquivo" >&2; exit 2; }

sql() { podman exec -i "$DB_CONTAINER" psql -U bilheteria -d "$1" -v ON_ERROR_STOP=1 -q -At; }
resumo() {
    if [ "$(echo "select to_regclass('public.reserva') is not null;" | sql "$1")" = t ]; then
        echo "select count(*) || ' lugares vendidos, o último em ' || coalesce(max(criada_em)::timestamp(0)::text, 'nunca') from reserva;" | sql "$1"
    else
        echo "sem tabela de vendas"
    fi
}

mkdir -p "$PASTA_BACKUP"
exec 8> "$PASTA_BACKUP/.trava-restauracao"
flock -n 8 || { echo "Já há uma restauração em andamento." >&2; exit 1; }

echo "1. Lendo o backup em um banco separado"
# Este nome só é usado por este programa: sobra de uma restauração interrompida.
echo 'set client_min_messages = warning; drop database if exists bilheteria_restaurando;' | sql postgres
echo 'create database bilheteria_restaurando owner bilheteria;' | sql postgres
# Se algo falhar ou a pessoa não confirmar, o banco separado é apagado. O de verdade não foi tocado.
descartar() { echo 'drop database if exists bilheteria_restaurando;' | sql postgres; }
trap descartar EXIT
# A API não pode entrar neste banco antes da troca.
echo 'revoke all on database bilheteria_restaurando from public;' | sql postgres
podman exec -i "$DB_CONTAINER" pg_restore -U bilheteria -d bilheteria_restaurando --exit-on-error --single-transaction < "$arquivo"

echo
echo "2. Confira antes de trocar"
echo "Instalação:  $INSTALACAO (containers $DB_CONTAINER e $API_CONTAINER)"
echo "Arquivo:     $arquivo"
echo "Banco atual: $(resumo bilheteria)"
echo "No backup:   $(resumo bilheteria_restaurando)"
echo "O que foi comprado depois do backup deixa de existir no site."
printf 'Para trocar, escreva o nome da instalação (%s): ' "$INSTALACAO"
read -r resposta || resposta=
if [ "$resposta" != "$INSTALACAO" ]; then
    echo "Nada foi trocado."
    exit 1
fi

# O "8>&-" fecha a trava para o "podman start". Sem isso, o processo que cuida do container a herdaria,
# e a próxima restauração seria recusada enquanto a API estivesse no ar.
ligar_api() { podman start "$API_CONTAINER" >/dev/null 8>&-; }
# Se algo falhar daqui até a troca, a API volta a ligar no banco de sempre.
desistir() {
    echo "Algo falhou e o banco não foi trocado. Ligando a API de novo." >&2
    ligar_api || echo "A API não ligou: rode o playbook." >&2
    descartar
}

echo "3. Parando a API"
trap desistir EXIT
podman stop "$API_CONTAINER" >/dev/null

# Só agora, com ninguém comprando: nenhuma venda fica fora do arquivo.
echo "4. Guardando o banco atual"
saida=$(bash "$pasta/backup.sh" antes-de-restaurar)
copia=${saida#backup feito: }

echo "5. Trocando o banco"
antigo="bilheteria_antes_de_$(date -u +%Y%m%d_%H%M%S)"
# Trocar os nomes e a permissão da API é uma transação só: ou tudo acontece, ou nada.
# As permissões do próprio banco não vão no arquivo; são as mesmas da migração V3.
sql postgres <<SQL
select pg_terminate_backend(pid, 5000) from pg_stat_activity
where datname in ('bilheteria', 'bilheteria_restaurando') and pid <> pg_backend_pid() \g /dev/null
begin;
alter database bilheteria rename to $antigo;
alter database bilheteria_restaurando rename to bilheteria;
grant connect on database bilheteria to bilheteria_api;
revoke connect on database $antigo from bilheteria_api;
commit;
SQL

trap - EXIT
echo "6. Ligando a API e esperando ela responder (pode levar uns 2 minutos)"
ligar_api
for _ in $(seq 60); do
    if podman exec "$API_CONTAINER" curl -fs -m 5 -o /dev/null http://localhost:8080/sessoes; then
        echo "Restaurado. O banco de antes também está neste arquivo:"
        echo "  $copia"
        echo "Para voltar a ele, restaure esse arquivo. A cópia que ficou no servidor ($antigo)"
        echo "não aceita mais a API. Para apagá-la, quando tiver certeza:"
        echo "  podman exec $DB_CONTAINER dropdb -U bilheteria $antigo"
        exit 0
    fi
    sleep 2
done
echo "O banco foi trocado, mas a API não respondeu. Se o backup é de uma versão antiga, rode o playbook." >&2
echo "O banco de antes está em $copia." >&2
exit 1
