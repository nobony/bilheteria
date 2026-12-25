#!/usr/bin/env bash
# Apaga o cluster de teste e a rede dele. Os programas em ~/tmpclaude-e11/bin ficam.
set -euo pipefail
source "$(dirname "$0")/comum.sh"
kind delete cluster --name "$cluster"
podman network rm tmpclaude-e11-net
