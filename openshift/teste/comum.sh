# Ambiente do cluster de teste. Tudo fica em ~/tmpclaude-e11: programas, kubeconfig e configuração do Podman.
# Nada vai para ~/.kube nem muda a configuração do usuário.
base=$HOME/tmpclaude-e11
export PATH=$base/bin:$PATH
export KUBECONFIG=$base/kubeconfig
export KUBECACHEDIR=$base/cache
export KIND_EXPERIMENTAL_PROVIDER=podman
export KIND_EXPERIMENTAL_PODMAN_NETWORK=tmpclaude-e11-net
export CONTAINERS_CONF_OVERRIDE=$base/containers.conf
cluster=tmpclaude-e11
projeto=tmpclaude-e11
endereco=bilheteria.tmpclaude-e11.test
