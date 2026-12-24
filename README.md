# Bilheteria

API de venda de ingressos para cinema e eventos. **Em desenvolvimento.**

A regra central: o mesmo assento nunca é vendido duas vezes na mesma sessão, mesmo com pedidos simultâneos.

## Como a regra é garantida

A tabela `reserva` tem uma restrição única em `(sessao_id, assento_id)`. A API não consulta se o assento está livre antes de gravar, porque outro pedido poderia passar entre a consulta e a gravação. Ela tenta gravar, e o PostgreSQL aceita só a primeira reserva. As outras recebem `409 Conflict`.

O teste `ReservaConcorrenteTest` dispara 50 pedidos para o mesmo assento e exige uma única reserva.

## Tecnologias

Java 25, Spring Boot 4.2, PostgreSQL 18, Flyway e Podman.

## Rotas

| Método | Rota | O que faz |
|---|---|---|
| `GET` | `/sessoes/{sessaoId}/assentos` | Lista os assentos da sessão e se estão ocupados |
| `POST` | `/reservas` | Reserva um assento |
| `GET` | `/actuator/health` | Informa se a aplicação está no ar |

Exemplo de corpo para `POST /reservas`:

```json
{"sessaoId": 1, "assentoId": 1, "nomeCliente": "Ana"}
```

## Como rodar

Requisitos: Linux, JDK 25 e Podman.

Crie a senha e suba o banco:

```bash
head -c 24 /dev/urandom | base64 -w0 | podman secret create bilheteria_db_senha -

podman run -d --name bilheteria-db \
  --secret bilheteria_db_senha \
  -e POSTGRES_USER=bilheteria \
  -e POSTGRES_PASSWORD_FILE=/run/secrets/bilheteria_db_senha \
  -v bilheteria-dados:/var/lib/postgresql \
  -p 127.0.0.1:5432:5432 \
  docker.io/library/postgres:18
```

Inicie a API, que cria as tabelas sozinha:

```bash
export DB_SENHA=$(podman secret inspect --showsecret --format '{{.SecretData}}' bilheteria_db_senha)
./mvnw spring-boot:run
```

## Como testar

Os testes usam um banco separado:

```bash
podman exec bilheteria-db createdb -U bilheteria bilheteria_teste
./mvnw test
```

## Próximos passos

- Subir tudo com Ansible e Podman
- Publicar no OpenShift
- Login, reserva temporária com expiração e pagamento simulado
