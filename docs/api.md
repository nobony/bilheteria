# API

Endereço local: `http://localhost:8080`. Os corpos são JSON, os horários estão em UTC e os preços estão em centavos. Os exemplos vieram de uma execução real com o perfil `demo`; os números de `id` mudam de uma instalação para outra.

| Método | Rota | Exige | O que faz |
|---|---|---|---|
| `GET` | `/eventos` | | Lista os eventos publicados que ainda têm sessão |
| `GET` | `/sessoes` | | Lista as próximas sessões de todos os eventos |
| `GET` | `/sessoes/{sessaoId}/assentos` | | Lista os lugares de uma sessão de evento publicado |
| `POST` | `/conta` | CSRF | Cria uma conta de cliente |
| `GET` | `/conta` | | Diz quem está conectado |
| `POST` | `/conta/entrar` | CSRF | Entra |
| `POST` | `/conta/sair` | CSRF | Sai |
| `POST` | `/reservas` | login, CSRF | Compra de 1 a 6 lugares |
| `GET` | `/reservas` | login | Lista os ingressos de quem está conectado |
| `GET` | `/reservas/{codigo}` | login | Mostra um ingresso de quem está conectado |
| | `/admin/**` | administrador | Ainda não há rotas aqui |
| `GET` | `/actuator/health` | | Informa se a aplicação está no ar |

As respostas da API levam `Cache-Control: no-store`: o navegador não guarda cópia dos ingressos, que têm o nome de quem comprou.

`/`, `/evento/{id}`, `/sessao/{id}`, `/ingresso/{codigo}`, `/ingressos`, `/entrar` e `/criar-conta` não são da API: devolvem as telas. Qualquer outro endereço exige login, mesmo que não exista.

## Conta e login

O login é lembrado por um cookie. Todo `POST` precisa também do código anti-CSRF: ele chega no cookie `XSRF-TOKEN`, em qualquer resposta, e volta no cabeçalho `X-XSRF-TOKEN`. Ele muda ao entrar e ao sair, então leia o cookie a cada envio.

```bash
curl -s -c cookies -b cookies http://localhost:8080/conta   # recebe o XSRF-TOKEN
csrf() { grep XSRF-TOKEN cookies | cut -f 7; }

curl -i -c cookies -b cookies -H "X-XSRF-TOKEN: $(csrf)" -H 'Content-Type: application/json' \
  -d '{"email": "ana@exemplo.com", "nome": "Ana", "senha": "uma senha de teste"}' http://localhost:8080/conta

curl -i -c cookies -b cookies -H "X-XSRF-TOKEN: $(csrf)" \
  --data-urlencode 'email=ana@exemplo.com' --data-urlencode 'senha=uma senha de teste' http://localhost:8080/conta/entrar
curl -s -c cookies -b cookies http://localhost:8080/conta   # recebe o XSRF-TOKEN novo
```

| Campo | Regra |
|---|---|
| `email` | obrigatório, até 100 caracteres, com uma arroba. Aceita letras sem acento, números, ponto, hífen, `_`, `+` e `%`. Maiúsculas não fazem diferença |
| `nome` | a mesma regra de `nomeCliente`, abaixo |
| `senha` | de 12 caracteres a 72 bytes. Uma letra com acento ocupa 2 bytes |

- `POST /conta` responde `201` com e-mail e nome. Criar a conta não conecta: entre em seguida.
- `POST /conta/entrar` recebe um formulário, e não JSON. Responde `204`, ou `401` com o mesmo texto para senha errada e para conta que não existe.
- `GET /conta` responde `200` com e-mail e nome, ou `204` se ninguém está conectado.
- `POST /conta/sair` responde `204`.
- O acesso vence depois de 30 minutos sem uso.

## `GET /eventos`

```json
[
  {
    "id": 1,
    "nome": "Último Ônibus para Sobradinho",
    "tipo": "cinema",
    "cartaz": "onibus",
    "sinopse": "Passa da meia-noite na Rodoviária. O motorista jura que é a última viagem, mas ninguém dentro do ônibus parece querer chegar.",
    "credito": "Direção de Marta Queiroga",
    "duracaoMin": 97,
    "classificacao": "12"
  }
]
```

`tipo` é `cinema` ou `teatro`. `cartaz` é o nome do desenho que a tela usa.

## `GET /sessoes`

```json
[
  {
    "id": 2,
    "eventoId": 1,
    "sala": "Sala Vermelha",
    "salaTipo": "cinema",
    "horario": "2026-12-24T21:30:00Z",
    "precoCentavos": 2800,
    "livres": 83
  }
]
```

Em ordem de horário. Sessões que já começaram não aparecem.

## `GET /sessoes/{sessaoId}/assentos`

