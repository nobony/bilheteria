# Teste de carga: 500 pessoas ao mesmo tempo

A pergunta: com 500 pessoas usando o site juntas, ele aguenta, e nunca vende o mesmo lugar duas vezes? Os resultados e o que eles querem dizer estão no [registro da etapa 9](../docs/etapas/09-carga.md). Aqui fica como repetir e como ler.

## Como repetir

Em Linux com Podman, `python3` e uns 4 GB de memória livre, na raiz do repositório:

```bash
podman build -t bilheteria-api .
bash carga/rodar.sh localhost/bilheteria-api                # tudo: uns 30 minutos
bash carga/rodar.sh localhost/bilheteria-api A1 B1 P C1     # só algumas rodadas
```

Um ensaio de uns 3 minutos, para ver se o roteiro funciona:

```bash
PESSOAS=20 DURACAO=40 SUBIDA=5 ENTRADA=5 RESULTADOS=/tmp/ensaio bash carga/rodar.sh localhost/bilheteria-api A1 B1 P C1
```

O script cria um pod próprio (`tmpclaude-e9-carga`), sem publicar porta, com um banco novo, a programação da demonstração, 500 contas e umas 3.000 compras delas (o mesmo [`dados.sql`](../medicoes/redis/dados.sql) da etapa 7). No fim apaga o pod, o volume e as senhas sorteadas; com `MANTER=1`, deixa tudo para investigar, e a execução seguinte reaproveita. Nada toca na instalação de verdade: o nome precisa começar com `tmpclaude-` (variável `POD`), o script para se o pod, o volume ou a pasta já existirem sem a marca de uma execução com `MANTER=1`, e só apaga o que ele criou. Para recomeçar depois de uma execução morta à força, apague à mão `tmpclaude-e9-carga`: o pod, o volume `tmpclaude-e9-carga-dados` e a pasta `~/.cache/tmpclaude-e9-carga`. O k6 (versão 2.4.0) roda em um container, dentro do pod.

No fim sai um resumo, uma linha por meta. O comando termina com código 1 se alguma `falha_` não for zero, se houver 5xx fora do caos, um corpo inesperado, nenhuma compra, um número errado na corrida ou uma conferência que não acusa na prova. Uma rodada em que o k6 nem termina para o script na hora. O p95 aparece no resumo, mas **não** muda o código de saída: depende da máquina.

Repetir o comando **acrescenta** linhas aos arquivos de `resultados/`. Para uma medição nova, apague-os antes ou use `RESULTADOS=outra-pasta`.

## Os cenários

| Letra | Cenário | O que acontece |
|---|---|---|
| A | Dia normal | As 500 entram em 30 s e usam o site por mais 3 minutos, com pausas de gente |
| B | Abertura de vendas | As 500 entram em 25 s (é também o teste de 500 logins juntos) e, na mesma hora, disputam a maior sala, vazia. Há mais gente que lugar |
| C | Corrida | As 500 entram e, no mesmo instante, pedem os **mesmos 4 lugares**: primeiro comprando direto, sem guardar; 15 s depois, guardando outros 4. Em cada vez, o certo é 1 aceito e 499 com `409`. Em A e B a disputa acontece no guardar, e por isso lá a compra nunca recebe `409` |
| P | Prova da conferência | Estraga de propósito o banco deixado pela rodada anterior, confere que cada conferência acusa e desfaz tudo. Precisa vir depois de A ou B, que deixam compras de vários lugares |
| D | Limites de verdade | O dia normal por 1 minuto e meio, com o [limite de pedidos](../docs/decisoes/017-limite-de-pedidos.md) do site e todos no mesmo endereço |
| E | Caos | O dia normal; aos 60 s o banco é congelado por 10 s, e uns 50 s depois é reiniciado |
| F | API morta | O dia normal por 1 minuto e meio; a API é morta (`podman kill`) aos 50 s e de novo uns 40 s depois, e sobe em seguida. O primeiro envio de cada compra desiste em 11 ms (`PRAZO_CURTO`), para a resposta se perder com a compra gravada |

Quinhentas pessoas conectadas não são 500 pedidos no mesmo instante: elas passam a maior parte do tempo nas pausas, e A faz em média uns 115 pedidos por segundo. Quem testa o mesmo instante é o C.

Em A, B, C, E e F os limites de pedidos são aumentados: os 500 saem do mesmo endereço, e sem isso o teste mediria o limite, e não o site. É o que o D mostra.

A API é recriada a cada rodada, sem aquecimento, como logo depois de uma atualização.

