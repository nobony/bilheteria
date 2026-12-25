# Etapa 9: 500 pessoas ao mesmo tempo, em k6

Situação: concluída em 24/12/2026.

## Problema

As medições anteriores mandavam pedidos soltos, por segundo. Faltava saber o que acontece com 500 pessoas fazendo o caminho inteiro (entrar, olhar o mapa, guardar, pagar, cancelar), se todas disputarem a mesma sala, e se o banco cair no meio.

## O que mudou

No site, nada: nenhuma meta falhou. Entrou a pasta [`carga/`](../../carga/README.md), com os roteiros, um comando que faz tudo, a conferência do banco em SQL e os resultados. Os scripts de [`medicoes/redis`](../../medicoes/redis/README.md) ganharam só a proteção contra apagar o pod errado.

## Metas, escritas antes de medir

Deviam valer nas três rodadas de A (dia normal) e de B (abertura de vendas, que inclui os 500 logins juntos). D (limites de verdade) e E (caos) têm uma rodada cada. Os cenários C (corrida) e F (API morta) entraram depois, por causa da revisão, e neles o p95 não é meta.

Quinhentas pessoas conectadas não são 500 pedidos no mesmo instante: com as pausas, A faz em média uns 115 pedidos por segundo (27 mil em 236 s). O mesmo instante é o C.

| Meta | A, três rodadas | B, três rodadas | Resultado |
|---|---|---|---|
| 1. Nenhum lugar vendido duas vezes, compra pela metade, pagamento sem ingresso ou ingresso sem pagamento | 0, 0, 0 | 0, 0, 0 | passou, também em D e E |
| 2. Nenhum 5xx e nenhum corpo inesperado | 0, 0, 0 | 0, 0, 0 | passou. 409 de lugar tomado, contado à parte: 234, 199, 233 em A e 1029, 943, 1058 em B |
| 3. p95 das rotas de leitura até 300 ms (a pior rota de cada rodada) | 20, 18, 19 ms | 22, 23, 24 ms | passou |
| 3. p95 de entrar até 1000 ms | 102, 100, 136 ms | 117, 118, 131 ms | passou |
| 3. p95 de guardar até 1000 ms | 23, 22, 22 ms | 28, 24, 35 ms | passou |
| 3. p95 de comprar até 1000 ms | 26, 25, 23 ms | 73, 29, 45 ms | passou |
| 4. Todo 201 está no banco, com os mesmos lugares e a mesma conta, e toda compra do banco teve um 201 | 533, 558, 515 compras | 69, 83, 73 compras | passou |

Soltar e cancelar não estavam na meta: o p95 deles ficou em até 23 ms em A.

B terminou com a sala cheia nas três rodadas: os 128 lugares vendidos, nenhum repetido.

## Os outros cenários

**C, a corrida (três rodadas).** As 500 pedem os mesmos 4 lugares no mesmo instante, primeiro comprando direto, sem guardar, e depois guardando outros 4. Em A e B a disputa acontece no guardar, e a compra nunca recebeu `409`; aqui ela é posta à prova.

| Em cada uma das três rodadas | Resultado |
|---|---|
| Compra direta | 1 aceita, 499 com `409`, nenhum `5xx` |
| Guardar | 1 aceito, 499 com `409`, nenhum `5xx` |
| No banco | 4 lugares vendidos, 4 guardados, por uma só conta |
| p95 de comprar | 2,1 a 2,6 s |
| p95 de guardar | 0,7 s |

Ninguém vendeu duas vezes, mas neste caso extremo a resposta da compra passou de 1 segundo. O maior tempo foi 2,6 s; o prazo para a API obter uma conexão com o banco é 5 s.

**D, limites de verdade, todos no mesmo endereço (uma rodada curta).** 400 dos 500 logins e 5.197 dos 10.278 pedidos receberam `429`. É o [limite](../decisoes/017-limite-de-pedidos.md) fazendo o que foi desenhado para fazer, e mostra por que A, B e E o aumentam: nesta instalação todos chegam com o mesmo endereço. Nenhum 5xx, e o banco continuou certo.

