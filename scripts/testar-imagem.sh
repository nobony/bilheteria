#!/usr/bin/env bash
# Confere a imagem pronta em um banco vazio e descartável, como na primeira implantação:
# a API se recusa a subir antes da migração, a migração termina bem, só então a API responde,
# quem entrou continua conectado quando ela é trocada, o que um administrador muda sobrevive à próxima migração,
# e um backup restaurado traz o banco de volta.
# Uso: bash scripts/testar-imagem.sh IMAGEM. Não publica portas e apaga tudo no fim.
set -euo pipefail
imagem=$1
pod=${POD:-teste-da-imagem}
api=http://localhost:8080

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

subir_api() {
    podman run --replace --detach --pod "$pod" --name "$pod-api" --env DB_API_SENHA=api-descartavel "$imagem" >/dev/null
    esperar podman exec "$pod-api" curl -fs http://localhost:8080/actuator/health || falhar "a API não respondeu"
}

# Faz um pedido de dentro do container da API, guardando os cookies como um navegador.
pedir() {
    podman exec "$pod-api" curl -fs --cookie /tmp/cookies --cookie-jar /tmp/cookies "$@"
}

# Mostra o valor de um cookie guardado. No arquivo do curl, o nome é a 6ª coluna e o valor, a 7ª.
cookie() {
    podman exec "$pod-api" cat /tmp/cookies | grep -P "\t$1\t" | cut -f 7
}

# Recebe antes o XSRF-TOKEN, que muda a cada login.
entrar() {
    pedir $api/conta && pedir --header "X-XSRF-TOKEN: $(cookie XSRF-TOKEN)" \
        --data 'email=ana@exemplo.com&senha=senha-descartavel' $api/conta/entrar && pedir $api/conta >/dev/null
}

