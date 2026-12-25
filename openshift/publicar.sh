#!/usr/bin/env bash
# Publica ou atualiza a Bilheteria no projeto em que o "oc" está. A ordem importa:
# senhas, banco, imagem, migração e só então a API. Se um passo falha, a API que está no ar continua.
# Uso: bash openshift/publicar.sh [IMAGEM]. Sem IMAGEM, o OpenShift constrói a do ramo main do GitHub.
set -euo pipefail
pasta=$(cd "$(dirname "$0")" && pwd)
imagem=${1:-}
# O nome vai para dentro do YAML por um "sed": outro caractere poderia executar comando ou acrescentar linhas.
if [ -n "$imagem" ] && ! (LC_ALL=C; [[ $imagem =~ ^[A-Za-z0-9._/:@-]+$ ]]); then
    echo "IMAGEM inválida: use só letras sem acento, números e . _ / : @ -" >&2
    exit 1
fi

# Manda a senha guardada para dentro do banco, pela entrada padrão. É o mesmo programa que o Ansible usa.
definir_senha() {
    oc get secret "$2" -o go-template='{{.data.senha | base64decode}}{{"\n"}}' |
        oc exec -i statefulset/bilheteria-db -- \
            sh -c "$(cat "$pasta/../ansible/roles/bilheteria/files/definir_senha.sh")" sh "$1"
}

bash "$pasta/segredos.sh"
oc apply -k "$pasta"
# O Developer Sandbox desliga (0 cópias) o que ficou 12 horas no ar.
for peca in statefulset/bilheteria-db deployment/bilheteria-api; do
    if [ "$(oc get "$peca" -o jsonpath='{.spec.replicas}' 2>/dev/null)" = 0 ]; then
        oc scale "$peca" --replicas=1
    fi
done
oc rollout status statefulset/bilheteria-db --timeout=5m

if [ -z "$imagem" ]; then
    oc apply -f "$pasta/imagem.yaml"
    oc start-build bilheteria --follow --wait
    # O endereço pelo conteúdo (sha256), para o Deployment perceber que a imagem mudou.
    imagem=$(oc get imagestreamtag bilheteria:latest -o jsonpath='{.image.dockerImageReference}')
fi

echo "Migrando o banco"
definir_senha bilheteria bilheteria-banco-dono
oc delete job bilheteria-migracao --ignore-not-found
sed "s|IMAGEM_DA_BILHETERIA|$imagem|" "$pasta/migracao.yaml" | oc apply -f -
echo "Esperando a migração terminar (até 10 minutos)"
voltas=0
while true; do
    situacao=$(oc get job bilheteria-migracao -o jsonpath='{.status.conditions[?(@.status=="True")].type}')
    case $situacao in
    *Failed*)
        oc logs job/bilheteria-migracao --tail=20 || true
        oc get pods -l job-name=bilheteria-migracao || true
        oc describe job/bilheteria-migracao | tail -n 15 || true
        echo "A migração falhou. A API não foi trocada." >&2
        exit 1
        ;;
    *Complete*) break ;;
    esac
    sleep 3
    # A cada 30 segundos mostra o pod: uma imagem que não baixa não escreve nada no registro.
    voltas=$((voltas + 1))
    if [ $((voltas % 10)) = 0 ]; then
        oc get pods -l job-name=bilheteria-migracao --no-headers || true
    fi
done
definir_senha bilheteria_api bilheteria-banco-api

versao() { oc get deployment bilheteria-api -o jsonpath='{.metadata.generation}' 2>/dev/null || true; }
antes=$(versao)
# Só vale voltar para uma versão que estava pronta: uma publicação interrompida pode ter deixado uma quebrada.
sadia=
if [ -n "$antes" ]; then
    echo "Conferindo a API atual (até 2 minutos)"
    if oc rollout status deployment/bilheteria-api --timeout=2m >/dev/null 2>&1; then sadia=sim; fi
fi
sed "s|IMAGEM_DA_BILHETERIA|$imagem|" "$pasta/api.yaml" | oc apply -f -
if ! oc rollout status deployment/bilheteria-api --timeout=5m; then
    echo "A API nova não ficou pronta." >&2
    # Só desfaz se foi esta publicação que mudou o Deployment.
    if [ -z "$antes" ] || [ "$(versao)" = "$antes" ]; then
        exit 1
    fi
    if [ -z "$sadia" ]; then
        echo "A versão configurada antes também não estava pronta: nada foi desfeito." >&2
        echo "Veja \"oc get pods\" e \"oc rollout history deployment/bilheteria-api\"." >&2
    elif oc rollout undo deployment/bilheteria-api && oc rollout status deployment/bilheteria-api --timeout=5m; then
        echo "Voltamos à configuração anterior, e ela está pronta." >&2
    else
        echo "Tentamos voltar à configuração anterior, mas ela não ficou pronta. Veja \"oc get pods\"." >&2
    fi
    exit 1
fi
echo "No ar em https://$(oc get route bilheteria -o jsonpath='{.spec.host}')"
