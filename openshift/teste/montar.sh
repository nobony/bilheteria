#!/usr/bin/env bash
# Cria um cluster de teste (kind, no Podman sem root) com o roteador de verdade do OpenShift,
# constrói a imagem da pasta e publica a Bilheteria com o publicar.sh.
# Precisa de kind e oc em ~/tmpclaude-e11/bin (veja docs/etapas/11-openshift.md).
# Uso: bash openshift/teste/montar.sh        Para apagar tudo: bash openshift/teste/apagar.sh
set -euo pipefail
aqui=$(cd "$(dirname "$0")" && pwd)
raiz=$(cd "$aqui/../.." && pwd)
source "$aqui/comum.sh"
roteador=quay.io/openshift/origin-haproxy-router:5.0

# As redes próprias do Podman falham no WSL usado aqui (decisão 4). Sem as regras de firewall, funcionam
# entre containers e com portas publicadas. Vale só para os comandos deste teste.
printf '[network]\nfirewall_driver="none"\n' >"$CONTAINERS_CONF_OVERRIDE"
podman network exists tmpclaude-e11-net || podman network create tmpclaude-e11-net
systemd-run --scope --user --quiet -p Delegate=yes \
    kind create cluster --name "$cluster" --config "$aqui/kind.yaml" --wait 3m

podman build -t localhost/tmpclaude-e11-api:v1 "$raiz"
for imagem in localhost/tmpclaude-e11-api:v1 docker.io/library/postgres:18 "$roteador"; do
    podman image exists "$imagem" || podman pull "$imagem"
    podman save -o "$base/imagem.tar" "$imagem"
    kind load image-archive --name "$cluster" "$base/imagem.tar"
    rm "$base/imagem.tar"
done

# A definição de Route e o roteador vêm do repositório openshift/router, em um commit fixo.
fonte=https://raw.githubusercontent.com/openshift/router/bf1128efb63259244157a40ab87d833dd3adace7/deploy
oc apply -f "$fonte/route_crd.yaml" -f "$fonte/router_rbac.yaml"
oc apply -f "$aqui/roteador.yaml"
# Depois dos arquivos do roteador: o router_rbac.yaml recria o projeto openshift-ingress sem o rótulo.
oc apply -f "$aqui/como-no-openshift.yaml"
oc -n openshift-ingress rollout status deployment/ingress-router --timeout=5m

oc config set-context --current --namespace="$projeto"
# No OpenShift, o endereço da Route é escolhido pelo cluster. Aqui ela nasce com um.
oc apply -k "$raiz/openshift"
oc patch route bilheteria --type merge -p "{\"spec\":{\"host\":\"$endereco\"}}"
bash "$raiz/openshift/publicar.sh" localhost/tmpclaude-e11-api:v1
# O roteador relê a configuração a cada 5 segundos: espera o site responder por ele.
curl -sk --retry 30 --retry-delay 2 --retry-all-errors --fail -o /dev/null \
    --resolve "$endereco:18581:127.0.0.1" "https://$endereco:18581/sessoes"
echo "Pronto: https://$endereco:18581 (com --resolve $endereco:18581:127.0.0.1)"
