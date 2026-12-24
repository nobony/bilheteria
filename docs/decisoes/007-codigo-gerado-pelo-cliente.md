# 7. Código da compra gerado pelo cliente

## Contexto

A rede pode cair depois que o servidor gravou a compra e antes de a resposta chegar. Quem comprou não sabe se deu certo. Se tenta de novo, recebe `409` por causa da própria compra; se desiste, perde lugares que já são seus.

## Decisão

A tela sorteia o código (UUID) antes de enviar e o manda no pedido. No serviço, dentro da transação:

1. `pg_advisory_xact_lock` põe em fila os pedidos com o mesmo código;
2. se quem pede já tem uma compra com esse código, a API devolve o mesmo código e não grava nada;
3. se o código é da compra de outra pessoa, a API responde `409`, como em um lugar ocupado ([decisão 10](010-contas-e-dono-da-compra.md));
4. se não existe, a compra segue como sempre.

Quando a resposta não chega, a tela consulta `GET /reservas/{codigo}`: se a compra existe, abre o ingresso; se não existe, avisa e deixa tentar de novo com o mesmo código. Sem código no pedido, o servidor sorteia um.

## Consequências

- Repetir o pedido não compra duas vezes, mesmo com as duas cópias chegando juntas.
- A primeira compra gravada é a que vale. Se o pedido repetido trouxer outros lugares ou outro nome, eles são ignorados, e o ingresso mostra o que foi comprado de fato.
- Cada compra faz três consultas a mais ao banco.
- Até a etapa 1, o código era a única chave para ver o ingresso. Agora ele só funciona para a conta que comprou.
- A tela guarda o código na aba (`sessionStorage`) **antes** de enviar, e só o esquece quando a dúvida acaba. Recarregar a página no meio do envio, entrar de novo na conta ou abrir outra sessão não o perde; fechar a aba, sim. Se a compra foi gravada, ela aparece em "Meus ingressos".
- O que está guardado pertence a uma conta. Se outra pessoa entra na mesma aba, ela recebe só os lugares escolhidos, sem o nome nem o código. Se a pessoa sai em outra aba, o nome digitado continua nesta até alguém entrar: para a tela, isso é igual a um acesso que venceu.
- Se a sessão sai de cartaz com uma compra em dúvida, a tela ainda procura a compra antes de avisar.
- Um `4xx` não apaga a dúvida anterior: o primeiro envio ainda pode estar a caminho. As tentativas seguintes usam o mesmo código, e só uma compra é gravada.

## Alternativas

- **Tabela só para os códigos, com chave única:** também funciona, mas é mais uma tabela. A coluna `codigo` de `reserva` não pode ser única, porque uma compra tem várias linhas.
- **Só verificar se o código existe, sem a fila:** dois pedidos juntos poderiam ouvir "não existe" e gravar os dois. O teste `mesmoCodigoEnviadoJuntoViraUmaCompraSo` falha sem a fila.
- **Olhar no mapa se os lugares ficaram ocupados:** não diz quem os ocupou.
