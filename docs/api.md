# API

Endereço local: `http://localhost:8080`. Os corpos são JSON, os horários estão em UTC e os preços estão em centavos. Os exemplos vieram de uma execução real com o perfil `demo`; os números de `id` mudam de uma instalação para outra.

| Método | Rota | Exige | O que faz |
|---|---|---|---|
| `GET` | `/eventos` | | Lista os eventos publicados que ainda têm sessão |
| `GET` | `/sessoes` | | Lista as próximas sessões de todos os eventos |
| `GET` | `/sessoes/{sessaoId}/assentos` | | Lista os lugares de uma sessão de evento publicado |
| `PUT` | `/reserva-temporaria` | login, CSRF | Guarda de 1 a 6 lugares por 10 minutos |
| `GET` | `/reserva-temporaria` | login | Diz o que está guardado para quem está conectado |
| `DELETE` | `/reserva-temporaria` | login, CSRF | Solta os lugares guardados |
| `POST` | `/conta` | CSRF | Cria uma conta de cliente |
| `GET` | `/conta` | | Diz quem está conectado |
| `POST` | `/conta/entrar` | CSRF | Entra |
| `POST` | `/conta/sair` | CSRF | Sai |
| `POST` | `/reservas` | login, CSRF | Compra de 1 a 6 lugares |
| `GET` | `/reservas` | login | Lista os ingressos de quem está conectado |
| `GET` | `/reservas/{codigo}` | login | Mostra um ingresso de quem está conectado |
| `POST` | `/reservas/{codigo}/cancelamento` | login, CSRF | Cancela a compra inteira e estorna |
| | `/admin/**` | administrador, CSRF | [Cadastro](#administração) |
| `GET` | `/actuator/health` | | Informa se a aplicação está no ar |
| `GET` | `/swagger-ui.html` e `/v3/api-docs` | | Referência campo a campo e contrato OpenAPI |

A página em `/swagger-ui.html` mostra cada rota, os campos e os erros, e o "Try it out" já envia o código anti-CSRF. Para as rotas com login, execute antes `POST /conta/entrar` nela. Este arquivo fica com o passo a passo e os exemplos.

As respostas da API levam `Cache-Control: no-store`: o navegador não guarda cópia dos ingressos, que têm o nome de quem comprou.

`/`, `/evento/{id}`, `/sessao/{id}`, `/ingresso/{codigo}`, `/ingressos`, `/entrar`, `/criar-conta` e `/cabine` com o que vem depois dela não são da API: devolvem as telas. Qualquer outro endereço exige login, mesmo que não exista.

## Conta e login

O login é lembrado por um cookie. Todo `POST`, `PUT` e `DELETE` precisa também do código anti-CSRF: ele chega no cookie `XSRF-TOKEN`, em qualquer resposta, e volta no cabeçalho `X-XSRF-TOKEN`. Ele muda ao entrar e ao sair, então leia o cookie a cada envio.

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
- `GET /conta` responde `200` com e-mail, nome e `administrador`, ou `204` se ninguém está conectado.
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
    "cartazCor": "branco",
    "cartazComposicao": "pilha",
    "sinopse": "Passa da meia-noite na Rodoviária. O motorista jura que é a última viagem, mas ninguém dentro do ônibus parece querer chegar.",
    "credito": "Direção de Marta Queiroga",
    "duracaoMin": 97,
    "classificacao": "12"
  }
]
```

`tipo` é `cinema` ou `teatro`. `cartaz` é o nome do desenho que a tela usa; nulo, vale o cartaz tipográfico, com `cartazCor` (`branco`, `vermelho` ou `preto`) e `cartazComposicao` (`pilha`, `disco` ou `queda`).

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

Em ordem de horário. Sessões que já começaram ou foram canceladas não aparecem. `livres` desconta os lugares vendidos (sem os cancelados) e os guardados, inclusive os de quem está perguntando.

## `GET /sessoes/{sessaoId}/assentos`

```json
[
  {"id": 1, "nome": "A1", "ocupado": true},
  {"id": 2, "nome": "A2", "ocupado": false}
]
```

`ocupado` quer dizer vendido ou guardado por outra pessoa. Quem está conectado vê como livres os lugares que guardou, e a resposta nunca diz quem guardou.

Uma sessão que não existe, cancelada ou de um evento não publicado devolve `404`. Uma sessão que já começou ainda mostra o mapa, mas não vende.

## `/reserva-temporaria`

```json
{"sessaoId": 39, "assentoIds": [2, 3]}
```

`PUT` com este corpo responde `200`:

```json
{"sessaoId": 39, "assentoIds": [2, 3], "segundos": 600}
```

- `segundos` é o que resta do prazo, contado pelo relógio do banco.
- Cada pessoa tem uma reserva temporária só. Um novo `PUT` substitui a anterior. Na mesma sessão o prazo continua o mesmo; em outra, começa um prazo novo.
- É tudo ou nada: se um lugar não puder ser guardado, a resposta é `409` ou `404`, e o que estava guardado continua.
- Só se guarda em sessão publicada, não cancelada e que não começou. O preço não é guardado.
- `GET` responde `200` no mesmo formato, ou `204` se não há nada guardado. `DELETE` responde sempre `204`.

Os motivos estão na [decisão 14](decisoes/014-reserva-temporaria.md).

## `POST /reservas`

Não é preciso guardar antes. A compra guarda os lugares pedidos e os vende na mesma operação: com o prazo vencido e o lugar ainda livre, ela passa; se outra pessoa o guardou, a resposta é `409`. Depois de uma compra feita, nada fica guardado para a pessoa.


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
| `precoCentavos` | opcional: o preço de um lugar que a pessoa viu. Se já é outro, a resposta é `412` e nada é gravado |
| `pagamento` | opcional e [simulado](decisoes/015-pagamento-simulado.md): `aprova` (o padrão) ou `recusa`. Com `recusa`, a resposta é `402`, nada é vendido e o que estava guardado continua |

O corpo pode ter até 16 KB.

Resposta `201`:

```json
{"codigo": "b61ca85a-22ae-47a2-a065-0206ed474b48"}
```

**Repetir o pedido é seguro quando ele leva `codigo`.** Se já existe uma compra com esse código, a resposta é a mesma (`201` e o código) e nada é gravado de novo, mesmo que os lugares ou o nome sejam outros. Vale a primeira compra; `GET /reservas/{codigo}` mostra o que foi gravado. Não há nova cobrança, mesmo com `recusa`, e um código de compra cancelada continua em uso: o pedido repetido não compra de novo. Isso vale para a mesma conta: um código da compra de outra pessoa recebe `409`.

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
  "cartazCor": "branco",
  "cartazComposicao": "pilha",
  "classificacao": "12",
  "sala": "Sala Vermelha",
  "horario": "2026-12-31T02:15:00Z",
  "totalCentavos": 4400,
  "assentos": ["A2", "A3"],
  "compradoEm": "2026-12-24T18:00:00Z",
  "pago": {"valorCentavos": 4400, "quando": "2026-12-24T18:00:00Z"},
  "canceladoEm": null,
  "estornadoEm": null,
  "sessaoCancelada": false
}
```

