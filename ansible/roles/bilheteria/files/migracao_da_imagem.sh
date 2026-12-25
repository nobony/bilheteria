#!/bin/bash
# Mostra o número da maior migração que uma imagem da API leva dentro do .jar. Uso: migracao_da_imagem.sh IMAGEM
set -euo pipefail
jar=$(mktemp)
trap 'rm -f "${jar:?}"' EXIT
podman run --rm --network=none --entrypoint cat "$1" /deployments/app.jar > "$jar"
python3 - "$jar" <<'PY'
import re, sys, zipfile
nomes = zipfile.ZipFile(sys.argv[1]).namelist()
print(max(int(m.group(1)) for n in nomes if (m := re.search(r"db/migration/V(\d+)__[^/]*\.sql$", n))))
PY
