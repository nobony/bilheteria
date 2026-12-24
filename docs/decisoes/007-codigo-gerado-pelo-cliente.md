# 7. Código da compra gerado pelo cliente

## Contexto

A rede pode cair depois que o servidor gravou a compra e antes de a resposta chegar. Quem comprou não sabe se deu certo. Se tenta de novo, recebe `409` por causa da própria compra; se desiste, perde lugares que já são seus.

## Decisão

A tela sorteia o código (UUID) antes de enviar e o manda no pedido. No serviço, dentro da transação:

1. `pg_advisory_xact_lock` põe em fila os pedidos com o mesmo código;
2. se já existe compra com esse código, a API devolve o mesmo código e não grava nada;
3. se não existe, a compra segue como sempre.

Quando a resposta não chega, a tela consulta `GET /reservas/{codigo}`: se a compra existe, abre o ingresso; se não existe, avisa e deixa tentar de novo com o mesmo código. Sem código no pedido, o servidor sorteia um.

## Consequências

- Repetir o pedido não compra duas vezes, mesmo com as duas cópias chegando juntas.
- A primeira compra gravada é a que vale. Se o pedido repetido trouxer outros lugares ou outro nome, eles são ignorados, e o ingresso mostra o que foi comprado de fato.
- Cada compra faz duas consultas a mais ao banco.
- O código continua sendo a única chave para ver o ingresso. São 122 bits sorteados, então não dá para adivinhar.
- Se a pessoa fecha a página antes de a dúvida se resolver, o código se perde.

## Alternativas

- **Tabela só para os códigos, com chave única:** também funciona, mas é mais uma tabela. A coluna `codigo` de `reserva` não pode ser única, porque uma compra tem várias linhas.
- **Só verificar se o código existe, sem a fila:** dois pedidos juntos poderiam ouvir "não existe" e gravar os dois. O teste `mesmoCodigoEnviadoJuntoViraUmaCompraSo` falha sem a fila.
- **Olhar no mapa se os lugares ficaram ocupados:** não diz quem os ocupou.