podman pod create --name "$pod" >/dev/null
trabalho=$(mktemp -d)
trap 'podman pod rm --force --time 0 "$pod" >/dev/null; rm -rf "${trabalho:?}"' EXIT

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
subir_api
sessoes=$(podman exec "$pod-api" curl -fs http://localhost:8080/sessoes)
[[ $sessoes == *'"id"'* ]] || falhar "a API não listou as sessões"

echo "4. A página inicial e os arquivos que ela pede abrem sem login"
pagina=$(podman exec "$pod-api" curl -fs http://localhost:8080/)
arquivos=$(grep -oE '/assets/[^"]+\.(js|css)' <<<"$pagina") || falhar "a página não cita nenhum .js ou .css"
[[ $arquivos == *.js* && $arquivos == *.css* ]] || falhar "falta o .js ou o .css na página"
for arquivo in $arquivos; do
    podman exec "$pod-api" curl -fs -o /dev/null "http://localhost:8080$arquivo" || falhar "$arquivo não abriu"
done

echo "5. Quem entrou continua conectado depois de trocar a API"
pedir $api/conta || falhar "a API não disse quem está conectado"
pedir --header "X-XSRF-TOKEN: $(cookie XSRF-TOKEN)" --json \
    '{"email": "ana@exemplo.com", "nome": "Ana", "senha": "senha-descartavel"}' $api/conta >/dev/null ||
    falhar "não deu para criar a conta"
entrar || falhar "não deu para entrar"
acesso=$(cookie SESSION)
subir_api
conta=$(podman exec "$pod-api" curl -fs --header "Cookie: SESSION=$acesso" $api/conta)
[[ $conta == *'"ana@exemplo.com"'* ]] || falhar "o acesso se perdeu na troca da API"

echo "6. O administrador tira um evento de cartaz, e rodar a migração de novo não o traz de volta"
entrar || falhar "não deu para entrar de novo" # os cookies estavam no container que foi trocado
[ "$(pedir --output /dev/null --write-out '%{http_code}' $api/admin/eventos)" = 403 ] ||
    falhar "um cliente entrou na administração"
podman exec "$pod-db" psql -q -U bilheteria -c "update usuario set papel = 'administrador'"
pedir --request PUT --header "X-XSRF-TOKEN: $(cookie XSRF-TOKEN)" --json '{"versao": 1, "publicado": false}' \
    $api/admin/eventos/1/publicado || falhar "o administrador não conseguiu tirar o evento de cartaz"
podman run --rm --pod "$pod" --env DB_SENHA=dono-descartavel \
    --env SPRING_PROFILES_ACTIVE=migracao,demo "$imagem" >/dev/null || falhar "a segunda migração saiu com o código $?"
eventos=$(pedir $api/eventos)
[[ $eventos == *'"id":2,'* && $eventos != *'"id":1,'* ]] || falhar "o evento voltou ao cartaz"

echo "7. O backup restaurado traz o banco de volta, com as mesmas permissões"
cp "$(dirname "$0")"/../ansible/roles/bilheteria/files/{backup,restaurar}.sh "$trabalho"
printf 'INSTALACAO=%s\nDB_CONTAINER=%s-db\nAPI_CONTAINER=%s-api\nPASTA_BACKUP=%s/copias\nMANTER=7\n' \
    "$pod" "$pod" "$pod" "$trabalho" >"$trabalho/instalacao.conf"
banco() { podman exec "$pod-db" psql -U bilheteria -d bilheteria -At -c "$1"; }
permissoes="select string_agg(table_name || '.' || column_name || ':' || privilege_type, ',' order by table_name, column_name, privilege_type) from information_schema.role_column_grants where grantee = 'bilheteria_api'"
antes=$(banco "$permissoes")
# Há quem esteja conectado (passos 5 e 6): assim dá para ver que os acessos não vão no backup.
[ "$(banco "select count(*) > 0 from spring_session")" = t ] || falhar "não há acesso para o teste do backup"
bash "$trabalho/backup.sh" >/dev/null || falhar "o backup não saiu"
banco "update evento set nome = 'mudado depois do backup'" >/dev/null
copia=$(ls "$trabalho"/copias/*-diario.dump)
conteudo=$(podman exec -i "$pod-db" pg_restore -a -f - <"$copia")
grep -q '^COPY public.reserva ' <<<"$conteudo" || falhar "o backup não tem as vendas"
if grep -q '^COPY public.spring_session' <<<"$conteudo"; then falhar "o backup levou quem estava conectado"; fi
guardados() { find "$trabalho/copias" -name "*-$1.dump" | wc -l; }
if echo errado | bash "$trabalho/restaurar.sh" "$copia" >/dev/null 2>&1; then
    falhar "a restauração trocou o banco sem a confirmação"
fi
[ "$(guardados antes-de-restaurar)" = 0 ] || falhar "a restauração não confirmada deixou um backup"
# Duas seguidas: a primeira não pode deixar a trava presa.
for vez in 1 2; do
    echo "$pod" | bash "$trabalho/restaurar.sh" "$copia" >/dev/null || falhar "a restauração $vez falhou"
done
[ "$(guardados antes-de-restaurar)" = 2 ] || falhar "cada restauração deveria guardar o banco atual antes"
[ "$(banco "select count(*) from evento where nome = 'mudado depois do backup'")" = 0 ] || falhar "o banco não voltou"
[ "$(banco "$permissoes")" = "$antes" ] || falhar "as permissões do papel da API mudaram"
[ "$(banco "select has_database_privilege('bilheteria_api', 'bilheteria', 'connect'), has_database_privilege('bilheteria_api', 'bilheteria', 'temp')")" = 't|f' ] ||
    falhar "as permissões do banco mudaram"
[ "$(banco "select count(*) from pg_database where datname like 'bilheteria_antes_de_%' and has_database_privilege('bilheteria_api', oid, 'connect')")" = 0 ] ||
    falhar "a API ainda entra em um banco antigo"

echo "8. Um backup cortado não ganha o nome final, e só os mais velhos saem"
# Um "podman" de mentira corta a saída do pg_dump sem avisar.
mkdir "$trabalho/cortar"
cat >"$trabalho/cortar/podman" <<FIM
#!/bin/sh
case " \$* " in *" pg_dump "*) "$(command -v podman)" "\$@" | head -c 3000 ;; *) exec "$(command -v podman)" "\$@" ;; esac
FIM
chmod +x "$trabalho/cortar/podman"
for dia in 01 02 03 04 05 06 07 08 09; do
    touch "$trabalho/copias/$pod-200001${dia}T000000.000Z-diario.dump"
done
touch "$trabalho/copias/meu-backup.dump" "$trabalho/copias/$pod-20000101T000000.000Z-diario.dump.parcial"
antes=$(ls "$trabalho/copias"/*.dump)
if PATH="$trabalho/cortar:$PATH" bash "$trabalho/backup.sh" >/dev/null 2>&1; then falhar "um backup cortado passou"; fi
[ "$(ls "$trabalho/copias"/*.dump)" = "$antes" ] || falhar "um backup cortado mexeu nos arquivos"
[ -z "$(find "$trabalho/copias" -name '*.parcial')" ] || falhar "sobrou um arquivo .parcial"
# São 2 verdadeiros e 9 de mentira: ficam 7, os 2 e os 5 mais novos de mentira.
bash "$trabalho/backup.sh" >/dev/null || falhar "o segundo backup não saiu"
[ "$(guardados diario)" = 7 ] || falhar "deveriam ficar 7 backups diários"
[ -f "$trabalho/copias/$pod-20000105T000000.000Z-diario.dump" ] &&
    [ ! -f "$trabalho/copias/$pod-20000104T000000.000Z-diario.dump" ] || falhar "não foram os mais velhos que saíram"
[ -f "$trabalho/copias/meu-backup.dump" ] || falhar "um arquivo de outra pessoa foi apagado"

echo "Tudo certo."
