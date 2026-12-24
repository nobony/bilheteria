# 5. Senha no Ansible Vault e no podman secret

## Contexto

O banco precisa de senha, o código fica no GitHub e o playbook deve rodar com um comando.

## Decisão

- **No repositório:** a senha fica em `ansible/group_vars/bilheteria/vault.yml`, criptografada com o Ansible Vault.
- **Na máquina:** o playbook a entrega ao Podman como segredo, e os containers a recebem ao iniciar.
- **Nos registros do Ansible:** a tarefa usa `no_log: true`.
- **No banco:** `POSTGRES_INITDB_ARGS: --auth-host=scram-sha-256` exige a senha também em `localhost`. Por padrão, a imagem do PostgreSQL aceita conexões de `localhost` sem conferir a senha, e é por `localhost` que a API chega ao banco dentro do pod.

## Consequências

- A senha não aparece em texto aberto no Git, na imagem nem na saída do Ansible.
- Se o repositório for público, a segurança do arquivo depende da força da senha do cofre.
- Quem clona o projeto precisa criar o próprio `vault.yml`.
- O segredo do Podman não é criptografado no disco: quem tem acesso ao usuário da máquina consegue lê-lo.
- A exigência de senha em `localhost` só vale para volumes novos, porque o PostgreSQL lê essa opção ao criar o banco. O README mostra como corrigir um volume antigo.
- A API usa o usuário dono do banco, que é superusuário. Um papel só com as permissões necessárias é o próximo passo.
- Trocar a senha exige mudá-la também dentro do banco.

## Alternativas

- **Arquivo `.env` fora do Git:** simples, mas cada pessoa teria de criá-lo e protegê-lo por conta própria.
- **HashiCorp Vault ou similar:** faz sentido com muitos serviços. Aqui seria mais um servidor para manter.
