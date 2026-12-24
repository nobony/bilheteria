# 14. Reserva temporária do assento

## Contexto

Marcar um lugar no mapa não o segurava. A pessoa escolhia, entrava na conta, escrevia o nome e só na confirmação descobria que outra tinha comprado antes. Guardar o lugar por alguns minutos resolve, mas não pode enfraquecer a [decisão 1](001-unicidade-no-banco.md) nem deixar lugares presos para sempre.

## Decisão

- **Tabela própria, `reserva_temporaria`,** com chave primária `(sessao_id, assento_id)`, quem guardou e até quando. `reserva` continua só com o que foi vendido.
- **Uma por pessoa,** de 1 a 6 lugares de uma sessão, por 10 minutos (`bilheteria.reserva-temporaria.prazo`). Guardar de novo substitui. Na mesma sessão o prazo original continua.
- **Sem limpeza agendada.** Linha vencida vale como livre em toda consulta, e quem quiser o lugar a toma com `insert ... on conflict do update ... where` vencida ou da própria pessoa. A hora é sempre a do banco.
- **A compra passa pelo mesmo caminho,** na mesma transação: guarda, vende e apaga a guarda. Não é preciso ter guardado antes.
- **Venda que termina no meio:** depois de guardar, um comando separado confere se algum lugar já foi vendido. Em `READ COMMITTED`, ele enxerga a venda que o `insert` esperou.
- **Pedidos da mesma pessoa fazem fila** (`pg_advisory_xact_lock` com dois números, que não se confunde com a trava do código da compra). Na compra, primeiro a trava do código, depois a da pessoa.

Três cuidados contra *deadlock*:

1. **Um comando por lugar, em ordem de `id`, parando no primeiro que falhar.** O `ON CONFLICT DO UPDATE` trava a linha em conflito [mesmo quando o `WHERE` recusa](https://www.postgresql.org/docs/18/sql-insert.html). Com todos os lugares em um comando, quem era recusado num lugar seguia esperando o próximo sem soltar o primeiro, e quem tinha o próximo, ao soltar o primeiro, fechava o círculo.
2. **Primeiro guarda os novos, depois solta os antigos.**
3. **Só apaga linhas que ainda não venceram.** Uma vencida pode estar sendo tomada por outra pessoa.

## Consequências

- Esta decisão não mexe nas permissões dos ingressos. A API só apaga em `reserva_temporaria` e nas tabelas de acesso.
- A tabela guarda linhas vencidas, no máximo uma por lugar de cada sessão.
- Toda consulta nova à tabela precisa de `expira_em > now()`.
- Guardar seis lugares são seis comandos.
- O preço não é congelado: se mudar, a compra responde `412`, como antes.
- Uma API da versão anterior, durante a atualização, ignora o que está guardado. A venda dupla continua impossível.
- Dá para segurar lugares sem comprar: veja os [limites atuais](../../README.md#limites-atuais).

## Alternativas

- **Coluna de situação em `reserva`** (guardada ou vendida): a API passaria a precisar de `update` e `delete` na tabela dos ingressos, que hoje não tem `delete` e só altera a data do [cancelamento](016-cancelamento-sem-apagar.md).
- **Limpeza agendada:** mais uma peça para falhar, e entre uma passada e outra o lugar vencido ainda pareceria ocupado.
- **Redis com TTL:** um serviço a mais para operar, e a guarda e a venda deixariam de caber na mesma transação.
- **Um `advisory lock` por assento:** a trava de transação dura só um pedido, e a guarda precisa durar minutos.
