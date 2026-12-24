# Etapa 3: administração

Situação: **concluída** em 24/12/2026. As correções foram conferidas por quem não as escreveu, com uma rodada mais curta que a das etapas anteriores.

## Problema

Só a programação fictícia existia. Para criar um filme, uma sala ou uma sessão, era preciso escrever SQL como dono do banco.

## O que mudou

- O administrador tem a **cabine** (`/cabine`): cria eventos, salas com os lugares e sessões, muda preços, publica e tira de cartaz.
- Quem já comprou não é afetado: o ingresso continua abrindo, com o mesmo nome, horário, sala, lugar e preço. Quem garante é o banco, e não o Java.
- Duas sessões não cabem na mesma sala ao mesmo tempo, com 15 minutos de intervalo.
- Quem está comprando não paga um preço que não viu.
- Evento novo ganha um cartaz tipográfico, feito com o próprio nome.
- O playbook não desfaz o que o administrador mudou.

## Decisões

- [Cadastro pela API, sem apagar nada](../decisoes/011-cadastro-sem-apagar.md)
- [Sessões que não se sobrepõem na mesma sala](../decisoes/012-sala-sem-sobreposicao.md)
- [A demonstração não desfaz o que o administrador mudou](../decisoes/013-demonstracao-nao-desfaz.md)
- Atualizada: [o que uma API invadida ainda consegue](../decisoes/008-papel-da-api-e-migracao-separada.md#o-que-uma-api-invadida-ainda-consegue)

## O que as verificações acharam

| Achado | Quem achou | Gravidade | Situação |
|---|---|---|---|
| Um comando com CTE criava a sessão antes do evento, e ela ficava fora da regra de sobreposição | segurança | média | corrigido: o gatilho recusa evento inexistente |
| Compra feita pela API anterior durante a atualização ficava sem o nome do evento, e o ingresso passava a mudar de nome | revisão; a segurança também apontou | bloqueia | corrigido: o banco copia o nome |
| A API escolhia o `id` da reserva e podia travar vendas | segurança | baixa | corrigido: `insert` por coluna |
| O `412` da compra revelava o preço de sessão não publicada | segurança | baixa | corrigido |
| Nome comprido sem espaços alargava a página no celular | segurança | baixa | corrigido |
| Sessão que saiu de venda escondia a compra em dúvida | revisão | sugestão | corrigido |
| Textos e recarga da cabine depois de `412` e `404` | revisão | sugestão | corrigido |

**Não verificado:** sabotagens no código, falha no meio da `V5`, a cabine com duas janelas e por teclado na revisão, criação em massa sem limite e nome com o caractere invisível U+3164.

## Provas

| Afirmação | Como repetir |
|---|---|
| Visitante e cliente são barrados em todas as rotas de `/admin` | `./mvnw test`, teste `AdministracaoTest` |
| O ingresso vendido não muda, e sessão vendida não é cancelada | `./mvnw test`, testes `AdministracaoTest` e `PermissoesDaApiTest` |
| Sessões não se sobrepõem, nem criadas juntas; vender e cancelar juntos nunca acontecem os dois | `./mvnw test`, teste `AdministracaoConcorrenteTest` |
| A migração aceita um banco com sessões já sobrepostas | `./mvnw test`, teste `MigracaoDeBancoAntigoTest` |
| O playbook não desfaz mudanças do administrador | `./mvnw test`, teste `ProgramacaoDemoTest`, e `scripts/testar-imagem.sh` |

**Medido pelo autor em 24/12/2026, em ambiente temporário e antes da revisão. Não é repetível, porque os scripts não foram guardados.**

| Experimento | Resultado |
|---|---|
| Playbook do zero e de novo | Segunda execução com `changed=0` |
| Atualização direto da `a9345ed`, com uma compra, um evento só com nome e duas sessões sobrepostas | Nenhuma das 1.044 reservas nem das 55 sessões alterada nas colunas que já existiam. Segunda execução com `changed=0` e 18 consultas seguidas sem resposta, uma a cada meio segundo ou mais |
| Fluxo no navegador, com o relógio dele no fuso de Tóquio: criar sala, evento e sessão, publicar, comprar com outra conta, mudar o preço no meio, tentar cancelar a vendida, editar em duas janelas, tirar de cartaz | Tudo como esperado, sem violação de CSP. A sessão das 20h apareceu às 20h |
| As telas novas e as do público em 320, 375 e 1280 px | Nenhuma transborda para o lado |

**Medido nas verificações em 24/12/2026, antes das correções. Os scripts não foram guardados.**

| Experimento | Resultado |
|---|---|
| Atualização a partir da `a9345ed` | Nenhuma das 1.044 reservas e das 55 sessões alterada. Segunda execução com `changed=0` |
| 60 rodadas de compras com mudança de preço, de duração e cancelamento | 126 vendas e 5 cancelamentos. Nenhuma venda duplicada, partida ou em sessão cancelada |
| 16 sessões sobrepostas criadas juntas | 1 aceita |
| 22 roteiros de navegador | 21 passaram de primeira. O que falhou passou nas 3 repetições, sem causa encontrada |

## O que não deu certo

- **Copiar a duração com `on update cascade`** foi a primeira ideia para a regra das salas. Mudaria também as sessões passadas, e uma delas poderia impedir para sempre a correção da duração.
- **O primeiro cartaz tipográfico** deixava palavras como "de" sozinhas em uma linha enorme, e depois passou a repetir demais o título. A versão atual junta as palavras curtas à seguinte e só repete quando melhora o encaixe.
- **O passo novo de `testar-imagem.sh` acusou uma falha que era dele:** os cookies estavam no container da API que tinha acabado de ser trocado.

## O que ficou de fora

- Cancelar uma sessão vendida, com devolução: etapa 5.
- Editar dia, hora e sala, repetir uma sessão em vários dias de uma vez, apagar rascunhos e enviar imagem de cartaz: [limites atuais](../../README.md#limites-atuais).
- Tela para ler o registro de mudanças: hoje é [um comando](../../README.md#ver-o-que-os-administradores-mudaram).
- Testes automáticos das telas: etapa 8.
