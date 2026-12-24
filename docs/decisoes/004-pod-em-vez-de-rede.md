# 4. Pod em vez de rede própria

## Contexto

A API precisa alcançar o banco. O caminho comum é criar uma rede no Podman e usar o nome do container como endereço.

No WSL usado para desenvolver, isso falha: o kernel não tem `CONFIG_NFT_FIB_IPV6`, e o Netavark, que cria as redes do Podman, precisa dessa regra do firewall.

## Decisão

Colocar os dois containers em um pod. Eles dividem a mesma rede e conversam por `localhost`.

## Consequências

- Funciona no WSL e sem root.
- O endereço do banco é o mesmo dentro e fora do container: `localhost:5432`.
- As portas são definidas no pod. Mudá-las obriga a recriar o pod.
- API e banco ficam presos à mesma máquina, e não dá para ter várias APIs neste pod.
- O pod do Podman segue a mesma ideia do pod do Kubernetes. No OpenShift, porém, API e banco devem ficar em pods separados, para a API poder ter várias cópias.

## Alternativas

- **Rede própria:** melhor isolamento, mas não funciona neste kernel.
- **Rede do host (`--network host`):** funciona, mas abre as portas direto na máquina.
- **Compilar outro kernel para o WSL:** mais uma peça para manter, sem ganho para o projeto.