`pago` é nulo em uma compra sem pagamento registrado. `evento` é o nome que ele tinha na hora da compra. O ingresso continua abrindo se o evento sair de cartaz.

## `POST /reservas/{codigo}/cancelamento`

Sem corpo. Cancela todos os lugares da compra e estorna o pagamento, se houver. Responde `204`; repetir também responde `204`, sem efeito novo. O código de outra pessoa responde `404`, como um que não existe. Depois do horário da sessão, `409`. Cada conta cancela até 10 compras em 24 horas; a 11ª recebe `429` e continua valendo. O ingresso continua abrindo, com `canceladoEm`. Os motivos estão na [decisão 16](decisoes/016-cancelamento-sem-apagar.md).

## Administração

Todas exigem uma conta de administrador. As mudanças respondem `204`, e as criações, `201` com o `id`.

| Método | Rota | O que faz |
|---|---|---|
| `GET` | `/admin/eventos` | Todos os eventos, também os fora de cartaz, com `publicado` e `versao` |
| `POST` | `/admin/eventos` | Cria um evento, fora de cartaz |
| `PUT` | `/admin/eventos/{id}` | Muda os dados: `{"versao": 1, "dados": {...}}` |
| `PUT` | `/admin/eventos/{id}/publicado` | Publica ou tira de cartaz: `{"versao": 1, "publicado": true}` |
| `GET` | `/admin/salas` | As salas, com fileiras, lugares e sessões marcadas |
| `POST` | `/admin/salas` | Cria a sala e os lugares |
| `PUT` | `/admin/salas/{id}/arquivada` | Arquiva ou reabre: `{"arquivada": true}` |
| `GET` | `/admin/sessoes` | As próximas sessões não canceladas, com o fim e os lugares vendidos |
| `POST` | `/admin/sessoes` | Cria uma sessão |
| `PUT` | `/admin/sessoes/{id}/preco` | Muda o preço para as próximas compras: `{"versao": 1, "precoCentavos": 3000}` |
| `POST` | `/admin/sessoes/{id}/cancelar` | Cancela uma sessão que ainda não começou. Se tem ingresso válido, só com `?devolver=true`, que cancela todos e estorna. Não tem volta |

`versao` é a que veio no `GET`. Ela cresce a cada mudança, e um pedido com a versão antiga recebe `412`.

