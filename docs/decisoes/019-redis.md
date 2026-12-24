# 19. Sem Redis

## Contexto

A etapa 7 pede Redis só onde houver ganho medido. Havia três candidatos:

- **A, acessos:** cada pedido de quem está conectado lê `spring_session` e grava o último uso no PostgreSQL.
- **B, catálogo:** `GET /eventos` e `GET /sessoes`, iguais para todos.
- **C, contador do limite de pedidos:** não é velocidade, é valer para várias cópias da API.

O mapa de lugares ficou de fora: precisa estar sempre certo e muda a cada venda. Venda, reserva temporária e pagamento não passam por cache nenhum.

## Critério

Escrito em 24/12/2026, **antes** de qualquer medição. O Redis entra em um uso só se as três coisas forem verdade:

1. na carga esperada (500 pessoas usando o site), ou em cinco vezes ela, o p95 das rotas afetadas cai pelo menos 30% E pelo menos 20 ms; ou a API aguenta pelo menos 50% mais pedidos por segundo antes de o p95 passar de 300 ms;
2. a diferença se repete nas três rodadas e é maior que a variação entre rodadas iguais;
3. uma saída mais simples (índice, consulta melhor, cache na memória da API) não chega perto do mesmo ganho.

Contam contra: um serviço a mais para instalar, proteger, atualizar e monitorar, e o que acontece quando ele cai.

## Números

Medidos em 24/12/2026 na máquina do dono: WSL com 16 processadores e 6,7 GB, com o site dele ligado. Imagem de verdade da API em um pod, PostgreSQL 18, Valkey 8.0.14, k6 2.4.0, cerca de 7.500 vendas, 500 contas conectadas. A carga e o modo de repetir estão em [medicoes/redis](../../medicoes/redis/README.md).

p95 em milissegundos, as três rodadas na ordem. `X=1` são 127 pedidos por segundo.

| Variante | Todas as rotas, X=1 | Todas, X=5 | `/sessoes`, X=5 |
|---|---|---|---|
| Atual | 26,1 / 9,7 / 11,0 | 95,8 / 32,5 / 30,1 | 94,0 / 30,1 / 28,2 |
| Consulta melhor | 10,1 / 13,9 / 9,3 | 19,8 / 18,0 / 11,6 | 19,2 / 15,3 / 11,5 |
| Catálogo na memória (5 s) | 8,6 / 7,8 / 9,4 | 20,3 / 28,6 / 14,8 | 9,0 / 16,4 / 8,3 |
| Catálogo no Valkey (5 s) | 8,9 / 9,9 / 8,3 | 15,1 / 24,5 / 17,4 | 8,5 / 14,6 / 10,9 |
| Acessos no Valkey | 7,5 / 7,3 / 7,4 | 7,6 / 7,0 / 7,4 | 10,4 / 9,2 / 9,6 |

Depois de ver o resultado dos acessos, foi medida a saída mais simples para eles, **tabelas do acesso em `UNLOGGED`** (o PostgreSQL não espera o disco para gravar o último uso), em três rodadas próprias, alternadas com a atual:

| Variante | Todas, X=1 | Todas, X=5 | Mapa, X=5 | Processador do banco, X=5 (mediana) |
|---|---|---|---|---|
| Atual | 8,7 / 16,2 / 10,5 | 30,0 / 24,7 / 15,8 | 32,0 / 25,7 / 16,3 | 0,90 |
| Acessos `UNLOGGED` | 6,9 / 6,9 / 6,8 | 7,1 / 7,0 / 7,1 | 2,6 / 2,6 / 2,6 | 0,75 |
| Acessos no Valkey | 7,2 / 7,3 / 7,1 | 7,0 / 10,2 / 7,3 | 2,9 / 4,9 / 2,7 | 0,41 (mais 0,13 do Valkey) |

Ponto de quebra: o maior `X` da subida em degraus (8, 10, 12, 15, 18, 22, 27, 33) com p95 até 300 ms.

| Variante | Rodada 1 | Rodada 2 | Rodada 3 |
|---|---|---|---|
| Atual | 10 | 8 (repetida, veja abaixo) | 8 |
| Consulta melhor | 8 | não medida | não medida |
| Catálogo na memória | 10 | não medida | não medida |
| Catálogo no Valkey | 10 | não medida | não medida |
| Acessos no Valkey | 22 | 27 | 27 |
| Acessos `UNLOGGED` | 22 | 18 | 18 |

