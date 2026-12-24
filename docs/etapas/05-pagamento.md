# Etapa 5: pagamento simulado, cancelamento e histórico

Situação: **concluída** em 24/12/2026. Quem conferiu as correções não as escreveu: leu a diferença e repetiu os testes, a instalação e a atualização.

## Problema

Confirmar gravava a reserva sem cobrar, ninguém conseguia desistir e uma sessão vendida não podia ser cancelada. O ingresso não contava o que tinha acontecido com a compra.

## O que mudou

- Na confirmação, a pessoa escolhe um cartão que aprova ou um sem limite, e clica em "Pagar". Na recusa, os lugares continuam guardados.
- O ingresso mostra quando foi comprado, o pagamento, o cancelamento e a devolução. "Meus ingressos" separa os próximos dos passados e cancelados.
- O comprador cancela a compra inteira antes da sessão. O administrador cancela uma sessão vendida devolvendo tudo.
- Nada é apagado: o ingresso cancelado continua abrindo, carimbado.

## Decisões

- [Pagamento simulado](../decisoes/015-pagamento-simulado.md)
- [Cancelar não apaga](../decisoes/016-cancelamento-sem-apagar.md)

## O que as verificações acharam

| Achado | Quem achou | Gravidade | Situação |
|---|---|---|---|
| Comprar e cancelar em laço enche o banco | segurança | média | limite de 10 cancelamentos por conta em 24 horas; com várias contas continua ([limites](../../README.md#limites-atuais)) |
| Uma API invadida cancelava reserva de sessão que já começou | segurança | baixa | o gatilho da V7 recusa |
| O histórico saía branco no papel branco | revisão | SUGGESTION | cor corrigida na impressão |
| O carimbo cobria horário, data e sala | revisão | SUGGESTION | carimbo acima do nome do evento |
| Sessão começando com a confirmação aberta escondia o motivo da recusa | revisão | SUGGESTION | a mensagem fica |
| A opção de cartão voltava para "aprova" depois de recarregar ou entrar de novo | revisão | SUGGESTION | guardada no rascunho da aba |
| "Voltar" perdia o foco, e a confirmação abria no botão que cancela | revisão | NIT | foco na pergunta; "Voltar" o devolve |
| Comentário na função errada | revisão | NIT | movido |
| Nenhum teste via cancelamento pela metade nem "vendidos" contando cancelados | revisão | SUGGESTION | dois testes novos |
| Três travas podem sair sem nenhum teste falhar | revisão | QUESTION | registrado na [decisão 16](../decisoes/016-cancelamento-sem-apagar.md) |
| Uma API invadida grava pagamento sem venda ou estorno sem cancelamento | segurança | baixa | [limite](../../README.md#limites-atuais) |

## Provas

| Afirmação | Como repetir |
|---|---|
| As regras, as disputas, as permissões e a migração com vendas passam | `./mvnw test`: 260 testes sem falha em 24/12/2026 |
| As telas compilam | `cd web && npm ci && npm run build` |

Os testes novos falham quando a proteção é retirada (conferido em 24/12/2026, em uma cópia): o `@Transactional` do cancelamento, o filtro de "vendidos", a fila por pessoa, a exclusão das sessões canceladas na contagem e a regra do horário no gatilho.

**Medido uma vez em 24/12/2026, com roteiros que não estão no repositório** (antes das correções):

- Caos de 55 s, com 24 compradores e um administrador, 79 conexões derrubadas e o banco reiniciado uma vez: 1.090 compras aceitas, 22 sessões canceladas com devolução, 45 respostas `503`, nenhum `500`, nenhum lugar vendido em dobro, nenhuma compra parcial, nenhum pagamento faltando ou com valor errado, nenhum *deadlock*.
- Abuso, antes do limite: 606 ciclos de comprar e cancelar em 25 s por uma conta.
- Sabotagem: 16 proteções retiradas, 11 percebidas. Dos 5 casos que passaram, 2 ganharam teste e 3 são os da [decisão 16](../decisoes/016-cancelamento-sem-apagar.md).
- Atualização direto da `a9345ed`: nenhuma de 1.044 reservas e nenhuma de 55 sessões alteradas; segunda execução do playbook com `changed=0`. Instalação do zero: `changed=8` e depois `0`. `testar-imagem.sh` passou. Repetido depois das correções, com o mesmo resultado.

Depois das correções, as telas mudadas foram abertas no Edge contra a API anterior a elas, com o `429` simulado na resposta.

## O que não deu certo

- A primeira versão do teste de cancelamentos simultâneos passava mesmo sem a fila por pessoa: os pedidos não chegavam a se cruzar. Agora ele segura a tabela `pagamento` até todos estarem esperando.

## O que ficou de fora

- Não verificado: leitor de tela real, papel ou PDF real, outros navegadores além do Edge, a API antiga vendendo durante a V7 e o acesso vencido por tempo.
- Nenhum teste passa 24 horas para ver o limite de cancelamentos voltar.
- As capturas em `docs/imagens` são da versão anterior.
- **Para a etapa 10:** voltar à versão anterior depois de um cancelamento mostra o ingresso cancelado como válido.
- Os [limites atuais](../../README.md#limites-atuais).
