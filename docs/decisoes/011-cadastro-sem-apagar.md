# 11. Cadastro pela API, sem apagar nada

## Contexto

O administrador passou a cadastrar eventos, salas e sessões. Isso exige dar à API permissões que ela não tinha, e uma API invadida [pode se passar por um administrador](008-papel-da-api-e-migracao-separada.md#o-que-uma-api-invadida-ainda-consegue). O que protege um ingresso vendido, então, não pode depender do Java.

## Decisão

**O que cada coisa permite**

| | Criar | Mudar depois | Tirar |
|---|---|---|---|
| Evento | sim, fora de cartaz | tudo, menos o cartaz desenhado | tirar de cartaz, e volta quando quiser |
| Sala | sim, com os lugares | nada | arquivar: não recebe sessões novas |
| Sessão | sim, no futuro | só o preço | cancelar, só se nada foi vendido |

**Como o banco protege quem já comprou**

- **Permissão por coluna.** A API não tem `UPDATE` no horário, na sala nem no evento de uma sessão, nem no nome de uma sala ou de um lugar. Também não tem `DELETE` em nenhuma tabela do catálogo.
- **O preço e o nome do evento são copiados na compra.** Mudar um deles não muda o ingresso.
- **Sessão vendida não é cancelada.** Toda reserva tem uma coluna `sessao_cancelada` que vale sempre `false`, e uma chave estrangeira exige uma sessão com `cancelada = false`. Cancelar uma sessão com reserva quebraria a ligação, e o PostgreSQL recusa.

**Duas pessoas ao mesmo tempo**

- **Dois administradores:** evento e sessão têm uma `versao`, que cresce a cada mudança. A tela devolve a que leu; se o banco já tem outra, a resposta é `412` e nada é gravado.
- **Cancelar e comprar:** a compra trava a sessão com `for key share`. Quem chega primeiro ganha, e o outro é recusado.
- **Tirar de cartaz e comprar:** a compra que já tinha começado pode terminar. Depois que o administrador recebe a resposta, ninguém mais compra. Não há trava, porque o ingresso continua valendo de qualquer jeito.
- **Mudar o preço e comprar:** a compra leva o preço que a pessoa viu. Se ele mudou, a resposta é `412`.

**Quem mudou o quê** fica em `registro_admin`, gravado na mesma transação da mudança. A API só acrescenta linhas; quem lê é o dono, com [um comando](../../README.md#ver-o-que-os-administradores-mudaram).

## Consequências

- Tirar de cartaz não desfaz venda: o ingresso continua abrindo, e a sessão continua ocupando a sala.
- Errou o dia ou a sala de uma sessão: cancela e cria outra. Se já vendeu, não há o que fazer até existir cancelamento com devolução, na etapa 5. Dá para tirar o evento de cartaz.
- Errou o nome ou o tamanho de uma sala: arquiva e cria outra, com outro nome. A tela mostra o mapa antes de criar.
- Eventos criados por engano ficam na lista "Fora de cartaz".
- Tipo, classificação e cartaz do ingresso são sempre os atuais do evento.
- Em uma API invadida, `registro_admin` pode receber linhas falsas, mas as que existem não somem.

## Alternativas

- **`DELETE` no que nunca foi vendido:** a chave estrangeira protegeria a reserva, mas uma API invadida apagaria toda a programação futura. Cancelar ou tirar de cartaz, o dono do banco desfaz.
- **Editar tudo em uma sessão sem venda:** mais cômodo, mas pede uma regra no banco para cada coluna e uma trava entre a edição e a compra. Sem a permissão, não há o que vigiar.
- **Um gatilho que procura reservas antes de cancelar:** precisa de uma trava explícita, senão não vê a compra que ainda não foi confirmada. A chave estrangeira já trava sozinha.
- **Proibir trocar o nome de um evento vendido:** impediria corrigir um erro de digitação.
- **Travar a linha enquanto alguém edita:** uma aba esquecida prenderia o evento para todo mundo.
- **Função `security definer` para cada ação:** a API não teria permissão em tabela nenhuma, só para chamar as funções. É mais fechado, mas leva as regras para dentro do banco, mais difíceis de testar e de explicar.
