# Etapa 7: Redis, só onde houver ganho medido

Situação: concluída em 24/12/2026.

## Problema

O plano previa Redis, mas ninguém sabia se ele traria ganho. Um serviço a mais custa instalação, proteção, atualização e um jeito novo de o site falhar.

## O que mudou

No site, nada. Entraram as [medições](../../medicoes/redis/README.md), com os protótipos como `.patch`, e a decisão de não usar Redis.

## Decisões

[Decisão 19](../decisoes/019-redis.md).

## O que as verificações acharam

Um agente mediu, outro conferiu os cálculos e repetiu os pontos principais, e quem coordena corrigiu os textos. O código do site não mudou, então não houve rodada de ataque.

| Achado | Quem achou | Gravidade | Situação |
|---|---|---|---|
| Gravar o último uso do acesso limita quantos pedidos a API aguenta | medição | melhora possível | não implementada; o [primeiro passo](../decisoes/019-redis.md#o-primeiro-passo-se-faltar-folga-não-implementado) está descrito |
| A versão atual varia muito na mesma carga (p95 de 16 a 96 ms em `X=5`) | medição | enfraquece a comparação de tempo | registrado nos números |
| A decisão dizia que a saída simples dava o mesmo ganho do Valkey. Vale para o tempo, não para a capacidade | conferência | BLOCKING | texto corrigido: a recusa é um julgamento, não um resultado do critério |
| O modo de repetir não gerava todas as linhas de `quebra.csv` | conferência | SUGGESTION | README das medições completado |
| Pedidos descartados pelo k6, disco do Valkey e divisão da máquina não eram ditos | conferência | SUGGESTION | acrescentados aos números |

## Provas

| Afirmação | Como repetir |
|---|---|
| Os tempos e o ponto de quebra da decisão 19 | [medicoes/redis](../../medicoes/redis/README.md): `preparar.sh`, `medir.sh`, `quebra.sh` |
| Onde o tempo é gasto | `perfil.sh` e `explain.sql`, na mesma pasta |
| O que acontece quando o Valkey cai | `cair.sh`, na mesma pasta |
| Os pontos principais, repetidos por quem não mediu | `conferencia.csv`, na mesma pasta |

## O que não deu certo

- A primeira série da subida em degraus media todas as variantes em um laço só e passou de duas horas; foi interrompida e encurtada.
- Uma rodada da versão atual saiu com p95 de 1,5 s no primeiro degrau, logo depois da interrupção. A causa não é conhecida; a linha ficou no CSV e o degrau foi repetido.

## O que ficou de fora

- A conferência não repetiu `perfil.sh`, `cair.sh` nem a construção das imagens das variantes. `perfil.sh` não foi executado na forma final: os números vieram de um roteiro equivalente.
- O contador do limite de pedidos não foi medido (avaliado por argumento).
- Não medidos: conjunto de conexões maior, `synchronous_commit`, a consulta melhor junto com `UNLOGGED`, várias cópias da API, outra máquina.
