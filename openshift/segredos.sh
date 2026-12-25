#!/usr/bin/env bash
# Sorteia as duas senhas do banco direto no projeto. Uma que já existe não muda.
# Elas não aparecem na tela nem nos argumentos de um processo, e não passam pelo Git.
set -euo pipefail
for nome in bilheteria-banco-dono bilheteria-banco-api; do
    if oc get secret "$nome" >/dev/null 2>&1; then
        echo "secret/$nome já existe"
        continue
    fi
    senha=$(head -c 24 /dev/urandom | base64)
    oc create -f - <<FIM
apiVersion: v1
kind: Secret
metadata:
  name: $nome
  labels: {app.kubernetes.io/name: bilheteria}
stringData:
  senha: "$senha"
FIM
    unset senha
done
