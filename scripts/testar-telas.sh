#!/usr/bin/env bash
# Testa as telas da imagem pronta, com um navegador de verdade, em um banco vazio e descartável.
# Uso: bash scripts/testar-telas.sh IMAGEM [opções do "playwright test"]
# Só precisa do Podman: o navegador e o Node vêm do container oficial do Playwright. Não publica portas e apaga
# os containers no fim. Se um teste falhar, o que ele viu fica em e2e/resultados: abra o trace.zip em https://trace.playwright.dev
# (o arquivo é lido pelo próprio navegador, sem instalar nada).
set -euo pipefail
imagem=$1
shift
pod=${POD:-teste-das-telas}
raiz=$(cd "$(dirname "$0")/.." && pwd)
# A imagem do navegador, fixada pelo digest da lista multi-arquitetura. Ao trocar a versão do pacote em
# e2e/package.json, troque as duas linhas juntas.
versao_da_imagem=1.66.1
digest=sha256:6e51ecafc37cbc4a35e851b5610767561f89e7f0de7d2e91032b74a24f854199
versao=$(sed -nE 's|.*"@playwright/test": "([^"]+)".*|\1|p' "$raiz/e2e/package.json")
sorteada() { head -c 18 /dev/urandom | od -An -tx1 | tr -d ' \n'; }
senha_dono=$(sorteada)
senha_api=$(sorteada)
admin_email=admin@exemplo.com
admin_senha=$(sorteada)

falhar() {
    echo "FALHOU: $1" >&2
    exit 1
}

[ "$versao" = "$versao_da_imagem" ] ||
    falhar "e2e/package.json pede o Playwright $versao, mas a imagem fixada no script é a $versao_da_imagem: atualize versao_da_imagem e digest"

# Espera até 60 s o comando dar certo.
esperar() {
    for _ in $(seq 60); do
        "$@" >/dev/null 2>&1 && return
        sleep 1
    done
    return 1
}

# Os testes fazem, em um minuto e do mesmo endereço, mais pedidos que um visitante de verdade.
# O limite de tentativas de login por e-mail continua o real: um dos testes passa dele.
subir_api() { # nome, porta, outras opções da aplicação
    local nome=$1 porta=$2
    shift 2
    podman run --detach --pod "$pod" --name "$pod-$nome" --env DB_API_SENHA="$senha_api" "$imagem" \
        --server.port="$porta" \
        --bilheteria.limite.login-por-ip.maximo=10000 \
        --bilheteria.limite.criar-conta.maximo=10000 \
        --bilheteria.limite.envios.maximo=10000 \
        --bilheteria.limite.leituras.maximo=100000 \
        "$@" >/dev/null
    esperar podman exec "$pod-$nome" curl -fs "http://localhost:$porta/actuator/health" || {
        podman logs "$pod-$nome" | tail -30
        falhar "a API da porta $porta não respondeu"
    }
}

mkdir -p "$raiz/e2e/resultados"
podman pod create --name "$pod" >/dev/null
trap 'podman pod rm --force --time 0 "$pod" >/dev/null' EXIT

podman run --detach --pod "$pod" --name "$pod-db" --tmpfs /var/lib/postgresql \
    --env POSTGRES_USER=bilheteria --env POSTGRES_PASSWORD="$senha_dono" \
    --env POSTGRES_INITDB_ARGS=--auth-host=scram-sha-256 docker.io/library/postgres:18 >/dev/null
esperar podman exec "$pod-db" pg_isready -h 127.0.0.1 -U bilheteria || falhar "o banco não iniciou"
podman run --rm --pod "$pod" --env DB_SENHA="$senha_dono" --env SPRING_PROFILES_ACTIVE=migracao "$imagem" >/dev/null ||
    falhar "a migração saiu com o código $?"
podman exec "$pod-db" psql -q -U bilheteria -c "alter role bilheteria_api login password '$senha_api'"
subir_api api 8080
# A segunda é igual, mas com a reserva temporária de 5 segundos, para o teste de prazo vencido não esperar 10 minutos.
subir_api api-prazo-curto 8081 --bilheteria.reserva-temporaria.prazo=5s

# A conta de administrador nasce como na vida real: criada pelo site e promovida pelo dono do banco.
podman exec "$pod-api" bash -c '
    curl -fs -c /tmp/c -b /tmp/c -o /dev/null http://localhost:8080/conta &&
    curl -fs -c /tmp/c -b /tmp/c -o /dev/null --header "X-XSRF-TOKEN: $(grep -P "\tXSRF-TOKEN\t" /tmp/c | cut -f 7)" \
        --json "{\"email\": \"$1\", \"nome\": \"Administrador\", \"senha\": \"$2\"}" http://localhost:8080/conta
' -- "$admin_email" "$admin_senha" || falhar "não deu para criar a conta do administrador"
podman exec "$pod-db" psql -q -U bilheteria -c "update usuario set papel = 'administrador'"

# Os arquivos são copiados para dentro do container: o npm ci não deixa nada na pasta do projeto.
podman run --rm --pod "$pod" --name "$pod-navegador" \
    --volume "$raiz/e2e:/origem:ro,z" --volume "$raiz/e2e/resultados:/resultados:z" \
    --env ADMIN_EMAIL="$admin_email" --env ADMIN_SENHA="$admin_senha" --env RESULTADOS=/resultados/traces \
    "mcr.microsoft.com/playwright:v$versao-noble@$digest" bash -c '
        mkdir /telas && cd /origem && cp -r package.json package-lock.json playwright.config.ts apoio.ts testes /telas &&
        cd /telas && npm ci --ignore-scripts --no-audit --no-fund && npx playwright test "$@"
    ' -- "$@"