## A conta das pausas

Cada usuário virtual é uma pessoa, com a própria conta, os próprios cookies e o próprio código anti-CSRF. Os tempos são sorteados, por igual, dentro da faixa.

Na primeira visita ela abre o site (a página, o CSS, o JavaScript, quem está conectado e o catálogo), espera 1 a 4 s e entra. Depois cada visita é assim:

| Passo | Pausa | Quem |
|---|---|---|
| Catálogo | 3 a 8 s | todos |
| Tela da sessão: mapa e lugares guardados a cada 10 s | 3 a 35 s | todos. 7 em 10 visitas vão para uma das 10 sessões mais próximas |
| Só olhou e saiu | 10 a 30 s | 3 em 10 |
| Escolhe de 1 a 4 lugares livres e guarda | 1 a 5 s | os outros. Se estão ocupados, olha o mapa de novo, até 3 vezes |
| Tela de confirmar, com o mapa a cada 10 s | 5 a 25 s | quem guardou |
| Desiste (metade solta os lugares, metade só sai) | | 2 em 10 |
| Paga | | os outros. 1 em 10 tem o cartão recusado antes, e 1 em 20 manda o mesmo pedido duas vezes |
| Vê o ingresso | 5 a 15 s | quem comprou. 2 em 10 abrem "Meus ingressos", e 1 em 10 cancela |
| Até a próxima visita | 10 a 30 s | todos |

Se o pagamento fica sem resposta ou recebe 5xx, a pessoa faz o que a tela faz: procura o ingresso pelo código e, se não achar, tenta de novo **com o mesmo código**, sorteado por ela.

## O que é conferido no banco

Depois de cada rodada, [`conferir.sql`](conferir.sql) compara o banco com o que o k6 anotou de cada compra: o código, os lugares pedidos e o que voltou. Toda linha que começa com `falha_` precisa ser zero. Além de venda dupla, compra pela metade, pagamento e ingresso um sem o outro e valor errado, ela procura ingresso com preço diferente do da sessão, pagamento em nome de outra conta e lugar de uma sala que não é a da sessão. **Não** confere se alguém comprou um lugar que outra pessoa tinha guardado: o banco não guarda o histórico dos lugares guardados, e o registro do k6 não dá a ordem com segurança. Quem cobre essa regra são os [testes automáticos](../docs/testes.md). A venda dupla é procurada agrupando a tabela, sem usar o índice único que a impede. O cenário P prova que as conferências não são cegas: [`provar.sql`](provar.sql) tira o índice, cria uma venda dupla e os outros estragos, e [`resultados/prova.csv`](resultados/prova.csv) mostra cada uma acusando.

## Os arquivos de resultado

| Arquivo | Uma linha por | Colunas que pedem explicação |
|---|---|---|
| `rotas.csv` | rodada e rota | tempos em ms; `inesperados` são códigos ou corpos fora do esperado; `ocupado_409` é a resposta certa para lugar tomado |
| `conferencia.csv` | rodada e conferência | |
| `maquina.csv` | rodada | Em F, `cpu_api` fica vazio e o pico de memória é só o de depois da última subida. `cpu_*` é a média de processadores ocupados; `mem_*` em MiB, lida do cgroup (inclui cache de arquivos); `conexoes_*` é o maior valor visto, uma amostra a cada 3 s |
| `caos.csv` | interrupção (E e F) | `fora_s`: do começo da interrupção até ela acabar; em F, até a API responder de novo, e as compras abandonadas em 11 ms não entram nas erradas. `ultima_errada_s_depois`: quantos segundos depois de o banco voltar chegou a última resposta errada (negativo: nenhuma depois); `ultima_lenta_s_depois`: o mesmo para respostas de mais de 2 s |
| `prova.csv` | conferência, com o banco estragado | aqui o certo é **não** ser zero nas `falha_` |

## Cuidados ao ler

- O k6, a API e o banco dividem a mesma máquina. Os tempos não valem para outra máquina, e não há rede entre quem pede e o site.
- As 500 pessoas são um roteiro, não gente. Um navegador de verdade também interpreta a página; aqui só o transporte é medido.
- Com poucas amostras, o p95 de uma rota rara (cancelar, soltar) oscila muito.
- As conexões com o banco são amostradas a cada 3 s: um pico curto pode passar sem ser visto.
- Este teste não vai para a CI: a máquina do GitHub varia demais para exigir tempos, e o ensaio curto confere o que os [testes automáticos](../docs/testes.md) já conferem.
