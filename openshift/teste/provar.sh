#!/usr/bin/env bash
# Provas da etapa 11 no cluster que o montar.sh criou. Quebra de propósito e confere o resultado.
# Uso: bash openshift/teste/provar.sh        (todas, em ordem; uns 20 minutos)
#      bash openshift/teste/provar.sh venda  (uma parte só)
set -uo pipefail
aqui=$(cd "$(dirname "$0")" && pwd)
raiz=$(cd "$aqui/../.." && pwd)
source "$aqui/comum.sh"
url=https://$endereco:18581
tmp=$(mktemp -d)
trap 'kill $(jobs -p) 2>/dev/null; rm -rf "${tmp:?}"' EXIT
falhas=0
v1=localhost/tmpclaude-e11-api:v1
# Nome novo a cada rodada: com o mesmo nome, o Deployment não veria diferença.
rodada=$(date +%s)

conferir() { # conferir "o que se esperava" valor esperado
    if [ "$2" = "$3" ]; then echo "  ok      $1: $2"; else echo "  FALHOU  $1: veio '$2', esperado '$3'"; falhas=$((falhas + 1)); fi
}
curl_() { curl -sk -m 30 --resolve "$endereco:18581:127.0.0.1" --resolve "$endereco:18580:127.0.0.1" "$@"; }
# Um "navegador" é um arquivo de cookies.
nav() { local j=$1; shift; curl_ -b "$j" -c "$j" -H "X-XSRF-TOKEN: $(grep XSRF-TOKEN "$j" 2>/dev/null | cut -f7)" "$@"; }
codigo() { nav "$@" -o /dev/null -w '%{http_code}'; }
entrar() { # entrar arquivo email: cria a conta se preciso e entra
    nav "$1" "$url/conta" >/dev/null
    nav "$1" -o /dev/null -H 'Content-Type: application/json' \
        -d "{\"email\":\"$2\",\"nome\":\"Ana\",\"senha\":\"uma senha de teste\"}" "$url/conta"
    nav "$1" -o /dev/null --data-urlencode "email=$2" --data-urlencode 'senha=uma senha de teste' "$url/conta/entrar"
    nav "$1" -o /dev/null "$url/conta"
}
lugar_livre() { # escreve "sessao assento"
    local sessao
    sessao=$(curl_ "$url/sessoes" | python3 -c 'import json,sys; print(json.load(sys.stdin)[-1]["id"])')
    echo "$sessao $(curl_ "$url/sessoes/$sessao/assentos" | python3 -c 'import json,sys; print(next(a["id"] for a in json.load(sys.stdin) if not a["ocupado"]))')"
}
# Só lê os cookies, sem gravar: várias compras ao mesmo tempo estragariam o arquivo umas das outras (daria 403).
comprar() { curl_ -b "$1" -H "X-XSRF-TOKEN: $(grep XSRF-TOKEN "$1" | cut -f7)" -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' -d "{\"sessaoId\":$2,\"assentoIds\":[$3],\"nomeCliente\":\"Ana\"}" "$url/reservas"; }
sql() { oc exec statefulset/bilheteria-db -- psql -U bilheteria -At -c "$1"; }
pronta() { oc rollout status statefulset/bilheteria-db --timeout=3m >/dev/null && oc rollout status deployment/bilheteria-api --timeout=5m >/dev/null; }
carregar() { podman save -o "$base/imagem.tar" "$1" 2>/dev/null && kind load image-archive --name "$cluster" "$base/imagem.tar" >/dev/null 2>&1; rm -f "$base/imagem.tar"; }
precisa_v1() {
    podman image exists "$v1" && return 0
    echo "  FALHOU  a imagem $v1 não está no Podman: rode 'podman build -t $v1 .' na pasta do projeto"
    falhas=$((falhas + 1))
    return 1
}
# Um pedido atrás do outro, enquanto outra coisa acontece.
vigiar() { while true; do curl_ -m 5 -o /dev/null -w '%{http_code}\n' "$url/sessoes" >>"$1"; sleep 0.1; done; }

compra() {
    echo "== Compra pela Route, com HTTPS"
    conferir "http é mandado para https" "$(curl_ -o /dev/null -w '%{http_code}' "http://$endereco:18580/")" 302
    conferir "saúde" "$(curl_ -o /dev/null -w '%{http_code}' "$url/actuator/health")" 200
    conferir "cookies só por https" "$(curl_ -D - -o /dev/null "$url/conta" | grep -ci 'set-cookie.*secure')" 1
    entrar "$tmp/ana" "ana-$RANDOM$RANDOM@exemplo.com"
    read -r sessao assento <<<"$(lugar_livre)"
    conferir "compra" "$(comprar "$tmp/ana" "$sessao" "$assento")" 201
    conferir "ingressos dela" "$(nav "$tmp/ana" "$url/reservas" | python3 -c 'import json,sys; print(len(json.load(sys.stdin)))')" 1
}

seguranca() {
    echo "== Usuário sorteado, sem privilégio"
    for peca in deploy/bilheteria-api statefulset/bilheteria-db; do
        conferir "$peca roda como" "$(oc exec "$peca" -- id -u):$(oc exec "$peca" -- id -g)" 54321:0
        conferir "$peca não escreve na raiz" "$(oc exec "$peca" -- sh -c 'touch /var/tmp/x 2>/dev/null && echo escreveu || echo recusado')" recusado
        conferir "$peca sem token do cluster" "$(oc exec "$peca" -- sh -c 'test -e /var/run/secrets/kubernetes.io && echo tem || echo nada')" nada
    done
    saida=$(oc run tmpclaude-e11-privilegiado --image="$v1" --dry-run=server --privileged 2>&1)
    conferir "pod privilegiado é recusado" "$(grep -c 'violates PodSecurity' <<<"$saida")" 1
}

repetir() {
    echo "== Publicar de novo a mesma versão"
    retrato() {
        oc get secret/bilheteria-banco-dono secret/bilheteria-banco-api service/bilheteria-db statefulset/bilheteria-db \
            deploy/bilheteria-api route/bilheteria networkpolicy/bilheteria-api networkpolicy/bilheteria-banco \
            -o custom-columns=N:.metadata.name,G:.metadata.generation,U:.metadata.uid --no-headers
        oc get secret -o custom-columns=R:.metadata.resourceVersion --no-headers
        oc get pods -l 'app.kubernetes.io/component in (api,banco)' -o custom-columns=N:.metadata.name --no-headers
    }
    antes=$(retrato)
    atual=$(oc get deploy bilheteria-api -o jsonpath='{.spec.template.spec.containers[0].image}')
    bash "$raiz/openshift/publicar.sh" "$atual" >"$tmp/pub" 2>&1
    conferir "publicar.sh" $? 0
    conferir "segredos, versões e pods" "$([ "$(retrato)" = "$antes" ] && echo iguais || echo mudaram)" iguais
    conferir "senhas não foram trocadas" "$(grep -c 'senha alterada' "$tmp/pub")" 0
}

atualizar() {
    echo "== Atualização com pedidos chegando"
    precisa_v1 || return
    printf 'FROM %s\nLABEL versao=%s\n' "$v1" "$(date +%s)" | podman build -q -t "localhost/tmpclaude-e11-api:v2-$rodada" -f - "$tmp" >/dev/null
    carregar "localhost/tmpclaude-e11-api:v2-$rodada"
    vigiar "$tmp/codigos" &
    local vigia=$! inicio=$SECONDS
    bash "$raiz/openshift/publicar.sh" "localhost/tmpclaude-e11-api:v2-$rodada" >"$tmp/pub" 2>&1
    conferir "publicar.sh" $? 0
    sleep 10
    kill $vigia; wait $vigia 2>/dev/null
    conferir "a imagem no ar é a nova" "$(oc get deploy bilheteria-api -o jsonpath='{.spec.template.spec.containers[0].image}')" "localhost/tmpclaude-e11-api:v2-$rodada"
    echo "          ($((SECONDS - inicio)) s, $(wc -l <"$tmp/codigos") pedidos)"
    conferir "pedidos com erro na troca" "$(grep -vc '^200$' "$tmp/codigos")" 0
}

quebrada() {
    echo "== Versão que não fica pronta, e migração que falha"
    precisa_v1 || return
    antes=$(oc get deploy bilheteria-api -o jsonpath='{.spec.template.spec.containers[0].image}')
    # Sobe, mas em outra porta: nunca fica pronta. A migração dela funciona.
    printf 'FROM %s\nENTRYPOINT ["java","-jar","/deployments/app.jar","--server.port=9999"]\n' "$v1" |
        podman build -q -t "localhost/tmpclaude-e11-api:porta-$rodada" -f - "$tmp" >/dev/null
    carregar "localhost/tmpclaude-e11-api:porta-$rodada"
    vigiar "$tmp/porta" &
    local vigia=$! inicio=$SECONDS
    bash "$raiz/openshift/publicar.sh" "localhost/tmpclaude-e11-api:porta-$rodada" >"$tmp/pub" 2>&1
    conferir "publicar.sh termina em erro" $? 1
    kill $vigia; wait $vigia 2>/dev/null
    echo "          ($((SECONDS - inicio)) s, $(wc -l <"$tmp/porta") pedidos)"
    conferir "pedidos com erro" "$(grep -vc '^200$' "$tmp/porta")" 0
    conferir "diz que voltou e está pronta" "$(grep -c 'e ela está pronta' "$tmp/pub")" 1
    pronta
    conferir "voltou à imagem anterior" "$(oc get deploy bilheteria-api -o jsonpath='{.spec.template.spec.containers[0].image}')" "$antes"

    echo "   publicação de uma quebrada interrompida, e outra quebrada depois:"
    sed "s|IMAGEM_DA_BILHETERIA|localhost/tmpclaude-e11-api:porta-$rodada|" "$raiz/openshift/api.yaml" | oc apply -f - >/dev/null
    printf 'FROM localhost/tmpclaude-e11-api:porta-%s\nLABEL outra=sim\n' "$rodada" |
        podman build -q -t "localhost/tmpclaude-e11-api:outra-$rodada" -f - "$tmp" >/dev/null
    carregar "localhost/tmpclaude-e11-api:outra-$rodada"
    bash "$raiz/openshift/publicar.sh" "localhost/tmpclaude-e11-api:outra-$rodada" >"$tmp/pub" 2>&1
    conferir "publicar.sh termina em erro" $? 1
    conferir "não volta para a quebrada, e diz" "$(grep -c 'nada foi desfeito' "$tmp/pub")" 1
    conferir "a boa continua atendendo" "$(curl_ -o /dev/null -w '%{http_code}' "$url/sessoes")" 200
    sed "s|IMAGEM_DA_BILHETERIA|$antes|" "$raiz/openshift/api.yaml" | oc apply -f - >/dev/null
    pronta

    echo "   IMAGEM com caracteres estranhos:"
    for ruim in 'x|e id' $'x\n  y: z' 'x&y'; do
        bash "$raiz/openshift/publicar.sh" "$ruim" >"$tmp/pub" 2>&1
        conferir "recusada antes de tudo" "$? $(grep -c 'IMAGEM inválida' "$tmp/pub")" "1 1"
    done

    # Uma migração a mais, com SQL errado. A API não roda o Flyway, então só o Job a vê.
    mkdir -p "$tmp/m"
    echo 'alter table tabela_que_nao_existe add coluna int;' >"$tmp/m/V999__quebrada.sql"
    printf 'FROM %s\nCOPY --chmod=644 V999__quebrada.sql /deployments/m/\nENTRYPOINT ["java","-jar","/deployments/app.jar","--spring.flyway.locations=classpath:db/migration,filesystem:/deployments/m"]\n' "$v1" |
        podman build -q -t "localhost/tmpclaude-e11-api:migracao-$rodada" -f - "$tmp/m" >/dev/null
    carregar "localhost/tmpclaude-e11-api:migracao-$rodada"
    geracao=$(oc get deploy bilheteria-api -o jsonpath='{.metadata.generation}')
    bash "$raiz/openshift/publicar.sh" "localhost/tmpclaude-e11-api:migracao-$rodada" >"$tmp/pub" 2>&1
    conferir "publicar.sh termina em erro" $? 1
    conferir "diz que a migração falhou" "$(grep -c 'A migração falhou' "$tmp/pub")" 1
    conferir "o Deployment nem foi tocado" "$(oc get deploy bilheteria-api -o jsonpath='{.metadata.generation}')" "$geracao"
    conferir "site no ar" "$(curl_ -o /dev/null -w '%{http_code}' "$url/sessoes")" 200
}

venda() {
    echo "== Duas cópias da API: 100 compras do mesmo lugar"
    oc scale deploy/bilheteria-api --replicas=2 >/dev/null
    pronta
    for i in $(seq 10); do entrar "$tmp/p$i" "p$i-$RANDOM$RANDOM@exemplo.com"; done
    read -r sessao assento <<<"$(lugar_livre)"
    : >"$tmp/vendas"
    # 50 de cada vez: o roteador recusa a partir de 60 pedidos ao mesmo tempo do mesmo endereço (rota.yaml).
    for n in $(seq 100); do
        { r=$(comprar "$tmp/p$((n % 10 + 1))" "$sessao" "$assento"); echo "$r" >>"$tmp/vendas"; } &
        if [ $((n % 50)) = 0 ]; then wait; fi
    done
    sleep 1
    echo "          (respostas: $(sort "$tmp/vendas" | uniq -c | tr '\n' ' '))"
    conferir "compras aceitas" "$(grep -c '^201$' "$tmp/vendas")" 1
    conferir "recusadas com 409" "$(grep -c '^409$' "$tmp/vendas")" 99
    conferir "linhas no banco" "$(sql "select count(*) from reserva where sessao_id=$sessao and assento_id=$assento and cancelada_em is null")" 1

    echo "== O acesso vale em qualquer cópia"
    : >"$tmp/acessos"
    for pod in $(oc get pod -l app.kubernetes.io/component=api -o name); do
        cookie=$(grep -P '\tSESSION\t' "$tmp/p1" | cut -f7)
        oc exec "$pod" -- curl -s -o /dev/null -w '%{http_code}\n' --header "Cookie: SESSION=$cookie" http://localhost:8080/reservas >>"$tmp/acessos"
    done
    conferir "as duas cópias reconhecem" "$(tr '\n' ' ' <"$tmp/acessos")" "200 200 "
    oc scale deploy/bilheteria-api --replicas=1 >/dev/null
    pronta
}

banco() {
    echo "== O pod do banco é apagado"
    antes=$(sql 'select count(*) from reserva')
    reinicios=$(oc get pod -l app.kubernetes.io/component=api -o jsonpath='{.items[0].status.containerStatuses[0].restartCount}')
    local inicio=$SECONDS
    oc delete pod bilheteria-db-0 --wait=true >/dev/null
    pronta
    for _ in $(seq 60); do [ "$(curl_ -o /dev/null -w '%{http_code}' "$url/sessoes")" = 200 ] && break; sleep 2; done
    conferir "site de volta" "$(curl_ -o /dev/null -w '%{http_code}' "$url/sessoes")" 200
    echo "          ($((SECONDS - inicio)) s)"
    conferir "as vendas continuam" "$(sql 'select count(*) from reserva')" "$antes"
    conferir "a API não precisou reiniciar" "$(oc get pod -l app.kubernetes.io/component=api -o jsonpath='{.items[0].status.containerStatuses[0].restartCount}')" "$reinicios"

    echo "== Desligado (como faz o Sandbox), apagado com 'oc delete -k' e publicado de novo"
    oc scale deploy/bilheteria-api statefulset/bilheteria-db --replicas=0 >/dev/null
    bash "$raiz/openshift/publicar.sh" "$v1" >"$tmp/pub" 2>&1
    conferir "publicar.sh acorda o que estava em 0" $? 0
    oc delete -k "$raiz/openshift" >/dev/null
    conferir "o volume fica" "$(oc get pvc dados-bilheteria-db-0 -o jsonpath='{.status.phase}')" Bound
    oc apply -k "$raiz/openshift" >/dev/null
    oc patch route bilheteria --type merge -p "{\"spec\":{\"host\":\"$endereco\"}}" >/dev/null
    bash "$raiz/openshift/publicar.sh" "$v1" >"$tmp/pub" 2>&1
    conferir "publicar.sh" $? 0
    sleep 8
    conferir "as vendas continuam" "$(sql 'select count(*) from reserva')" "$antes"

    echo "== Cópia do banco em uma linha"
    oc exec statefulset/bilheteria-db -- pg_dump -U bilheteria -Fc --exclude-table-data='spring_session*' bilheteria >"$tmp/copia.dump"
    conferir "a cópia tem as vendas" "$(oc exec -i statefulset/bilheteria-db -- pg_restore -a -f - <"$tmp/copia.dump" | grep -c '^COPY public.reserva ')" 1
}

# 30 cadastros, cada um dizendo vir de um endereço diferente. O limite é 20 por hora e por endereço.
forjar() {
    : >"$tmp/forja"
    nav "$tmp/f" "$url/conta" >/dev/null
    for n in $(seq 30); do
        codigo "$tmp/f" -H "X-Forwarded-For: 203.0.113.$n" -H "Forwarded: for=203.0.113.$n" \
            -H 'Content-Type: application/json' -d '{}' "$url/conta" >>"$tmp/forja"
        echo >>"$tmp/forja"
    done
    grep -c '^429$' "$tmp/forja"
}
endereco_forjado() {
    echo "== X-Forwarded-For forjado"
    zerar() { oc rollout restart deploy/bilheteria-api >/dev/null; pronta; sleep 8; }
    zerar
    conferir "com a anotação da Route, recusados de 30" "$(forjar)" 10
    echo "   sem a anotação (de propósito):"
    oc annotate route bilheteria haproxy.router.openshift.io/set-forwarded-headers- >/dev/null
    zerar
    conferir "sem ela, o forjado engana: recusados de 30" "$(forjar)" 0
    oc apply -k "$raiz/openshift" >/dev/null
    sleep 8
}

# 230 logins que mandam o corpo bem devagar, de um endereço só. Cada um prende uma linha de atendimento da API.
atacar() {
    exec timeout 45 python3 - "$endereco" <<'PY'
import socket, ssl, sys, time
host = sys.argv[1]
tls = ssl._create_unverified_context()
abertas = []
for _ in range(230):
    try:
        s = tls.wrap_socket(socket.create_connection(("127.0.0.1", 18581), 5), server_hostname=host)
        s.sendall(f"POST /conta/entrar HTTP/1.1\r\nHost: {host}\r\nContent-Type: application/x-www-form-urlencoded\r\nContent-Length: 5000\r\n\r\ne".encode())
        abertas.append(s)
    except OSError:
        pass
while True:
    time.sleep(5)
    for s in abertas:
        try:
            s.sendall(b"a")
        except OSError:
            pass
PY
}
# Outro endereço: o pedido sai de dentro do nó do cluster, e não desta máquina.
outro_endereco() { podman exec "$cluster-control-plane" curl -sk -m 10 -o /dev/null -w '%{http_code}' --resolve "$endereco:443:127.0.0.1" "https://$endereco/sessoes"; }
durante_o_ataque() {
    atacar & local ataque=$!
    sleep 20
    outro_endereco
    kill $ataque
    wait $ataque 2>/dev/null
}
lentas() {
    echo "== Conexões lentas de um endereço só"
    sleep 6
    conferir "com o limite, outro endereço usa o site" "$(durante_o_ataque)" 200
    echo "   sem o limite (de propósito):"
    oc annotate route bilheteria haproxy.router.openshift.io/rate-limit-connections- >/dev/null
    sleep 8
    conferir "sem ele, o site cai para os outros" "$(durante_o_ataque)" 503
    oc apply -k "$raiz/openshift" >/dev/null
    pronta
    sleep 8
}

prontidao() {
    echo "== A API só recebe visitantes quando o banco responde"
    conferir "readinessProbe e minReadySeconds" "$(oc get deploy bilheteria-api -o jsonpath='{.spec.template.spec.containers[0].readinessProbe.httpGet.path} {.spec.minReadySeconds}')" "/actuator/health 30"
    reinicios=$(oc get pod -l app.kubernetes.io/component=api -o jsonpath='{.items[0].status.containerStatuses[0].restartCount}')
    oc scale statefulset/bilheteria-db --replicas=0 >/dev/null
    oc wait --for=condition=Available=false deploy/bilheteria-api --timeout=90s >/dev/null
    conferir "sem banco, o pod sai do ar" $? 0
    conferir "sem reiniciar" "$(oc get pod -l app.kubernetes.io/component=api -o jsonpath='{.items[0].status.containerStatuses[0].restartCount}')" "$reinicios"
    oc scale statefulset/bilheteria-db --replicas=1 >/dev/null
    pronta
}

rede() {
    echo "== Quem alcança o banco e a API"
    oc create namespace tmpclaude-e11-fora >/dev/null 2>&1
    sonda() { # sonda projeto nome destino porta
        oc -n "$1" run "$2" --image=docker.io/library/postgres:18 --restart=Never --overrides='{"spec":{"securityContext":{"runAsNonRoot":true,"runAsUser":54321,"seccompProfile":{"type":"RuntimeDefault"}},"containers":[{"name":"'"$2"'","image":"docker.io/library/postgres:18","command":["sh","-c","sleep 5; timeout 8 bash -c \"</dev/tcp/'"$3"'/'"$4"'\" && echo conectou || echo barrado"],"securityContext":{"allowPrivilegeEscalation":false,"capabilities":{"drop":["ALL"]}}}]}}' >/dev/null
        oc -n "$1" wait --for=jsonpath='{.status.phase}'=Succeeded pod/"$2" --timeout=90s >/dev/null
        oc -n "$1" logs "$2" | tail -1
        oc -n "$1" delete pod "$2" >/dev/null
    }
    for alvo in "bilheteria-db 5432" "bilheteria-api 8080"; do
        read -r servico porta <<<"$alvo"
        conferir "outro projeto -> $servico" "$(sonda tmpclaude-e11-fora tmpclaude-e11-s1 "$servico.$projeto.svc" "$porta")" barrado
        conferir "pod qualquer do projeto -> $servico" "$(sonda "$projeto" tmpclaude-e11-s2 "$servico" "$porta")" barrado
    done
    echo "   com a regra que o Developer Sandbox acrescenta (libera tudo dentro do projeto):"
    printf 'apiVersion: networking.k8s.io/v1\nkind: NetworkPolicy\nmetadata: {name: allow-same-namespace}\nspec:\n  podSelector: {}\n  ingress:\n    - from: [{podSelector: {}}]\n' | oc apply -f - >/dev/null
    conferir "pod qualquer do projeto -> bilheteria-db" "$(sonda "$projeto" tmpclaude-e11-s3 bilheteria-db 5432)" conectou
    conferir "outro projeto -> bilheteria-db" "$(sonda tmpclaude-e11-fora tmpclaude-e11-s4 "bilheteria-db.$projeto.svc" 5432)" barrado
    oc delete networkpolicy allow-same-namespace >/dev/null
    oc delete namespace tmpclaude-e11-fora --wait=false >/dev/null
}

if [ $# -eq 0 ]; then set -- compra seguranca repetir atualizar quebrada venda banco prontidao endereco_forjado lentas rede; fi
for parte in "$@"; do "$parte"; done
echo "Falhas: $falhas"
[ "$falhas" -eq 0 ]
