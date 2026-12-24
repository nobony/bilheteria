# 5. Senhas no Ansible Vault e no podman secret

## Contexto

O banco precisa de duas senhas, a do dono e a do papel da API ([decisão 8](008-papel-da-api-e-migracao-separada.md)). O código fica no GitHub e o playbook deve rodar com um comando.

## Decisão

- **No repositório:** as senhas ficam em `ansible/group_vars/bilheteria/vault.yml`, criptografadas com o Ansible Vault.
- **Na máquina:** o playbook as entrega ao Podman como dois segredos, e cada container recebe só o que usa. O da API não recebe a senha do dono.
- **Nos registros do Ansible:** as tarefas que usam senha têm `no_log: true`.
- **No banco:** `POSTGRES_INITDB_ARGS: --auth-host=scram-sha-256` exige a senha também em `localhost`. Por padrão, a imagem do PostgreSQL aceita conexões de `localhost` sem conferir a senha, e é por `localhost` que a API chega ao banco dentro do pod. O PostgreSQL só lê essa opção ao criar o volume; nos antigos, o playbook corrige o `pg_hba.conf`.
- **Trocar uma senha:** o playbook tenta entrar no banco com a senha do cofre. Se não consegue, define a senha pelo socket local. Ela chega ao container pela entrada padrão, porque argumentos de processo aparecem no `ps`, e o `\password` do `psql` a embaralha antes de enviá-la, para não aparecer no log do banco.

## Consequências

- As senhas não aparecem em texto aberto no Git, na imagem nem na saída do Ansible.
- Se o repositório for público, a segurança do arquivo depende da força da senha do cofre.
- Quem clona o projeto precisa criar o próprio `vault.yml`.
- O segredo do Podman não é criptografado no disco: quem tem acesso ao usuário da máquina consegue lê-lo.
- Pelo socket, dentro do container do banco, ninguém precisa de senha. É por ele que o playbook e o `podman exec` fazem manutenção, e a API não o alcança.
- Quem controla o usuário da máquina controla o banco.

## Alternativas

- **Arquivo `.env` fora do Git:** simples, mas cada pessoa teria de criá-lo e protegê-lo por conta própria.
- **HashiCorp Vault ou similar:** faz sentido com muitos serviços. Aqui seria mais um servidor para manter.
