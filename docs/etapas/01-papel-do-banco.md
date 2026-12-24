# Etapa 1: papel do banco com privilégios mínimos

Situação: **concluída** em 24/12/2026. As correções foram conferidas por quem não as escreveu.

## Problema

A API entrava no banco como dono e superusuário. Quem invadisse a API poderia apagar reservas, mudar preços e rodar programas no container do banco.

## O que mudou

- A API entra com um papel próprio, `bilheteria_api`, que lê cinco tabelas e só grava em `reserva`.
- As migrações rodam antes, em um container separado, que é o único com a senha do dono além do banco.
- O cofre passou a guardar duas senhas, e o banco exige senha também em `localhost`.
- A CI testa a imagem pronta em um banco vazio.

## Decisões

- [Papel de menor privilégio e migração separada](../decisoes/008-papel-da-api-e-migracao-separada.md), que também diz o que uma API invadida ainda consegue.
- [Senhas no Ansible Vault e no podman secret](../decisoes/005-segredos.md), atualizada para duas senhas.

## O que as verificações acharam

| Achado | Quem achou | Situação |
|---|---|---|
| O papel da API criava *large objects* e entrava nos bancos `postgres` e `template1` | revisão e segurança | resolvido na `V3` |
| O papel podia gravar "só leitura" em si mesmo: toda compra dava `500`, e o playbook não consertava | revisão | o PostgreSQL não deixa proibir; o playbook desfaz |
| O papel pode trocar a própria senha | segurança | limite do PostgreSQL; o playbook restaura a do cofre |
| Um papel que já existisse com poderes a mais era aceito em silêncio | revisão e segurança | a `V3` retira poderes e grupos; o resto é um limite escrito na decisão 8 |
| Regra do `pg_hba.conf` com espaço no início escapava da correção, e `::1` aceitava entrada sem senha | revisão e segurança | resolvido, com conferência em `127.0.0.1` e `::1` |
| Senha com quebra de linha ou `${` derrubava o site; só de números dava erro obscuro | revisão | resolvido: recusadas antes de qualquer mudança |
| O motivo de uma migração com falha sumia | revisão | resolvido: código de saída e as últimas 20 linhas |
| Nenhum teste cobria o perfil `migracao` nem a `ConferenciaDoBanco` | revisão | resolvido: `scripts/testar-imagem.sh` |
| Uma API invadida grava reservas que o Java recusaria e lê os nomes de quem comprou | segurança | limite aceito: está na decisão 8, para rever nas etapas 2 e 5 |
| O banco não limita tentativas de senha | segurança | aceito por enquanto: a porta só abre na própria máquina, e a senha é sorteada |
| `conferir-docs.py` lia arquivos fora do repositório por link simbólico; a conferência achou o mesmo com `../` | segurança e conferência | resolvido |
| A documentação prometia mais do que o código cumpria | revisão | resolvido: textos corrigidos |

O ataque **não** conseguiu virar dono, achar a senha do dono, alterar ou apagar reservas, nem sair do container.

## Provas

| Afirmação | Como repetir |
|---|---|
| O papel da API só faz o que deveria | `./mvnw test`, teste `PermissoesDaApiTest` |
| A API não sobe antes da migração, a migração termina bem e a API sobe depois | `podman build -t bilheteria-api . && bash scripts/testar-imagem.sh localhost/bilheteria-api` |
| A segunda execução não muda nada | repita o comando de [Subir tudo](../../README.md#subir-tudo) e veja `changed=0` |

**Medido em 24/12/2026, em ambiente temporário. Não é repetível, porque os scripts não foram guardados.** Antes das correções desta página:

| Experimento | Resultado |
|---|---|
| Playbook interrompido em 8 pontos | Em 7 o site continuou no ar. Na troca da API, ficou fora até a próxima execução. Rodar de novo resolveu nos 8 |
| 2.500 compras de 4 lugares, 60 simultâneas, com o papel novo | 36 aceitas e 2.464 recusadas com `409`. Nenhuma venda dupla ou compra pela metade |
| Atualização a partir do commit `a9345ed` | Reservas preservadas, cerca de 6 s fora do ar |

Depois das correções, na conferência:

| Experimento | Resultado |
|---|---|
| Playbook interrompido em 5 pontos | O site estava no ar logo após cada interrupção. Rodar de novo resolveu nos 5 |
| A mesma carga de 2.500 compras | 36 aceitas e 2.464 recusadas com `409`. Nenhuma venda dupla ou compra pela metade |
| 9.000 compras enquanto o playbook limpava a configuração do papel | 556 aceitas, 8.434 recusadas com `409` e 10 com `503`. Nenhuma venda dupla ou compra pela metade |
| Atualização a partir de `a9345ed`, com uma compra e um volume que aceitava conexão sem senha | Reservas idênticas, cerca de 6 s fora do ar, e `changed=0` na segunda execução |

## O que não deu certo

- **Mostrar só as linhas `Caused by` do log.** O arquivo editado e o container morto ficavam sem explicação. O fim da saída é mais simples e cobre os três casos.
- **A primeira versão da limpeza da configuração do papel falhava** justamente quando havia algo a limpar. Os testes de "nada mudou" passavam; só apareceu ao gravar a configuração de verdade.

## O que ficou de fora

- O que uma API invadida ainda consegue: está na [decisão 8](../decisoes/008-papel-da-api-e-migracao-separada.md#o-que-uma-api-invadida-ainda-consegue), com as etapas que precisam rever cada ponto.
- Migração sem limite de tempo: está na [arquitetura](../arquitetura.md#quando-o-banco-falha).
- Uma API nova que não inicia ainda derruba o site: é a etapa 10.
