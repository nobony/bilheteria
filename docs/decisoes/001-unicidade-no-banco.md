# 1. Unicidade garantida pelo banco

## Contexto

Dois pedidos para o mesmo lugar podem chegar juntos. Se a API consulta "está livre?" e depois grava, os dois podem ouvir "sim" antes de qualquer um gravar.

## Decisão

A tabela `reserva` tem o índice único `reserva_assento_unico` em `(sessao_id, assento_id)`, que desde a [decisão 16](016-cancelamento-sem-apagar.md) vale só para as reservas não canceladas. A API grava direto, sem consultar antes, e transforma a recusa do banco em `409 Conflict`.

## Consequências

- A regra vale mesmo com várias cópias da API, porque todas usam o mesmo banco.
- Quem perde a disputa só descobre ao confirmar.
- O teste com 50 pedidos simultâneos grava 1 reserva. Sem a restrição, o mesmo teste gravou 50.

## Alternativas

- **Consultar antes de gravar:** não resolve, pelo motivo acima.
- **`synchronized` no Java:** só funciona com uma cópia da API.
- **`SELECT ... FOR UPDATE` no assento:** funciona, mas exige mais um comando e depende de ninguém esquecer de usá-lo.