- A primeira tentativa da rodada 2 da atual deu p95 de 1512 ms já em `X=8`, contra 60 ms na rodada 1, e a subida parou ali. Ela veio logo depois de uma interrupção da medição; a causa não é conhecida. A linha está no CSV (`2`) e a repetição também (`2-repetida`).
- As três variantes do catálogo só têm a rodada 1: nenhuma chegou a `X=15` (50% acima da atual), e o critério exige o ganho nas três.
- A rodada 3 dos acessos começou em `X=18`; os degraus menores não foram repetidos nela.
- Os degraus são largos: o número diz entre quais cargas está a quebra, não o valor exato.
- Às vezes o k6 não conseguiu disparar todos os pedidos na hora: 37 de 25 mil na atual em `X=5`, 526 de 68 mil no Valkey em `X=18`, que passou. Nesses degraus a carga entregue foi um pouco menor que a pedida. O CSV traz a contagem.
- Perto da quebra, o k6, a API e o banco ocupam juntos cerca de 12 dos 16 processadores. Parte do limite pode ser da máquina.
- O Valkey foi medido sem gravar em disco. Com gravação, que a adoção pediria, não foi medido.

**Conferência.** Outro agente repetiu os pontos principais, uma vez cada, em um pod novo ([conferencia.csv](../../medicoes/redis/conferencia.csv)):

| Variante | p95 em X=5 | Degrau de quebra |
|---|---|---|
| Atual | 43 ms | `X=12`: 1992 ms, não passa |
| Acessos no Valkey | 7,0 ms | `X=22`: 135 ms, passa |
| Acessos `UNLOGGED` | 7,3 ms | `X=22`: 470 ms, não passa |

## Decisão

**Não usar Redis nem Valkey, e não mudar nada no site agora.** No catálogo, o critério reprova. Nos acessos ele não decide sozinho: há ganho real de capacidade, e a recusa é um julgamento, explicado abaixo.

| Candidato | 1. Ganho | 2. Nas três rodadas | 3. Sem saída mais simples | Resultado |
|---|---|---|---|---|
| A, acessos | passa pelo ponto de quebra (22 a 27 contra 8 a 10) | passa no ponto de quebra; no tempo, não | **discutível** | não usar, por julgamento |
| B, catálogo | **não passa** | **não passa** | **não passa**: a memória faz o mesmo | não usar |
| C, contador | não se aplica | | | não usar agora |

