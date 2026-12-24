# Bilheteria

Site e API de venda de ingressos para cinema e teatro. A pessoa escolhe a sessão, marca até seis lugares no mapa da sala e recebe um ingresso com código.

Projeto de estudo, em desenvolvimento. A programação é fictícia e não há cobrança.

![Letreiro com as próximas sessões, cartazes de cinema e palco de teatro](docs/imagens/inicio.png)

| Escolha dos lugares | Ingresso |
|---|---|
| ![Mapa de lugares em curva, com o palco no alto](docs/imagens/lugares.png) | ![Ingresso com canhoto, lugares e código](docs/imagens/ingresso.png) |

## A regra central

**O mesmo assento nunca é vendido duas vezes na mesma sessão, mesmo com pedidos simultâneos.**

Quem garante isso é o banco. A tabela `reserva` tem uma restrição única em `(sessao_id, assento_id)`. A API não pergunta antes se o lugar está livre, porque outro pedido poderia passar entre a pergunta e a gravação. Ela tenta gravar: o PostgreSQL aceita a primeira reserva e recusa as outras, que recebem `409 Conflict`.

Em uma compra de vários lugares, ou a pessoa fica com todos, ou com nenhum.

O teste `ReservaConcorrenteTest` dispara 50 pedidos simultâneos para o mesmo assento:

| Banco | Reservas gravadas |
|---|---|
| Com a restrição única | 1 |
| Sem a restrição (removida só para comparar) | 50 |

Se a rede cair no meio da compra, a tela descobre pelo código se ela foi gravada, e repetir o pedido não compra duas vezes. Veja a [decisão 7](docs/decisoes/007-codigo-gerado-pelo-cliente.md).

## Tecnologias

- **API:** Java 25, Spring Boot 4.2, Flyway
- **Banco:** PostgreSQL 18
- **Telas:** React, TypeScript e Vite
- **Infraestrutura:** Podman sem root, imagens UBI 10 e Ansible

## Como rodar

O projeto foi feito e testado no Fedora 45. No servidor, só o Podman e o Ansible são necessários: Node e Maven rodam dentro da construção da imagem.

### Em uma máquina nova

Instale o Ansible e a coleção do Podman. A coleção precisa existir antes, porque o Ansible confere todos os módulos antes de executar a primeira tarefa.

```bash
sudo dnf install git ansible-core ansible-collection-containers-podman
git clone https://github.com/nobony/bilheteria.git
cd bilheteria
```

A senha do banco fica em `ansible/group_vars/bilheteria/vault.yml`, criptografada com a senha de cofre do autor. Troque esse arquivo por um seu:

```bash
echo "vault_db_senha: \"$(head -c 24 /dev/urandom | base64 -w0)\"" > ansible/group_vars/bilheteria/vault.yml
ansible-vault encrypt ansible/group_vars/bilheteria/vault.yml
```

O segundo comando pede para você criar a senha do cofre. Guarde-a: ela será pedida sempre que o playbook rodar.

### Subir tudo

```bash
ansible-playbook -i ansible/inventory.ini ansible/site.yml -K --ask-vault-pass
```

O Ansible pede a senha do `sudo` (`-K`), usada só para instalar pacotes, e a senha do cofre. Quando ele terminar, abra <http://localhost:8080>.

O mesmo comando serve para atualizar. Se nada mudou, ele não altera nada. Se o código mudou, ele reconstrói a imagem e troca só o container da API, que fica alguns segundos fora do ar.

Os valores padrão (nomes, portas, imagem e perfil) estão em `ansible/roles/bilheteria/defaults/main.yml`. Para subir sem a programação fictícia, acrescente `-e bilheteria_perfil=`. Isso não apaga a programação que já foi criada.

**Trocar a senha do banco:** mudar o cofre não basta. O PostgreSQL só lê a senha quando cria o volume pela primeira vez, então ela também precisa ser alterada dentro do banco.

**Volume criado por uma versão anterior deste playbook:** nele, o PostgreSQL aceita conexões por `localhost` sem conferir a senha. O playbook corrige isso só em volumes novos. Para corrigir um volume antigo sem perder dados:

