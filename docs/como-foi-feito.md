# Como foi feito

Este projeto foi feito por Pedro com ajuda de inteligência artificial. Esta página diz quem fez o quê.

## A divisão do trabalho

**Primeira parte, com a IA como orientadora.** Pedro definiu o objetivo, a regra central, as tecnologias, a ordem e os critérios de pronto. Montou o ambiente, fez o primeiro rascunho das tabelas e executou cada passo na própria máquina, do banco ao primeiro playbook. A maior parte do código dessa fase foi sugerida pela IA e explicada passo a passo.

**Segunda parte, com agentes de IA.** Pedro pediu as telas e a ampliação do projeto e definiu as condições: visual de cinema e teatro, tudo documentado, revisão pelos critérios de [um artigo que ele escolheu](https://www.swevidence.com/como-fazer-um-bom-code-review/), testes de segurança, fuzzing e engenharia do caos. A regra principal foi dele: **quem revisa nunca é quem escreveu o código.** Os agentes escreveram o código, as telas e a documentação dessa fase. Pedro colocou a versão no ar, enviou ao GitHub e configurou as proteções do repositório.

## Os papéis

| Papel | O que faz | O que não pode |
|---|---|---|
| Coordenação | Divide o trabalho, junta as entregas e decide o que volta | Aprovar sozinha o que escreveu |
| Autor | Escreve código, testes e documentação | Revisar o próprio trabalho |
| Revisor | Procura falhas e prova cada problema grave | Alterar o código |
| Segurança | Tenta burlar a aplicação, em cópias | Alterar o código |
| Correção | Resolve o que foi confirmado | Dar o achado como resolvido |
| Conferência | Verifica cada correção e procura o que ela quebrou | Ter feito a correção |

Os testes rodam em containers temporários. O ambiente em uso não é tocado.

## O que essa separação pegou

- **Documentação que contradizia o código.** A API mudou depois que o README foi escrito, e ninguém atualizou o texto. Os testes passavam; o revisor viu.
- **A tela que culpava outra pessoa.** Se a conexão caísse logo após a compra, a tela dizia que alguém tinha reservado antes, quando a compra era do próprio cliente. Virou a [decisão 7](decisoes/007-codigo-gerado-pelo-cliente.md).
- **Evento não publicado à venda.** Revisor e segurança acharam o mesmo problema, separadamente.
- **Conexão congelada que não se recuperava.** Só apareceu com a engenharia do caos.

A lista completa está no [registro da base](etapas/00-base.md).

## O que deu errado no próprio processo

- **O revisor errou a gravidade de um achado.** Classificou como bloqueio o navegador ficar preso no site antigo. Ao testar com a imagem de verdade, viu que o problema dependia da versão do Maven usada para construir, corrigiu o próprio relatório e rebaixou o achado. A correção foi feita mesmo assim, por ser pequena.
- **Um teste prometia mais do que provava.** O teste de lugares em comum continua passando se a ordem dos lugares for trocada, então ele não protege contra *deadlock*.
- **Os primeiros scripts de carga, fuzzing e caos não foram guardados.** Aqueles números estão registrados, mas não podem ser repetidos com um comando. A carga e o caos com roteiro guardado só vieram depois, em [`medicoes/`](../medicoes/redis/README.md) e [`carga/`](../carga/README.md).

## O que este processo não prova

Revisor e autor são agentes de IA e podem ter os mesmos pontos cegos. Passar por essas etapas reduz erros, não prova que eles não existem. O que ainda falta está nos [limites atuais](../README.md#limites-atuais).
