# Medições da etapa 7 (Redis)

Aqui fica o que é preciso para repetir os números da [decisão 19](../../docs/decisoes/019-redis.md). Os protótipos não fazem parte do site: são diferenças (`.patch`) aplicadas em cópias.

## A conta das 500 pessoas (X = 1)

Suposição pessimista para o acesso: as 500 estão conectadas e na tela do mapa.

| Pedido | Por segundo | De onde vem |
|---|---|---|
| `GET /sessoes/{id}/assentos` | 50 | 500 pessoas, um mapa a cada 10 s |
| `GET /reserva-temporaria` | 50 | a tela pede junto com o mapa |
| `GET /eventos` e `GET /sessoes` | 10 cada | cada pessoa abre o catálogo a cada 50 s; metade como visitante |
| `GET /conta` | 5 | ao abrir o site |
| guardar e comprar | 1 de cada | cada pessoa compra a cada 8 min |

São 127 pedidos por segundo. `X=5` é cinco vezes isso. O k6 usa taxa de chegada: o pedido sai na hora marcada, mesmo que a API esteja atrasada.

## Como repetir

Em Linux com Podman, `python3` e uns 3 GB livres, na raiz do repositório. Nada usa o pod ou o volume da instalação de verdade; as senhas são sorteadas. Os scripts recusam um `POD` que não comece com `tmpclaude-`, e o `limpar.sh` só apaga o pod que o `preparar.sh` criou.

```bash
export POD=tmpclaude-redis
bash medicoes/redis/preparar.sh          # banco, programação, vendas, 500 contas e a API
for v in consulta catalogo-memoria catalogo-redis acessos; do   # as variantes
    copia=$(mktemp -d); git archive HEAD | tar x -C "$copia"
    git -C "$copia" init -q; git -C "$copia" apply "$PWD/medicoes/redis/$v.patch"
    podman build -t localhost/$POD-$v "$copia"; rm -rf "$copia"
done
bash medicoes/redis/medir.sh cargas.csv atual consulta catalogo-memoria catalogo-redis acessos   # X=1 e X=5
bash medicoes/redis/medir.sh cargas-sem-wal.csv atual acessos acessos-sem-wal   # a saída sem Redis para o acesso
# a subida em degraus, até o p95 passar de 300 ms (umas 2 horas; o último valor antes dos degraus é a rodada)
q=medicoes/redis/quebra.sh
for v in atual consulta catalogo-memoria catalogo-redis acessos acessos-sem-wal; do bash $q quebra.csv $v 1 8 10 12 15 18 22 27 33 40; done
for v in acessos-sem-wal acessos; do bash $q quebra.csv $v 2 8 10 12 15 18 22 27 33 40; done
bash $q quebra.csv atual 2 8 10 12 15
bash $q quebra.csv atual 2-repetida 8 10 12 15   # só porque a rodada 2 saiu estranha
bash $q quebra.csv atual 3 8 10 12 15
for v in acessos acessos-sem-wal; do bash $q quebra.csv $v 3 18 22 27 33; done
bash medicoes/redis/perfil.sh            # onde o tempo é gasto
bash medicoes/redis/cair.sh              # o que acontece quando o Valkey cai
bash medicoes/redis/limpar.sh
```

Os patches valem para o código desta etapa; depois de outras mudanças podem não aplicar.

## Arquivos de resultado

- `cargas.csv`: três rodadas por variante em `X=1` e `X=5`, 40 s cada.
- `cargas-sem-wal.csv`: três rodadas alternadas de atual, `UNLOGGED` e Valkey nos acessos.
- `quebra.csv`: a subida em degraus, 30 s cada. Cada linha é um degrau terminado.
  - A rodada `2` da atual saiu muito pior que a `1` (p95 de 1512 ms em `X=8`), logo depois de uma interrupção; causa desconhecida. A linha fica, e o degrau foi repetido como `2-repetida`.
  - As rodadas 2 e 3 das três variantes do catálogo foram dispensadas: na rodada 1 quebraram na mesma faixa da atual (entre 8 e 12), e o critério exige ganho nas três.
  - A rodada `3` dos acessos (Valkey e `UNLOGGED`) começou em `X=18`.
- `conferencia.csv`: a repetição feita por outro agente, uma rodada de cada, em um pod novo.
- Colunas: tempos em milissegundos; `erros` são respostas com código ou corpo errado; `descartadas` são pedidos que o k6 não conseguiu disparar na hora; `cpu_*` é a média de processadores ocupados por cada container, lida do cgroup.

## Cuidados ao ler

- O k6, a API e o banco dividem a mesma máquina, a do dono, com o site dele ligado. Os números absolutos não valem para outra máquina; a comparação entre variantes, medidas na mesma hora, é o que interessa.
- O k6 roda dentro do pod e fala direto com a API: a porta publicada pelo Podman fica fora da medição.
- Antes de cada rodada as compras da rodada anterior são apagadas. Antes de cada variante a API reinicia, as 500 contas entram de novo e há um aquecimento de 40 s.
