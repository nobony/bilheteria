# 2. Vários lugares em um só INSERT

## Contexto

Quem compra quatro lugares quer os quatro. Ficar com três porque o último foi vendido é pior do que não comprar.

## Decisão

`ReservaRepository.reservar` grava todos os lugares com um `INSERT ... SELECT`. O próprio `SELECT` confere se o evento está publicado, se a sessão ainda não começou nem foi cancelada, se o preço é o que a pessoa viu e se os lugares são da sala dela. O método do serviço é `@Transactional` e compara o total gravado com o total pedido.

## Consequências

- Se um lugar já foi vendido, o comando inteiro falha e nada é gravado (`409`).
- Se um lugar não existe ou é de outra sala, ou se o evento não está publicado, o total não bate, a exceção desfaz a transação (`404`, ou `412` se o preço mudou).
- A resposta não diz qual lugar causou a recusa.
- Os lugares são gravados em ordem de `id`, para duas compras não travarem uma à outra.

## Alternativas

- **Um INSERT por lugar, na mesma transação:** também desfaz tudo, mas faz uma ida ao banco por lugar.
- **`ON CONFLICT DO NOTHING`:** evitaria a exceção, mas a API teria de descobrir se faltou lugar por estar vendido ou por não existir.