**E, caos durante o dia normal (uma rodada).**

| | Banco congelado | Banco reiniciado |
|---|---|---|
| Tempo fora | 11,6 s (10 s de pausa, mais o comando) | 1,9 s |
| Respostas `503` | 229 | 7 |
| Outro erro (500, sem resposta, corpo estranho) | 0 | 0 |
| Última resposta errada, depois de o banco voltar | nenhuma depois | nenhuma depois |
| Última resposta de mais de 2 s | 0,8 s depois | nenhuma depois |

Enquanto o banco estava congelado, houve pedidos que esperaram 5 s (o prazo para obter uma conexão) ou 10 s (o prazo da resposta) antes do `503`. Por isso, nesta rodada, o p95 de comprar foi de 4,1 s: a meta 3 não vale para E. 29 compras ficaram em dúvida (algum envio sem resposta certa). Nenhuma compra ficou no banco sem um `201`, e a conferência não achou pagamento sem ingresso nem valor errado.

**F, API morta durante o dia normal (uma rodada).** A API foi morta duas vezes, e o primeiro envio de cada compra desistia em 11 ms, para a resposta se perder.

| Afirmação | Resultado |
|---|---|
| Tempo até a API responder de novo | 9,7 s e 9,4 s |
| Compras no banco, todas com `201` no fim | 282 |
| Compras em dúvida | 204 |
| Achadas gravadas depois de perder a resposta | 131 |
| Venda dupla, compra pela metade, cobrança sem ingresso | 0 |
| `5xx` e corpo inesperado | 0; o que faltou foi resposta, com a API fora |

A revisão tinha feito o mesmo antes, uma vez, com o prazo de 11 ms na compra: 146 envios em dúvida, 12 compras gravadas sem `201`, e o banco certo.

## Quanto da máquina foi usado

| Cenário | Processadores da API | do banco | do k6 | Pico de memória da API | Conexões ativas com o banco (máximo visto, de 10) |
|---|---|---|---|---|---|
| A | 0,50 a 0,55 | 0,23 a 0,25 | 0,14 a 0,15 | 406 a 443 MiB | 2 a 3 |
| B | 1,7 a 1,8 | 0,31 a 0,32 | 0,26 a 0,27 | 524 a 534 MiB | 3, 8 e 9 |

Médias do começo ao fim de cada rodada. As conexões são o maior valor de amostras a cada 3 s: em B chegou a 8 e 9 em duas rodadas, mas não se sabe em que momento. Nenhum pedido falhou por isso, e é o primeiro lugar a olhar se a carga crescer. O ponto em que o site quebra não foi procurado nesta etapa.

## Decisões

Nenhuma nova que custe caro desfazer.

## O que as verificações acharam

| Achado | Quem achou | Gravidade | Situação |
|---|---|---|---|
| `carga/rodar.sh` com `POD=bilheteria` apagaria o pod e o volume `bilheteria-dados` de verdade, na limpeza. Os scripts de `medicoes/redis` tinham o mesmo risco, e `TRABALHO` de fora ia para um `rm -rf` | revisão | bloqueava | o nome precisa começar com `tmpclaude-`, o que já existe não é tocado, só se apaga o que o script criou e a pasta não se escolhe. Provado com um `podman` falso |
| Nenhum cenário fazia a compra disputar um lugar: a compra nunca recebia `409` | revisão | lacuna | cenário C |
| A API morta no meio não era testada | revisão | lacuna | cenário F |
| A conferência não olhava preço do ingresso, conta do pagamento nem sala do lugar | revisão | lacuna | três `falha_` novas, cada uma acusando na prova |
| O comando terminava com código 0 mesmo com uma conferência falhando | revisão | lacuna | código 1 e um resumo por meta |
| Duas frases sem prova: as conexões "quase acabaram" na sala cheia, e "as 29 terminaram em 201" | revisão | baixa | reescritas com o que os arquivos mostram |
| "500 pessoas" podia ser lido como 500 pedidos no mesmo instante | revisão | baixa | dito aqui e no README |

