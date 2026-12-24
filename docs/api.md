# API

Endereço local: `http://localhost:8080`. Os corpos são JSON, os horários estão em UTC e os preços estão em centavos. Os exemplos vieram de uma execução real com o perfil `demo`; os números de `id` mudam de uma instalação para outra.

| Método | Rota | O que faz |
|---|---|---|
| `GET` | `/eventos` | Lista os eventos publicados que ainda têm sessão |
| `GET` | `/sessoes` | Lista as próximas sessões de todos os eventos |
| `GET` | `/sessoes/{sessaoId}/assentos` | Lista os lugares de uma sessão de evento publicado |
| `POST` | `/reservas` | Compra de 1 a 6 lugares |
| `GET` | `/reservas/{codigo}` | Mostra o ingresso |
| `GET` | `/actuator/health` | Informa se a aplicação está no ar |

As respostas de `/reservas` levam `Cache-Control: no-store`, porque o ingresso tem o nome de quem comprou.

`/`, `/evento/{id}`, `/sessao/{id}`, `/ingresso/{codigo}` e `/ingressos` não são da API: devolvem as telas.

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
curl -i http://localhost:8080/reservas \
  -H 'Content-Type: application/json' \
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

**Repetir o pedido é seguro quando ele leva `codigo`.** Se já existe uma compra com esse código, a resposta é a mesma (`201` e o código) e nada é gravado de novo, mesmo que os lugares ou o nome sejam outros. Vale a primeira compra; `GET /reservas/{codigo}` mostra o que foi gravado.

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
| `400` | JSON malformado | `Failed to read request` |
| `400` | Código ou número inválido no endereço | `Failed to convert 'codigo' with value: 'abc'` |
| `404` | Na compra: sessão inexistente, já iniciada ou de evento não publicado, ou lugar de outra sala | `Sessão encerrada ou assento não encontrado` |
| `404` | No mapa: sessão inexistente ou de evento não publicado | `Sessão não encontrada` |
| `404` | Código de ingresso desconhecido | `Ingresso não encontrado` |
| `406` | O cliente não aceita JSON (`Accept`) | `Acceptable representations: [application/json].` |
| `409` | Pelo menos um dos lugares já foi vendido | `Assento já reservado para esta sessão` |
| `413` | Corpo acima de 16 KB | `Pedido grande demais` |
| `415` | O corpo não é JSON | `Content-Type '...' is not supported.` |
| `503` | O banco não respondeu ou houve disputa de travas | `A bilheteria não conseguiu responder agora. Tente de novo` |

Um pedido de compra recusado com `4xx` não reserva nenhum lugar. **No `503` não dá para saber:** a conexão pode ter caído depois da gravação. Consulte `GET /reservas/{codigo}` ou repita o pedido com o mesmo código.

As mensagens `400`, `406` e `415` são as do Spring, em inglês.