```json
[
  {"id": 1, "nome": "A1", "ocupado": true},
  {"id": 2, "nome": "A2", "ocupado": false}
]
```

Uma sessão que não existe, ou de um evento não publicado, devolve `404`. Uma sessão que já começou ainda mostra o mapa, mas não vende.

## `POST /reservas`

```bash
curl -i -b cookies http://localhost:8080/reservas \
  -H "X-XSRF-TOKEN: $(csrf)" -H 'Content-Type: application/json' \
  -d '{"codigo": "b61ca85a-22ae-47a2-a065-0206ed474b48", "sessaoId": 39, "assentoIds": [2, 3], "nomeCliente": "Ana"}'
```

| Campo | Regra |
|---|---|
| `codigo` | opcional: um UUID sorteado por quem compra. Sem ele, o servidor sorteia |
| `sessaoId` | obrigatório |
| `assentoIds` | de 1 a 6 lugares; repetidos contam uma vez |
| `nomeCliente` | obrigatório, até 80 caracteres, com ao menos uma letra e sem caracteres invisíveis (de controle ou de formatação) |

O corpo pode ter até 16 KB.

Resposta `201`:

```json
{"codigo": "b61ca85a-22ae-47a2-a065-0206ed474b48"}
```

**Repetir o pedido é seguro quando ele leva `codigo`.** Se já existe uma compra com esse código, a resposta é a mesma (`201` e o código) e nada é gravado de novo, mesmo que os lugares ou o nome sejam outros. Vale a primeira compra; `GET /reservas/{codigo}` mostra o que foi gravado. Isso vale para a mesma conta: um código da compra de outra pessoa recebe `409`.

## `GET /reservas`

Uma lista com os ingressos de quem está conectado, da compra mais nova para a mais antiga. Cada item tem o formato abaixo. Sem compras, a lista vem vazia.

## `GET /reservas/{codigo}`

```json
{
  "codigo": "b61ca85a-22ae-47a2-a065-0206ed474b48",
  "nomeCliente": "Ana",
  "evento": "Último Ônibus para Sobradinho",
  "tipo": "cinema",
  "cartaz": "onibus",
  "classificacao": "12",
  "sala": "Sala Vermelha",
  "horario": "2026-12-31T02:15:00Z",
  "totalCentavos": 4400,
  "assentos": ["A2", "A3"]
}
```

## Erros

Os erros da API seguem o formato *problem details* (`application/problem+json`):

```json
{"title": "Conflict", "status": 409, "detail": "Assento já reservado para esta sessão"}
```

| Status | Quando | `detail` |
|---|---|---|
| `400` | Campo faltando ou fora da regra | `Invalid request content.` |
| `400` | Senha curta ou comprida demais | `A senha precisa ter pelo menos 12 caracteres e no máximo 72 bytes` |
| `400` | Formulário de login malformado, como `%zz` | sem `detail` |
| `400` | JSON malformado | `Failed to read request` |
| `400` | Código ou número inválido no endereço | `Failed to convert 'codigo' with value: 'abc'` |
| `401` | Falta entrar, ou o acesso venceu | `Entre na sua conta para continuar` |
| `401` | No login: senha errada ou conta inexistente | `E-mail ou senha não conferem` |
| `403` | Falta o código anti-CSRF, ou a rota é só de administrador | `Pedido não permitido` |
| `404` | Na compra: sessão inexistente, já iniciada ou de evento não publicado, ou lugar de outra sala | `Sessão encerrada ou assento não encontrado` |
| `404` | No mapa: sessão inexistente ou de evento não publicado | `Sessão não encontrada` |
| `404` | Código de ingresso desconhecido, de outra pessoa ou de antes das contas | `Ingresso não encontrado` |
| `406` | O cliente não aceita JSON (`Accept`) | `Acceptable representations: [application/json].` |
| `409` | No cadastro: o e-mail já tem conta | `Já existe uma conta com este e-mail` |
| `409` | Pelo menos um dos lugares já foi vendido, ou o código é da compra de outra pessoa | `Assento já reservado para esta sessão` |
| `413` | Corpo acima de 16 KB | `Pedido grande demais` |
| `415` | O corpo não é JSON | `Content-Type '...' is not supported.` |
| `503` | O banco não respondeu ou houve disputa de travas | `A bilheteria não conseguiu responder agora. Tente de novo` |

Um pedido de compra recusado com `4xx` não reserva nenhum lugar. **No `503` não dá para saber:** a conexão pode ter caído depois da gravação. Consulte `GET /reservas/{codigo}` ou repita o pedido com o mesmo código.

As mensagens em inglês são as do Spring. O `413` do login vem no formato de erro padrão do Spring Boot, sem `detail`.