A conferência **não** olha se alguém comprou um lugar guardado por outra pessoa: os registros não bastam para saber com certeza. Nos `testar-imagem.sh` e `testar-telas.sh` não havia o mesmo risco: eles param ao tentar criar um pod que já existe, antes de armar a limpeza, e nada foi mudado.

## Provas

Medido em 24/12/2026, em um AMD Ryzen 7 7735HS (16 processadores e 6,6 GiB de memória no WSL2), Fedora, Podman 6.2.1, com o k6, a API, o banco e o site do dono na mesma máquina.

| Afirmação | Como repetir |
|---|---|
| Todos os números acima, menos o da revisão no F | `bash carga/rodar.sh IMAGEM`; os medidos estão em [`carga/resultados`](../../carga/resultados), em `rotas.csv`, `conferencia.csv`, `maquina.csv` e `caos.csv` |
| Os scripts recusam o pod de verdade | medido uma vez, com um `podman` falso no `PATH`, que só anota os argumentos: com `POD=bilheteria`, nenhum comando chegou a ele |
| A conferência acusa venda dupla e os outros estragos | rodada `P`: [`prova.csv`](../../carga/resultados/prova.csv) mostra cada `falha_` diferente de zero depois de [`provar.sql`](../../carga/provar.sql) |

A, B, D e E foram medidos em três chamadas, com `MANTER=1` (`A1 A2 A3`, depois `B1 B2 B3 P`, depois `D1 E1`), antes das correções. Elas não mudaram o roteiro de A, B, D e E nem o site, só a conferência, e por isso A e B não foram repetidos três vezes: as três `falha_` novas rodaram em uma rodada de cada, não nas publicadas.

Depois das correções, uma chamada só, `A1 B1 P C1 C2 C3 F1`, terminou com código 0 e apagou tudo; dela vêm os números de C e o `prova.csv`. As linhas de A1 e B1 dessa chamada não foram guardadas. O F foi rodado de novo sozinho, porque a contagem do `caos.csv` misturava os pedidos abandonados de propósito; os números de F são dessa segunda vez.

Na conferência final, quem não escreveu nem corrigiu tentou quatro nomes perigosos nos três scripts que criam ou apagam pods, com um `podman` falso: nenhum comando chegou a ele. Uma falha plantada na conferência fez o comando sair com código 1. E os scripts da etapa 7 rodaram de verdade, do preparo à limpeza, com a proteção nova.

## O que não deu certo

- No primeiro ensaio, com 20 pessoas, o roteiro procurava o elemento errado na página inicial e contou todas as aberturas do site como erro. Corrigido antes de medir.
- Na rodada A1, o registro tem uma linha de "request timeout" no mapa. Ela é do instante em que o k6 encerrou a rodada, com o pedido no meio: não entrou na contagem, e não há resposta demorada anotada. A2 e A3 não tiveram nenhuma.
- A primeira versão apagava o que tivesse o nome pedido, inclusive a instalação de verdade.
- O cenário P agora depende de compras de vários lugares deixadas por A ou B: logo depois de C, ele falha, porque lá só há uma compra. Por isso vem antes.
- Na primeira versão do F, o `caos.csv` dizia que ainda havia respostas erradas 20 s depois de a API voltar. O arquivo não dizia se eram os pedidos abandonados em 11 ms; a contagem passou a marcá-los, e a rodada seguinte não teve nenhuma depois.

## O que ficou de fora

- Um ensaio na CI: o menor levou 157 s, e não confere nada que os testes atuais não confiram.
- O ponto de quebra, uma rodada longa (horas) e mais de uma cópia da API.
- Rede de verdade, HTTPS e navegador: o k6 fala direto com a API, dentro do pod.
- D, E e F têm uma rodada só.
