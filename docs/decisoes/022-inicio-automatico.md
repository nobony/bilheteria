# 22. Uma unidade do systemd que liga o pod

## Contexto

Depois de reiniciar a máquina, os containers continuavam parados até alguém rodar o playbook. O Podman roda sem root, então quem pode ligá-los é o systemd do usuário.

## Decisão

- O playbook escreve `~/.config/systemd/user/bilheteria.service`, que faz `podman pod start bilheteria` ao começar e `podman pod stop` ao terminar, e a ativa.
- A role `servidor`, que já usa `sudo`, liga o *linger* do usuário (`loginctl enable-linger`). Sem ele, o systemd do usuário só roda enquanto a pessoa está conectada.
- Os containers continuam com `restart_policy: on-failure`. Se a API ligar antes de o banco aceitar conexões, ela sai com erro e o Podman a liga de novo.

## Consequências

- Nada muda nos containers: a atualização não recria o banco.
- A unidade age só sobre o pod da bilheteria, e o nome dela pode ser trocado em um teste.
- Quem parar o pod à mão o verá ligado de novo no próximo início. Para evitar, desative a unidade.
- No Windows com WSL, o Windows não liga o WSL sozinho. Veja o README.

## Alternativas

- **`podman-restart.service`, que vem com o Podman:** exige `restart_policy: always`, o que recria os containers, e liga **todos** os containers do usuário com essa política, não só os nossos.
- **Quadlet,** que é o caminho que a documentação do Podman recomenda para serviços novos: descreve pod e containers em arquivos do systemd. Seria reescrever o playbook inteiro, com a volta de versão dentro dele. Vale reconsiderar quando o projeto precisar de mais que ligar e desligar.
- **`podman generate systemd`:** marcado como obsoleto.
