#!/usr/bin/env bash
# Confere a imagem pronta em um banco vazio e descartável, como na primeira implantação:
# a API se recusa a subir antes da migração, a migração termina bem, só então a API responde,
# quem entrou continua conectado quando ela é trocada, e o que um administrador muda sobrevive à próxima migração.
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

echo "Tudo certo."
