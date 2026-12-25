# Contexto para quem vai mexer no projeto

Leia isto antes de mudar qualquer coisa, seja você uma pessoa ou um agente de IA. Aqui fica só o que evita estrago; o resto está em [docs/README.md](docs/README.md).

## O que é

Site e API de venda de ingressos de cinema e teatro. Projeto de estudo, em português do Brasil, com programação fictícia e sem cobrança.

## Regras que não podem quebrar

1. **O mesmo assento nunca é vendido duas vezes na mesma sessão.** Quem garante é a restrição única do PostgreSQL, não o Java, a tela ou um cache. Veja a [decisão 1](docs/decisoes/001-unicidade-no-banco.md).
2. **A compra é inteira ou não existe.** Quem pede três lugares fica com três ou com nenhum.
3. **Repetir o mesmo pedido não compra de novo.** Veja a [decisão 7](docs/decisoes/007-codigo-gerado-pelo-cliente.md).
4. **Cada pessoa só vê as próprias compras.** O código de outra pessoa responde como se não existisse. Veja a [decisão 10](docs/decisoes/010-contas-e-dono-da-compra.md).
5. **A API não cria nem promove administrador.** Quem impede é a permissão no banco.
6. **Ingresso vendido não muda, só pode ser cancelado inteiro.** Nada altera o nome do evento, o horário, a sala, o lugar ou o preço de quem já comprou, nada apaga o ingresso e um cancelamento não se desfaz. Quem garante é o banco. Veja as decisões [11](docs/decisoes/011-cadastro-sem-apagar.md) e [16](docs/decisoes/016-cancelamento-sem-apagar.md).
7. **Nenhum segredo no Git, na imagem ou em registros.** `ansible/group_vars/bilheteria/vault.yml` é criptografado e só o dono o altera.
8. **Quem escreve não aprova o próprio trabalho.** Veja [como foi feito](docs/como-foi-feito.md).
9. **A documentação só afirma o que foi conferido.** Número medido leva data e diz se pode ser repetido.
10. **O simples ganha.** O código precisa caber na explicação de quem está começando.

## Onde está cada coisa

| Procuro | Está em |
|---|---|
| Regras da compra | `ReservaService.java` e `ReservaRepository.java`, em `src/main/java` |
| Lugares guardados antes da compra | `ReservaTemporariaService.java` e `ReservaTemporariaRepository.java` |
| Pagamento simulado e cancelamento | `ReservaService.java`, `PagamentoRepository.java` e a migração `V7__pagamento_e_cancelamento.sql` |
| Regras do cadastro | `AdministracaoService.java` e a migração `V5__administracao.sql` |
| Quem pode chamar o quê, login e CSRF | `Seguranca.java` |
| Limite de pedidos | `LimiteDePedidos.java`, `Contador.java` e `bilheteria.limite.*` em `application.properties` |
| Referência da API (OpenAPI) | `DocumentacaoDaApi.java` |
| Tabelas | `src/main/resources/db/migration` |
| Tela da compra, a mais delicada | `web/src/telas/Sessao.tsx` |
| Telas do administrador | `web/src/telas/cabine` |
| Cores, letras e o que evitar no visual | [docs/design-system.md](docs/design-system.md) |
| Testes das telas | `e2e/testes` e `scripts/testar-telas.sh` |
| Implantação | `ansible/roles/bilheteria` e `Containerfile` |
| OpenShift e o cluster local de teste | `openshift/`, decisões [24](docs/decisoes/024-publicar-no-openshift.md) a [26](docs/decisoes/026-endereco-do-visitante-atras-do-roteador.md) |
| Volta de versão | `tasks/voltar_automatico.yml` e `ansible/voltar.yml`, [decisão 21](docs/decisoes/021-voltar-a-versao-anterior.md) |
| Início automático, backup e restauração | `templates/` e `files/` da role, decisões [22](docs/decisoes/022-inicio-automatico.md) e [23](docs/decisoes/023-backup-e-restauracao.md) |
| Motivo de uma escolha | [docs/decisoes](docs/decisoes/README.md) |
| Medições de desempenho e como repetir | [medicoes](medicoes/redis/README.md) |
| Teste de carga com 500 pessoas | [carga](carga/README.md) |
| O que já foi feito e o que falta | [docs/etapas](docs/etapas/README.md) |
| Significado de um termo | [docs/glossario.md](docs/glossario.md) |

