# Testes

## O que é automático

Roda com `./mvnw test` e na CI, a cada push na `main` e em cada pull request.

| Teste | O que garante |
|---|---|
| `ReservaConcorrenteTest` | 50 pedidos juntos para o mesmo lugar: um `201` e 49 `409`. 50 compras de 3 lugares disputando 8: só `201` ou `409`, nenhuma pela metade, nenhum lugar repetido. Pedidos juntos com o mesmo código: uma compra só |
| `CompraTest` | As regras da compra: tudo ou nada, preço do dia, sessão que já começou, lugar de outra sala, evento não publicado e pedido repetido |
| `ContratoHttpTest` | As respostas da API a pedidos fora da regra: sete lugares, nome vazio ou com caractere invisível, sessão inexistente, `Accept` errado e corpo grande |
| `ProgramacaoDemoTest` | Rodar `demo.sql` duas vezes não duplica nada |

A CI também verifica os tipos e constrói as telas, confere o Ansible e constrói a imagem. **As telas não têm teste automático**: foram conferidas à mão no navegador.

## O que foi experimento pontual

Feitos uma vez, em 24/12/2026, **antes das correções que eles motivaram**. Os scripts não foram guardados, então estes números não podem ser reproduzidos com um comando do repositório.

| Experimento | Resultado |
|---|---|
| 3.120 compras de 4 lugares, disputando 14 lugares por sessão em 52 sessões | 135 aceitas e 2.985 recusadas. Nenhuma venda dupla, compra parcial ou erro interno |
| 12.000 pedidos aleatórios à API | 40 respostas `500`, das quais 39 por caractere nulo no nome |
| Banco morto e religado após 5 s | A API voltou a responder em cerca de 10 s |
| Conexão com o banco congelada | A API não se recuperava. Motivou o `socketTimeout` |
| Limite de memória do container da API | Com 160 MB não sobe, com 192 MB cai sob carga, com 256 MB aguentou |
