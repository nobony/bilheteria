# 25. No OpenShift: PostgreSQL em um StatefulSet e senhas sorteadas no projeto

## Contexto

O banco precisa guardar os dados quando o pod é apagado. O OpenShift roda cada pod com um usuário sorteado, sem privilégio (a [SCC `restricted-v2`](https://docs.okd.io/latest/authentication/managing-security-context-constraints.html)). E o cofre do Ansible não existe ali.

## Decisão

- **A mesma imagem `postgres:18` do Podman,** em um `StatefulSet` de uma cópia, com volume de 1 GiB e a raiz somente para leitura. Rodou com um usuário que ela não conhece.
- **`segredos.sh` sorteia as duas senhas** e as grava em dois `Secret` do projeto, pela entrada padrão. Não mostra, não troca a que já existe e nada vai para o Git. A API só recebe a dela.
- **As senhas são aplicadas dentro do banco** pelo mesmo `definir_senha.sh` do Ansible.

## Consequências

- Apagar o `StatefulSet`, ou rodar `oc delete -k openshift`, **não apaga o volume** ([retenção padrão](https://kubernetes.io/docs/concepts/workloads/controllers/statefulset/#persistentvolumeclaim-retention)). Os segredos também ficam. Para apagar os dados é preciso apagar o `PVC` à mão.
- Uma cópia só: enquanto o pod do banco é trocado, o site não vende.
- **Não há backup automático** no cluster. O README mostra como tirar uma cópia à mão.
- Um `Secret` é texto codificado, não cifrado: quem administra o projeto o lê.
- A imagem vem do Docker Hub, que [limita downloads anônimos](https://docs.docker.com/docker-hub/usage/). Em um cluster dividido com muita gente, o download pode ser recusado.
- Trocar de versão principal do PostgreSQL não é automático.

## Alternativas

- **Imagem do PostgreSQL da Red Hat (sclorg):** feita para o OpenShift, mas com outras variáveis e outros caminhos; seriam dois jeitos de cuidar do mesmo banco.
- **Operador de PostgreSQL:** dá réplicas e backup, e pede instalação que um projeto do Sandbox não permite fazer por conta própria.
- **Senhas em um arquivo aplicado com o resto:** iria para o Git, ou o `apply` as trocaria.
- **Banco fora do cluster:** gera conta e custo.