```bash
podman exec bilheteria-db sed -i '/^host/s/trust/scram-sha-256/' /var/lib/postgresql/18/docker/pg_hba.conf
podman exec bilheteria-db psql -U bilheteria -c 'select pg_reload_conf()'
```

## Como desenvolver

Requisitos: o banco no ar (comando acima), JDK 25 (`sudo dnf install java-25-openjdk-devel`) e Node 24.

API, na porta 18080 para não disputar a 8080 com o container:

```bash
export DB_SENHA=$(podman secret inspect --showsecret --format '{{.SecretData}}' bilheteria_db_senha)
SERVER_PORT=18080 SPRING_PROFILES_ACTIVE=demo ./mvnw spring-boot:run
```

Telas, em outro terminal:

```bash
cd web
npm ci
npm run dev
```

Abra <http://localhost:5173>. O Vite encaminha para a API as chamadas a `/eventos`, `/sessoes` e `/reservas`.

Este modo usa o mesmo banco do container: as compras feitas aqui aparecem lá.

## Como testar

Os testes usam um banco separado. Crie-o uma vez:

```bash
podman exec bilheteria-db createdb -U bilheteria bilheteria_teste
```

Depois, com `DB_SENHA` definida como acima:

```bash
./mvnw test
```

O que os testes cobrem e o que foi medido à parte está em [docs/testes.md](docs/testes.md).

A cada push na `main` e em cada pull request, o GitHub Actions roda os testes da API, constrói as telas, confere o Ansible com o `ansible-lint` e constrói a imagem.

## Mapa das pastas

| Caminho | O que tem |
|---|---|
| `src/main/java` | API em Spring Boot |
| `src/main/resources/db/migration` | Tabelas do banco, em ordem de criação (Flyway) |
| `src/main/resources/demo.sql` | Programação fictícia do perfil `demo` |
| `src/test` | Testes da API, inclusive os de concorrência |
| `web/` | Telas em React |
| `Containerfile` | Receita da imagem: constrói as telas, depois a API |
| `ansible/` | Instala os pacotes e sobe banco e API |
| `.github/workflows/ci.yml` | Verificações automáticas |
| `docs/` | Arquitetura, API, testes, design system e decisões |

## Documentação

- [Arquitetura](docs/arquitetura.md)
- [API](docs/api.md)
- [Testes](docs/testes.md)
- [Design system](docs/design-system.md)
- [Decisões](docs/decisoes/README.md)

## Limites atuais

**Antes de publicar na internet, seria preciso resolver:**

- **Sem login.** Quem tem o código do ingresso consegue vê-lo.
- **Um cliente pode esgotar a sala.** O limite de seis lugares vale por compra, e nada impede várias compras seguidas.
- **Sem limite de pedidos por cliente.** Um programa pode sobrecarregar a API.
- **A API usa o usuário dono do banco, que é superusuário.** O próximo passo é um papel com menos privilégios, só para ler o catálogo e gravar reservas.
- **Uma máquina só, sem HTTPS, e aberta apenas em `127.0.0.1`.**
- **Sem backup do banco.**

**Funcionamento:**

- **Uma versão nova que não sobe derruba o site.** O playbook troca o container da API sem guardar o anterior. O site fica fora do ar até o erro ser corrigido e o playbook rodar de novo.
- **Não volta sozinho depois de reiniciar a máquina.** É preciso rodar o playbook de novo.
- **Sem reserva temporária.** Marcar um lugar no mapa não o segura; ele só é seu depois de confirmar.
- **Sem pagamento e sem cancelamento.** Confirmar já grava a reserva, com o preço daquele momento.
- **OpenShift ainda não foi feito.** É o próximo passo da infraestrutura.

## Licenças de terceiros

A fonte [Archivo](https://github.com/Omnibus-Type/Archivo) é distribuída junto com o site sob a SIL Open Font License 1.1. O texto está em `web/public/licencas/archivo-OFL.txt` e, no site, em `/licencas/archivo-OFL.txt`.