As demais pastas estão no mapa do [README](README.md#mapa-das-pastas).

## Comandos

| Para | Comando |
|---|---|
| Testar a API | `./mvnw test` (precisa do banco: veja [Como testar](README.md#como-testar)) |
| Construir as telas e conferir os tipos | `cd web && npm ci && npm run build` |
| Conferir a sintaxe do Ansible, sem a senha do cofre | `ansible-playbook -i localhost, ansible/site.yml --syntax-check` |
| Migrar um banco vazio e subir a API com a imagem pronta | `bash scripts/testar-imagem.sh localhost/bilheteria-api` |
| Testar as telas com um navegador, na imagem pronta | `bash scripts/testar-telas.sh localhost/bilheteria-api` |
| Teste de carga, uns 30 minutos, com a imagem pronta | `bash carga/rodar.sh localhost/bilheteria-api` |
| Voltar à versão anterior da API | `ansible-playbook ansible/voltar.yml` |
| Publicar no OpenShift em que o `oc` está | `bash openshift/publicar.sh` |
| Testar os arquivos do OpenShift em um cluster local | `bash openshift/teste/montar.sh && bash openshift/teste/provar.sh` |
| Fazer um backup agora | `systemctl --user start bilheteria-backup.service` |
| Restaurar um backup | `bash ~/.local/share/bilheteria/restaurar.sh ARQUIVO.dump` |
| Conferir a documentação | `python3 scripts/conferir-docs.py` |

## Armadilhas já conhecidas

- **Toda migração mantém a versão anterior da API funcionando.** Primeiro se acrescenta; só em uma etapa seguinte se remove ou renomeia. É o que permite voltar atrás. Se não houver jeito, suba `bilheteria_migracao_minima` em `ansible/roles/bilheteria/defaults/main.yml`. Nos dois casos, atualize `bilheteria_migracao_conferida` no mesmo arquivo: a CI cobra.
- **Banco novo dentro do servidor não vai no backup:** `backup.sh` copia só o `bilheteria`, e `restaurar.sh` repete à mão as permissões do banco dadas na `V3`. Permissão nova sobre o banco precisa ir para os dois lugares.
- **O OpenShift tem os próprios arquivos.** Variável nova da API ou da migração precisa entrar no playbook e em `openshift/api.yaml` ou `migracao.yaml`. Lá a API é `bilheteria-api` e o banco, `bilheteria-db`, em pods separados.
- **Migração aplicada não se edita.** As que já rodaram em bancos reais não mudam mais, e o Flyway recusa um arquivo alterado. Mudança no banco é sempre um arquivo novo.
- **Rede própria do Podman falha no WSL usado aqui.** Por isso existe o pod: [decisão 4](docs/decisoes/004-pod-em-vez-de-rede.md).
- **`./mvnw` falha dentro da imagem `ubi10/openjdk-25`,** que não consegue descompactar o Maven baixado. O `Containerfile` usa o `mvn` que já vem na imagem.
- **Imagem nova ou senha nova não troca o container sozinha.** Quem faz o playbook perceber a diferença é o `image_strict` e a etiqueta `segredo`, na tarefa `Rodar a API`. Sem eles, a versão antiga continua no ar.
- **Variáveis `POSTGRES_*` só valem na criação do volume.** Em um banco que já existe, quem aplica a senha do cofre é o playbook, com `definir_senha.sh`.
- **O fim da saída da migração é o que o playbook mostra quando ela falha.** Uma migração nunca deve escrever uma senha.
- **Usuários do PostgreSQL são do servidor inteiro.** `bilheteria` e `bilheteria_teste` dividem os mesmos: um teste que troca uma senha troca também a do banco principal.
- **O banco de testes não é limpo entre os testes.** Eles criam salas com nome sorteado, em `DadosDeTeste`.
- **Rota de tela nova** precisa entrar também em `PaginasController` e em `SEM_LIMITE`, em `Seguranca`. Rota da API que não está em `Seguranca` exige login. Caminho novo da API entra também no `proxy` de `web/vite.config.ts`.
- **Rota nova da API precisa de uma linha em `ROTAS`,** em `DocumentacaoDaApi`; o teste falha sem ela.
- **Os testes usam limites de pedidos enormes** (`application-test.properties`). Quem testa o limite define os próprios.
- **`demo.sql` roda a cada playbook, em bancos onde um administrador já mexeu.** Ele só acrescenta: veja a [decisão 13](docs/decisoes/013-demonstracao-nao-desfaz.md).
- **`sessao.duracao_min` é preenchida por gatilho.** Quem cria uma sessão, mesmo em um teste, não escreve nela. Duas sessões de teste na mesma sala precisam estar longe uma da outra.
- **Linha vencida em `reserva_temporaria` continua na tabela.** Toda consulta a ela precisa de `expira_em > now()`.
- **Guardar lugares é um comando por lugar, em ordem, parando no primeiro que falhar.** Juntar tudo em um comando traz *deadlock*: [decisão 14](docs/decisoes/014-reserva-temporaria.md).
- **Toda consulta de sessão à venda precisa de `not cancelada`.**
- **"Vendido" é `reserva` com `cancelada_em is null`.** A linha cancelada continua na tabela.
- **`/admin` é a API; as telas ficam em `/cabine`.**
- **O perfil `migracao` não tem servidor web.** Uma peça que depende dele precisa de `@ConditionalOnWebApplication`, ou a migração não inicia. Os testes em Java não pegam isso; o `testar-imagem.sh`, sim.
- **`UsuarioLogado` fica gravado no banco.** Uma mudança incompatível nela desconecta todo mundo na atualização. Classe nova dentro do login, nossa ou do Spring, precisa entrar em `CLASSES_DO_ACESSO`, em `Seguranca`; `LoginTest` falha se faltar.
- **Texto digitado por um usuário nunca vai colado em um comando do dono do banco.** Use variável do `psql`, como em [Virar administrador](README.md#virar-administrador). O `psql -c` não troca variáveis: o SQL precisa vir pela entrada padrão.
- **Os testes das telas acham os elementos pelo texto que a pessoa vê.** Mudou um rótulo, um botão ou um aviso, rode `testar-telas.sh`.
- **`carga/` lê o banco e as telas.** Uma rota nova na jornada da compra, ou uma tabela nova ligada à venda, precisa entrar em `carga/comum.js` e em `carga/conferir.sql`. A pasta usa `medicoes/redis/comum.sh` e `dados.sql`.
- **A versão do Playwright está em dois lugares.** Para atualizar, mude `e2e/package.json` (e rode `npm install` em `e2e/`) e, em `scripts/testar-telas.sh`, a versão e o digest da imagem. O script falha se as versões diferirem.
- **"Sessão" é a do filme.** Quem está conectado tem um "acesso": veja o [glossário](docs/glossario.md#das-contas).

## Uma mudança está pronta quando

- os testes passam e existe teste para a regra nova;
- a atualização a partir da versão anterior preserva os dados;
- a segunda execução seguida do playbook termina com `changed=0`;
- outra pessoa ou agente revisou e tentou burlar, e os achados foram resolvidos ou registrados;
- README, decisões e o [registro da etapa](docs/etapas/modelo.md) foram atualizados;
- `python3 scripts/conferir-docs.py` passa.