- **A, pelo tempo:** a queda do p95 em `X=5` passou de 20 ms em 4 das 6 rodadas comparadas (88, 26 e 23 ms na primeira série; 23, 14 e 9 ms na segunda). Não se repete.
- **A, pela saída simples:** `UNLOGGED` empata com o Valkey no tempo até `X=5`, mas não no teto. Em `X=22`, contando a conferência, o Valkey passou em 4 de 4 e `UNLOGGED` em 1 de 4. O critério não dizia o que é "chegar perto", então ele não resolve este ponto.
- **A, por que não:** a versão de hoje aguentou 8 vezes a carga esperada em 3 de 4 tentativas (a que falhou está nos números, sem causa conhecida), e na carga esperada o p95 já fica perto de 10 ms na maioria das rodadas. O ganho está em uma faixa que o site não usa. O preço seria pago todo dia: mais um container para instalar, proteger e atualizar, e um jeito novo de parar tudo ([quando o Valkey cai](#quando-o-valkey-cai)).
- **B:** em `/sessoes`, a queda só passou de 20 ms na primeira rodada; nas outras ficou entre 14 e 20 ms. O ponto de quebra não subiu.

## Onde o tempo é gasto

- Em `X=1`, a API ocupa em média 0,2 processador e o banco 0,17. A carga esperada está longe de qualquer limite.
- Acima de `X=8`, a consulta de `/sessoes` é a mais cara do banco: em `X=12`, 43,7 dos cerca de 58 segundos de execução somados (`pg_stat_statements`). Mesmo assim, deixá-la mais barata ou guardá-la não mudou o ponto de quebra.
- O que mudou o ponto de quebra foi mexer na gravação dos acessos. Parte veio de não esperar o disco (`UNLOGGED`); o Valkey, que também tira esse trabalho do banco, foi além. Nas amostras das conexões em `X=12` (a saída não foi guardada; `perfil.sh` refaz) aparece espera pela gravação do registro do banco (`WALWrite` e `WalSync`). A explicação provável é que essas gravações seguram as 10 conexões da API; o tamanho do conjunto de conexões não foi testado.

## O primeiro passo se faltar folga (não implementado)

Como o ganho está em uma faixa que o site não usa, também não se muda o PostgreSQL agora. Se um dia a gravação dos acessos pesar, o passo mais simples é uma migração que põe `spring_session` e `spring_session_attributes` em `UNLOGGED`. Custo: se o banco cair sem desligar direito, as duas tabelas voltam vazias e todos precisam entrar de novo; uma réplica do banco não recebe essas tabelas. Vendas, pagamentos e contas não mudam. Se o teto de `UNLOGGED` não bastar, aí o Valkey volta à mesa.

## Consequências

- Nenhum serviço novo. Os acessos, o limite de pedidos e o catálogo continuam como estão.
- O site abre mão, por escolha, de um ganho medido de capacidade. Com `UNLOGGED` daria para ter o ganho de tempo e parte do ganho de capacidade, sem serviço novo.
- Quem um dia adotar o Redis para os acessos precisa refazer o filtro de classes de `Seguranca` ([decisão 9](009-login-com-sessao-no-banco.md)): o protótipo usou o leitor padrão do Spring, sem o filtro.

## O candidato C, sem medição

Hoje há uma cópia da API, e o contador em memória ([decisão 17](017-limite-de-pedidos.md)) basta. Um Redis só mudaria o que acontece ao reiniciar.

## Quando a resposta mudaria

- **Várias cópias da API (OpenShift, etapa 11):** cada uma contaria o seu limite, e o total permitido se multiplicaria. Aí um contador compartilhado faz sentido; antes, vale considerar dividir o limite entre as cópias ou limitar na entrada.
- **Banco no limite com várias cópias:** o Valkey tirou cerca de metade do processador do banco na carga de `X=5`, o que `UNLOGGED` não faz.
- **Réplica do banco que precisa guardar os acessos**, o que `UNLOGGED` não permite.
- **Se for adotado:** o RHEL 10 distribui o Valkey no lugar do Redis ([Considerations in adopting RHEL 10](https://docs.redhat.com/en/documentation/red_hat_enterprise_linux/10/html-single/considerations_in_adopting_rhel_10/index); conferido pelo resumo de uma busca, porque a página recusou a leitura automática). O protótipo usou a imagem `valkey/valkey:8.0.14`, do projeto Valkey, e não a da Red Hat.

## Quando o Valkey cai

Testado na variante dos acessos (`cair.sh`), com o Valkey congelado e com ele parado:

- Quem está conectado fica sem resposta em qualquer página, inclusive no catálogo público; ninguém consegue entrar; `/actuator/health` também não responde. Esperou-se 10 s (e 75 s em uma tentativa com o Valkey congelado).
- O visitante continua vendo o catálogo e a página inicial.
- Quando o Valkey volta sem dados em disco, todos precisam entrar de novo.

Adotar pediria pelo menos um tempo máximo de espera curto (`spring.data.redis.timeout`), guardar os dados em disco e cuidar de mais um container. Hoje os acessos sobrevivem a reinícios porque estão no PostgreSQL, sem o qual o site já não vende.

## Alternativas

- **Adotar o Valkey para os acessos:** o melhor número de ponto de quebra, ao preço de um serviço a mais.
- **Cache do catálogo na memória:** baixa o p95 de `/sessoes`, mas em `X=5` a queda ficou perto de 20 ms, o ponto de quebra não subiu na rodada medida e os lugares livres apareceriam com até 5 s de atraso.
- **Consulta melhor no catálogo:** contar os lugares de cada sala uma vez só. No `EXPLAIN ANALYZE`, a execução cai de 5,0 a 5,7 ms para 2,4 a 2,7 ms (três repetições), mas o ponto de quebra não subiu. Não é proposta agora.
- **Esperar menos o disco em todo o banco (`synchronous_commit`):** não foi medido e valeria também para as vendas, o que não se quer.
