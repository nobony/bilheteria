# Etapa 10: voltar atrás, ligar sozinho e backup

Situação: concluída em 25/12/2026.

## Problema

Uma versão da API que não subisse deixava o site fora do ar, porque o playbook trocava o container sem guardar o anterior. Depois de reiniciar a máquina, nada ligava sozinho. E não havia cópia do banco.

## O que mudou

- Se a API nova não responde, a anterior volta ao ar e o playbook termina em erro. Para um defeito descoberto depois há `ansible/voltar.yml`.
- O site liga sozinho com o Linux, por uma unidade do systemd do usuário. No Windows com WSL ainda falta [um passo](../../README.md#ligar-sozinho-depois-de-reiniciar).
- O banco é copiado todo dia e antes de cada migração, e há um [comando para restaurar](../../README.md#backup-e-restauração).

## Decisões

- [21. Voltar à versão anterior da API](../decisoes/021-voltar-a-versao-anterior.md)
- [22. Uma unidade do systemd que liga o pod](../decisoes/022-inicio-automatico.md)
- [23. Backup e restauração do banco](../decisoes/023-backup-e-restauracao.md)

## O que as verificações acharam

Primeiro os defeitos que o autor achou testando:

| Achado | Gravidade | Como foi resolvido |
|---|---|---|
| A volta automática quebrava antes de voltar (um texto vazio do Jinja vira `None`), e o site ficava fora do ar | alta | a condição passou a ser `not bilheteria_sem_volta` |
| O backup antes da migração era pulado em silêncio: o número da última migração chegava como `0` ao programa | alta | conta sem barras invertidas, e `backup.sh` recusa um número menor que 1 |
| Uma restauração que falhava deixava o banco separado no servidor | baixa | o programa o apaga ao sair |

Depois a revisão e o ataque, feitos por outros agentes, e a correção, por um terceiro:

| Achado | Como foi resolvido |
|---|---|
| **BLOCKING:** a segunda restauração era recusada, porque o `podman start` herdava a trava da primeira | a trava é fechada para o `podman start` (`8>&-`) |
| O banco atual era guardado com a API ainda vendendo, e a API podia entrar no banco separado | nova ordem: ler, confirmar, parar a API, guardar, trocar; a permissão da API muda na mesma transação |
| **Segurança, média:** uma API invadida prendia o backup sem prazo, travando uma tabela; a cópia levava quem estava conectado; um backup morto deixava `.parcial` para sempre | prazos no `pg_dump`, na trava e no serviço; acessos fora da cópia; sobras apagadas no backup seguinte |
| Uma versão que respondia e caía em seguida virava a `:boa` | 30 segundos de espera e nova conferência |
| Nada obrigava a rever `bilheteria_migracao_minima` em uma migração nova | a CI falha até alguém decidir |
| Os testes não pegavam esses erros | passos 7 e 8 de `scripts/testar-imagem.sh` |
| **Segurança, média:** restaurar um arquivo alheio executa o que há nele como dono do banco | **não resolvido no código:** avisado no [README](../../README.md#backup-e-restauração) e na [decisão 23](../decisoes/023-backup-e-restauracao.md) |

O que ficou:

- Um banco esvaziado por engano continua gerando cópias "boas", que em 7 dias empurram as antigas para fora.
- Voltar a versão pode reabrir uma falha já corrigida.
- Não foi provado: o playbook rodando junto com uma restauração, o temporizador disparando no horário e um reinício real do Windows ou do WSL.

## Provas

Medidas pelo autor em 25/12/2026, em cópias descartáveis (nomes `tmpclaude-e10-*`, portas 18570 a 18579 e 55480 a 55489). Os roteiros ficaram fora do repositório: menos a primeira linha, **não dá para repetir só com o que está aqui**.

| Afirmação | Como foi medido |
|---|---|
| Um backup restaurado traz o banco de volta, com as permissões da API, e sem a confirmação nada é trocado | `bash scripts/testar-imagem.sh localhost/bilheteria-api` |
| Instalação nova, e a segunda execução com `changed=0` | playbook com nomes descartáveis |
| Atualização a partir da `a9345ed` e da etapa 9 sem alterar nenhuma linha de `reserva` (887 e 4440), com `changed=0` depois; da `a9345ed`, com backup antes de migrar | playbook antigo, depois o novo |
| API que não inicia, API que responde `500` em `/sessoes` e duas falhas seguidas: a anterior volta, o site responde `200`, a `:boa` não muda e o playbook termina em erro | código com o defeito, em uma cópia |
| Migração que falha: backup feito antes, API não trocada | migração `V8` com erro, em uma cópia |
| Playbook morto (`kill -9`) logo depois de trocar o container, com versão boa e com versão que não inicia: a execução seguinte conserta | `kill` no grupo do processo |
| `voltar.yml` volta uma versão, repetido dá `changed=0`, e recusa uma imagem que só conhece até a `V2` | depois de duas versões boas, e na cópia atualizada da `a9345ed` |
| Banco parado e disco cheio (`tmpfs` de 24 KiB): nenhum arquivo novo, o anterior fica, o site segue em `200` | `podman stop` do banco; `podman unshare` com `tmpfs` |
| Só 7 backups de um tipo ficam, e um arquivo com outro nome não é apagado | 9 arquivos com datas antigas e um `meu-backup.dump` |
| Restauração em um volume novo: contagens, somas e permissões iguais às do banco de origem, e uma compra depois | duas instalações descartáveis |
| Playbook inteiro, com a role `servidor` e `sudo`, `changed=0` na segunda vez, e o site no ar sozinho uns 15 s depois de religar; sem *linger*, não liga | Fedora 45 com systemd dentro de um container |

Medidas depois da correção, em 25/12/2026:

| Afirmação | Como foi medido |
|---|---|
| Os passos 7 e 8 pegam: trava herdada, retenção ao contrário, falta do backup antes de restaurar, acessos na cópia e cópia sem conferência | `bash scripts/testar-imagem.sh`, verde; depois vermelho com cada um desses cinco defeitos plantado em uma cópia |
| Playbook inteiro no container Fedora: instalação com `changed=14`, segunda vez com `changed=0` e sem a espera de 30 s | à mão |
| Versão que responde e cai 10 s depois, e versão que não inicia: a anterior volta, o site responde `200` e o playbook termina em erro | código com o defeito, em uma cópia |
| Quando a anterior também não responde, o playbook diz que o site está fora do ar | imagem `:boa` trocada por uma que não inicia |
| `voltar.yml` volta uma versão em 15 s, e repetido dá `changed=0` | depois de duas versões boas |
| Restauração morta com `kill -9` depois de parar a API: o playbook a liga, com as mesmas linhas em `reserva`; depois, duas restaurações seguidas dão certo (11 s cada) | à mão |
| Com `spring_session` travada pela API, o backup falha em 60 s sem deixar arquivo; com outro backup segurando a trava, desiste em 301 s | `lock table` com o papel da API; `flock` |
| Uma `V8` vazia sem a decisão faz a conferência da documentação falhar | `python3 scripts/conferir-docs.py` em uma cópia |

Conferência final, em 25/12/2026, por quem não escreveu nem corrigiu, em um Fedora 45 com systemd dentro de um container:

| Afirmação | Como foi medido |
|---|---|
| Atualização direto da `a9345ed`: as 1.045 linhas de `reserva` que já existiam continuam iguais, e a segunda execução dá `changed=0` | as linhas do backup de antes da migração comparadas com o banco atual |
| Versão que responde e morre em 20 s: a anterior volta, o site responde `200`, a `:boa` não muda e o playbook termina em erro | código com o defeito, em uma cópia |
| Duas restaurações seguidas, sem mudar nenhuma linha de `reserva`, e `changed=0` depois | soma `md5` das linhas |
| Depois de religar o container, o site responde sozinho em 11 s | `podman stop` e `podman start` |

Não foi medido: reinício de uma máquina de verdade ou do WSL, a tarefa do Windows, o temporizador disparando no horário e a CI no GitHub.

## O que não deu certo

- `podman-restart.service` foi descartado: ligaria todos os containers do usuário e exigiria recriar os nossos.
- Simular disco cheio com `ulimit -f` não serve: o limite atinge também o banco de dados interno do Podman.
- No Fedora dentro de container, o download do Maven pela rede dupla passou de 15 minutos; na segunda tentativa a construção terminou dentro do playbook.

## O que ficou de fora

Cópia do backup para outra máquina, cifra, aviso quando o backup falha, testar a versão nova ao lado antes de trocar e criar a tarefa do Windows. Os limites estão no [README](../../README.md#limites-atuais).
