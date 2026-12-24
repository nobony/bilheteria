# 15. Pagamento simulado, na mesma transação da venda

## Contexto

A compra gravava a reserva sem cobrar nada. Faltava o passo do pagamento, sem lidar com dinheiro nem com dados de cartão.

## Decisão

- **Nenhum dado de cartão, em lugar nenhum.** `POST /reservas` leva o campo opcional `pagamento`, que diz o que o cartão de mentira vai responder: `aprova` (o padrão, para as abas abertas antes da mudança) ou `recusa`.
- **Tabela `pagamento`, com o código da compra como chave.** O banco garante uma cobrança por compra, mesmo com o pedido repetido.
- **Venda e pagamento na mesma transação.** Ou os dois são gravados, ou nenhum. Com `recusa`, a resposta é `402`, nada é vendido e o que estava guardado continua guardado, com o mesmo prazo.
- **O valor é a soma dos preços gravados nas reservas,** nunca um número do pedido.
- **Repetir o código não cobra de novo,** mesmo que o pedido repetido diga `recusa`: a compra já está feita.

## Consequências

- Compras de antes desta mudança, as da demonstração e as feitas pela versão anterior durante a atualização não têm pagamento. O ingresso mostra "Sem pagamento registrado".
- "Toda compra tem um pagamento com o valor certo" é garantido pelo Java. O banco garante só que não há dois: uma API invadida grava o valor que quiser.

## Por que um pagamento de verdade não caberia aqui

É a pergunta óbvia: e se fosse um cartão de verdade? A cobrança acontece fora do banco, em um provedor de pagamento, e uma transação do PostgreSQL não desfaz o que o provedor já cobrou. Seria preciso:

1. gravar a compra como **pendente** e segurar os lugares enquanto o provedor responde;
2. mandar ao provedor uma **chave de idempotência**, para uma tentativa repetida não cobrar duas vezes;
3. receber o resultado por **webhook** (o provedor chama a API), porque a resposta direta pode se perder;
4. **conciliar** de tempos em tempos: procurar pagamentos sem venda e vendas sem pagamento, e estornar ou confirmar.

Nada disso foi feito. A simulação existe para mostrar o fluxo da compra, não a integração.

## Alternativas

- **Colunas de pagamento em `reserva`:** uma compra tem várias linhas, e o valor ficaria repetido ou dividido.
- **Formulário com número de cartão falso:** alguém digitaria o número verdadeiro.
- **Sortear a recusa:** não daria para repetir o teste nem a demonstração.
