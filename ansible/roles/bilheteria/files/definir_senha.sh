#!/bin/sh
# Roda dentro do container do banco. Uso: definir_senha.sh PAPEL, com a senha na entrada padrão,
# porque os argumentos de um processo aparecem no "ps".
set -eu
papel=$1
IFS= read -r senha

# Se a senha já funciona, não há o que mudar.
if PGPASSWORD=$senha psql -w -h 127.0.0.1 -U "$papel" -d bilheteria -c 'select 1' >/dev/null 2>&1; then
    exit 0
fi

# O \password pede a senha duas vezes e a embaralha antes de enviar: ela não chega ao log do PostgreSQL.
printf '%s\n%s\n' "$senha" "$senha" |
    psql -v ON_ERROR_STOP=1 -U bilheteria -c "\\password $papel" -c "alter role $papel login"
echo senha alterada