```json
{"nome": "Noites de Circo", "tipo": "teatro", "sinopse": "", "credito": "Companhia do Porão", "duracaoMin": 75,
 "classificacao": "L", "cartazCor": "preto", "cartazComposicao": "disco"}
```

```json
{"nome": "Porão", "tipo": "teatro", "fileiras": 5, "lugaresPorFileira": 9}
```

```json
{"eventoId": 7, "salaId": 4, "horarioDeBrasilia": "2026-12-30T20:00", "precoCentavos": 4550}
```

| Campo | Regra |
|---|---|
| `nome` do evento e da sala | até 80 e 40 caracteres, com uma letra ou número e sem caracteres invisíveis |
| `sinopse`, `credito` | até 500 e 80 caracteres, em uma linha só. Podem ser vazios, mas não faltar |
| `duracaoMin` | de 1 a 600 |
| `classificacao` | `L`, `10`, `12`, `14`, `16` ou `18` |
| `fileiras`, `lugaresPorFileira` | de 1 a 20. Os lugares recebem os nomes `A1`, `A2`, `B1`... |
| `horarioDeBrasilia` | a hora do relógio em Brasília, sem fuso, no futuro e em até um ano. Com `Z` ou `-03:00` no fim, é recusado |
| `precoCentavos` | inteiro, de 0 a 100000 (R$ 1.000,00) |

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
| `404` | Na compra e na guarda: sessão inexistente, cancelada, já iniciada ou de evento não publicado, ou lugar de outra sala | `Sessão encerrada ou assento não encontrado` |
| `404` | No mapa: sessão inexistente, cancelada ou de evento não publicado | `Sessão não encontrada` |
| `404` | Código de ingresso desconhecido, de outra pessoa ou de antes das contas | `Ingresso não encontrado` |
| `406` | O cliente não aceita JSON (`Accept`) | `Acceptable representations: [application/json].` |
| `409` | No cadastro: o e-mail já tem conta | `Já existe uma conta com este e-mail` |
| `404` | Na administração: o que se quer mudar não existe, já passou ou foi cancelado | `Não encontrado` |
| `404` | Na sessão nova: o evento não existe, ou a sala não existe ou está arquivada | `Evento não encontrado, ou sala arquivada` |
| `400` | Sessão nova no passado ou daqui a mais de um ano | `A sessão precisa começar no futuro e em até um ano` |
| `409` | Nome de sala repetido | `Já existe uma sala com este nome` |
| `409` | A sessão nova se sobrepõe a outra | `A sala já está ocupada nesse horário, contando 15 minutos entre as sessões` |
| `409` | A duração nova faria sessões se sobreporem | `Com esta duração, uma sessão deste evento terminaria depois do começo da próxima na mesma sala` |
| `409` | Cancelar, sem `devolver=true`, uma sessão vendida | `Esta sessão já tem ingresso vendido. Cancele com devolução` |
| `402` | Pagamento simulado recusado | `O cartão foi recusado: nada foi cobrado nem vendido. Troque de cartão e tente de novo` |
| `409` | Cancelar uma compra depois do horário da sessão | `A sessão já começou, e não dá mais para cancelar esta compra` |
| `429` | A 11ª compra cancelada em 24 horas | `Você já cancelou 10 compras nas últimas 24 horas. Esta compra continua valendo` |
| `412` | O preço não é mais o que a pessoa viu | `O preço desta sessão mudou. Confira o valor novo antes de comprar` |
| `412` | Outro administrador mudou antes | `Outra pessoa mudou isto antes de você. Nada foi gravado` |
| `409` | Pelo menos um dos lugares já foi vendido ou está guardado por outra pessoa, ou o código é da compra de outra pessoa | `Assento já reservado para esta sessão` |
| `429` | [Pedidos demais](#limite-de-pedidos) em pouco tempo | `Muitos pedidos em pouco tempo. Espere ... e tente de novo` |
| `413` | Corpo acima de 16 KB | `Pedido grande demais` |
| `415` | O corpo não é JSON | `Content-Type '...' is not supported.` |
| `503` | O banco não respondeu ou houve disputa de travas | `A bilheteria não conseguiu responder agora. Tente de novo` |

Um pedido de compra recusado com `4xx` não reserva nenhum lugar. **No `503` não dá para saber:** a conexão pode ter caído depois da gravação. Consulte `GET /reservas/{codigo}` ou repita o pedido com o mesmo código.

## Limite de pedidos

Os números estão na [decisão 17](decisoes/017-limite-de-pedidos.md). A recusa traz `Retry-After`, em segundos, e não grava nada. Sem o código anti-CSRF, o pedido recebe `403` e não é contado. `POST /conta/sair` não entra no limite.

As mensagens em inglês são as do Spring. O `413` do login, e o `400` de um formulário de login mal codificado, vêm no formato de erro padrão do Spring Boot, sem `detail`.
