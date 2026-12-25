# Arquitetura

## Visão geral

Dois containers rodam no mesmo pod: a API e o banco. Um terceiro, o de migração, aparece por alguns segundos a cada execução do playbook. As telas não têm container próprio, porque são arquivos prontos dentro da imagem da API.

```mermaid
flowchart LR
    navegador["Navegador"]

    subgraph maquina["Máquina (Fedora, Podman sem root)"]
        subgraph pod["pod bilheteria"]
            api["bilheteria-api<br/>Spring Boot + telas<br/>porta 8080"]
            migracao["bilheteria-migracao<br/>mesma imagem da API<br/>roda e termina"]
            db["bilheteria-db<br/>PostgreSQL 18<br/>porta 5432"]
            api -- "papel bilheteria_api" --> db
            migracao -- "dono: bilheteria" --> db
        end
        segredoapi["segredo<br/>bilheteria_api_senha"]
        segredodono["segredo<br/>bilheteria_db_senha"]
        volume[("volume<br/>bilheteria-dados")]
        segredoapi -.-> api
        segredodono -.-> migracao
        segredodono -.-> db
        db --> volume
    end

    navegador -- "127.0.0.1:8080" --> api
```

- **Pod:** os containers dividem a mesma rede, por isso a API acha o banco em `localhost`.
- **Portas:** só aceitam conexões da própria máquina. A 5432 também é publicada, para rodar os testes e a API fora do container.
- **Volume:** guarda os dados. Apagar o container do banco não apaga as reservas.
- **Segredos:** o banco lê a senha do dono de um arquivo em `/run/secrets`, e o container de migração a recebe na variável `DB_SENHA`. A API recebe só a senha do próprio papel, em `DB_API_SENHA`. A senha do dono nunca entra no container da API.

## No OpenShift

Os mesmos três programas, em pods separados. O banco é um `StatefulSet` com volume, a API é um `Deployment` e a migração é um `Job`. Na frente fica o roteador do OpenShift, que termina o HTTPS.

```mermaid
flowchart LR
    navegador["Navegador"] -- "https" --> rota["Route<br/>(roteador)"]
    subgraph projeto["projeto no OpenShift"]
        api["Deployment<br/>bilheteria-api"]
        migracao["Job<br/>bilheteria-migracao"]
        db["StatefulSet<br/>bilheteria-db"]
        volume[("volume de 1 GiB")]
        api --> db
        migracao --> db
        db --> volume
    end
    rota -- "http, porta 8080" --> api
```

`openshift/publicar.sh` faz o papel do playbook, na mesma ordem: senhas, banco, imagem, migração, API. As escolhas estão nas decisões [24](decisoes/024-publicar-no-openshift.md), [25](decisoes/025-banco-e-segredos-no-openshift.md) e [26](decisoes/026-endereco-do-visitante-atras-do-roteador.md).

## Tabelas

```mermaid
erDiagram
    evento ||--o{ sessao : tem
    sala ||--o{ sessao : recebe
    sala ||--o{ assento : tem
    sessao ||--o{ reserva : vende
    assento ||--o{ reserva : ocupa
    sessao ||--o{ reserva_temporaria : tem
    assento ||--o{ reserva_temporaria : guarda
    usuario ||--o{ reserva_temporaria : guarda
    usuario |o--o{ reserva : compra
    usuario ||--o{ registro_admin : muda
    spring_session ||--o{ spring_session_attributes : guarda
```

Uma compra de três lugares grava três linhas em `reserva`, com o mesmo `codigo` e o mesmo `usuario_id`. As compras de antes das contas e as da demonstração têm `usuario_id` nulo.

`pagamento` tem uma linha por compra, com o valor simulado e, se houve, o estorno. `reserva` cancelada continua na tabela, com `cancelada_em`.

`reserva_temporaria` tem os lugares guardados enquanto a pessoa decide, uma linha por lugar, com a hora em que vence. Não é venda.

`registro_admin` guarda o que cada administrador mudou. `spring_session` guarda quem está conectado. Não confunda com `sessao`, que é a do filme.

## Quem pode o quê no banco

| Papel | Quem usa | O que pode |
|---|---|---|
| `bilheteria` | O container de migração e a manutenção (`podman exec`) | Tudo: é o dono das tabelas e superusuário |
| `bilheteria_api` | A API | Ler `evento`, `sala`, `assento`, `sessao`, `reserva`, `pagamento`, `reserva_temporaria` e `usuario`, e escrever só o que está na tabela abaixo |

O que `bilheteria_api` escreve:

| Tabela | Insere | Altera |
|---|---|---|
| `evento` | tudo, menos `publicado` e `cartaz` | tudo, menos `cartaz` |
| `sala` | `nome` e `tipo` | `arquivada` |
| `assento` | `sala_id` e `nome` | nada |
| `sessao` | evento, sala, horário e preço | preço, `cancelada` e `versao` |
| `reserva` | código, dono, sessão, lugar, nome e preço | só `cancelada_em` |
| `pagamento` | código, dono e valor | só `estornado_em` |
| `reserva_temporaria` | tudo | `usuario_id` e `expira_em`, e também apaga |
| `usuario` | tudo, menos `papel` | nada |
| `registro_admin` | quem e o quê. Não lê | nada |
| `spring_session` e `spring_session_attributes` | tudo | tudo, e também apaga |

Fora das duas tabelas de acesso e de `reserva_temporaria`, a API não apaga nada. De uma reserva só marca o cancelamento, não cria administradores e não cria tabelas. Uma tabela nova nasce fechada para ela: a migração que a cria precisa dar a permissão, e `PermissoesDaApiTest` precisa ser atualizado junto. O motivo está na [decisão 8](decisoes/008-papel-da-api-e-migracao-separada.md).

## Migração

O Flyway aplica os arquivos de `src/main/resources/db/migration`, em ordem. Um arquivo que já foi aplicado não pode ser editado: mudança no banco é sempre um arquivo novo.

Isso acontece em um passo separado, antes de a API nova subir. O playbook roda a mesma imagem com o perfil `migracao` (`application-migracao.properties`), que:

1. entra no banco como dono;
2. aplica as migrações que faltam;
3. com o perfil `demo` ligado, cria a programação fictícia dos próximos 30 dias;
4. termina, com código 0 se deu certo.

A API sobe com o Flyway desligado. Ao iniciar, `ConferenciaDoBanco` tenta ler as tabelas que usa, inclusive o que veio na `V7`. Se não consegue, a API para e escreve o motivo no log. Isso pega um banco vazio ou parado em uma versão anterior à `V7`. Uma migração futura que a API exija precisa atualizar essa consulta.

Como a API anterior continua atendendo durante a migração, e pode [voltar ao ar](decisoes/021-voltar-a-versao-anterior.md) depois dela, cada migração precisa ser compatível com ela. Acrescentar é seguro; apagar ou renomear uma coluna em uso pede dois passos, em versões diferentes.

## Quem está conectado

```mermaid
sequenceDiagram
    actor Ana
    participant Seguranca as Spring Security
    participant API as Controllers
    participant DB as PostgreSQL

    Ana->>Seguranca: POST /conta/entrar (e-mail e senha)
    Seguranca->>DB: procura a conta e compara o hash
    Seguranca->>DB: grava o acesso em spring_session
    Seguranca-->>Ana: 204 e o cookie SESSION
    Ana->>Seguranca: GET /reservas, com o cookie
    Seguranca->>DB: de quem é este acesso?
    Seguranca->>API: Ana
    API->>DB: reservas com usuario_id de Ana
    API-->>Ana: só os ingressos dela
```

- `Seguranca` diz o que é público, o que exige login e o que é só de administrador. O que não está na lista exige login.
- `UsuarioRepository` procura a conta. `UsuarioLogado` é o que fica guardado no acesso, sem a senha.
- Todo `POST` precisa do cabeçalho `X-XSRF-TOKEN`, com o valor do cookie `XSRF-TOKEN`.
- Um acesso vence depois de 30 minutos sem uso. A cada minuto, a API apaga os vencidos.
- `/admin/**` consulta o papel no banco a cada pedido.

Os motivos estão nas decisões [9](decisoes/009-login-com-sessao-no-banco.md) e [10](decisoes/010-contas-e-dono-da-compra.md).

## Limite de pedidos

Todo pedido à API passa por `LimiteDePedidos`, um filtro do Spring Security entre a conferência de CSRF e o login. Ele conta em memória, por endereço ou por conta, e responde `429` sem deixar o pedido seguir. Regras e custos: [decisão 17](decisoes/017-limite-de-pedidos.md).

## O cadastro

A cabine (`/cabine`) chama as rotas de `/admin`. `AdministracaoController` valida, `AdministracaoService` abre a transação e traduz o "não" do banco em uma explicação, e `AdministracaoRepository` tem o SQL.

O que o banco garante, mesmo sem o Java:

| Regra | Quem garante |
|---|---|
| O horário, a sala e o evento de uma sessão não mudam | a API não tem permissão nessas colunas |
| Sessão com ingresso válido não é cancelada, e sessão cancelada não vende | chave estrangeira `reserva_sessao_nao_cancelada` |
| Duas sessões não ocupam a mesma sala | restrição `sessao_sem_sobreposicao` |
| A duração usada nessa conta é a do evento | gatilhos `sessao_copia_duracao` e `evento_muda_duracao` |

Os motivos estão nas decisões [11](decisoes/011-cadastro-sem-apagar.md) e [12](decisoes/012-sala-sem-sobreposicao.md).

## O caminho de uma compra

1. O navegador sorteia o código da compra e envia `POST /reservas` com ele, a sessão, os lugares, o nome e o preço que está na tela.
2. O Spring Security confere o código anti-CSRF e quem está conectado. Sem isso, a resposta é `403` ou `401`, e nada é gravado.
3. `LimiteDoCorpo` recusa corpos acima de 16 KB, e `ReservaController` valida o pedido: de 1 a 6 lugares e nome com até 80 caracteres, com ao menos uma letra e sem caracteres invisíveis.
4. `ReservaService` abre a transação e procura uma compra da pessoa com o mesmo código. Se já existe, devolve o código e para aqui. Se o código é da compra de outra pessoa, recusa com `409`.
5. `ReservaTemporariaService` guarda os lugares pedidos, do mesmo jeito que o botão "Guardar lugares". Se um foi vendido ou é de outra pessoa, recusa com `409`.
6. `ReservaRepository` grava todos os lugares com um único `INSERT`. O comando só encontra lugares da sala daquela sessão, só se ela não foi cancelada nem começou, se o evento está publicado e se o preço é o que a pessoa viu.
7. O serviço compara quantos lugares foram gravados com quantos foram pedidos. Se faltou algum, desfaz tudo e responde `404`, ou `412` se foi o preço que mudou.
8. `PagamentoRepository` grava o [pagamento simulado](decisoes/015-pagamento-simulado.md), com a soma dos preços gravados. Se o pedido diz que o cartão recusa, tudo é desfeito e a resposta é `402`.
9. Se deu certo, a reserva temporária é apagada e a API responde `201` com o código.

## O caminho de um cancelamento

`ReservaService.cancelar` entra na fila do código, confere o dono, trava a sessão, marca as reservas e estorna o pagamento, em uma transação. O administrador com devolução faz o mesmo para a sessão inteira, em `AdministracaoService.cancelarSessao`. As travas estão na [decisão 16](decisoes/016-cancelamento-sem-apagar.md).

## Quando a resposta não chega

A rede pode cair depois da gravação. Nesse caso, ou se vier um erro `5xx`, a tela consulta `GET /reservas/{codigo}`:

- a compra existe: a tela abre o ingresso;
- não existe: a tela avisa e mantém nome e lugares. Tentar de novo usa o mesmo código, então não há compra em dobro;
- a consulta também falhou: a tela diz que ainda não sabe e pergunta de novo a cada 10 segundos;
- o acesso venceu no meio: a tela pede para entrar de novo e, na volta, procura a compra com o mesmo código.

A compra em andamento (lugares, nome e código) fica no `sessionStorage` da aba, uma por sessão, até terminar ou a pessoa sair da conta. O código é guardado antes do envio, então recarregar a página no meio dele também cai neste caminho.

O motivo dessa escolha está na [decisão 7](decisoes/007-codigo-gerado-pelo-cliente.md).

## Quando o banco falha

A API espera até 5 segundos por uma conexão livre e até 10 por uma resposta do banco (`socketTimeout`). Sem o segundo limite, uma conexão congelada prenderia o pedido para sempre. Ao estourar o tempo, `FalhasDoBanco` responde `503` e pede para tentar de novo, sem afirmar que nada foi gravado. O acesso de quem está conectado é lido antes de o pedido chegar a um controller; `FalhasNosFiltros` dá a mesma resposta quando a falha acontece ali, ou depois, ao gravar o acesso.

Dois casos raros escapam, com o banco parado e muita gente ao mesmo tempo. Se parte de uma resposta grande já saiu, não dá mais para trocá-la, e a conexão é cortada. E, se gravar o acesso falha enquanto a API envia a resposta de outro erro ou uma resposta grande e correta, como a de `GET /sessoes`, pode sair `500`. Nenhum dos dois diz se a compra foi gravada, e a tela trata ambos como falta de resposta.

As migrações não têm limite de tempo, porque podem demorar mais: se o banco congelar durante uma delas, o playbook espera até alguém interromper.

## Dois pedidos ao mesmo tempo

Ana e Bruno pedem o lugar A10 da mesma sessão no mesmo instante.

```mermaid
sequenceDiagram
    actor Ana
    actor Bruno
    participant API
    participant DB as PostgreSQL

    Ana->>API: POST /reservas (A10)
    Bruno->>API: POST /reservas (A10)
    API->>DB: guarda A10 (Ana)
    API->>DB: guarda A10 (Bruno)
    Note over DB: O pedido de Bruno espera:<br/>já existe um A10 sendo gravado
    API->>DB: vende A10 e COMMIT (Ana)
    DB-->>API: gravado
    API-->>Ana: 201 e o código
    DB-->>API: A10 já vendido
    API-->>Bruno: 409 Assento já reservado
```

Se a compra de Ana falhasse antes do `COMMIT`, a de Bruno seguiria e seria gravada.

A guarda evita que as duas compras cheguem juntas à venda, mas quem garante que o lugar não é vendido duas vezes continua sendo a restrição `reserva_assento_unico`.

Os lugares são gravados sempre em ordem de `id`. Assim, duas compras com lugares em comum disputam esses lugares na mesma ordem, o que evita que uma fique esperando a outra em círculo (*deadlock*). O `demo.sql` segue a mesma ordem.

## Construção da imagem

O `Containerfile` tem três etapas:

1. **Node 24** instala as dependências e constrói as telas.
2. **OpenJDK 25** baixa as dependências, recebe as telas em `src/main/resources/static` e gera o `.jar`.
3. **OpenJDK 25 runtime** recebe só o `.jar`. É a única etapa que vira a imagem final, e roda com o usuário 185, sem root.

As dependências são copiadas antes do código. Se só o código mudou, o Podman reaproveita as etapas anteriores e não baixa tudo de novo.

## O playbook

`ansible/site.yml` chama duas roles:

| Role | Usa `sudo` | O que faz |
|---|---|---|
| `servidor` | sim | Instala o Podman e a coleção do Ansible para ele, e liga o *linger* do usuário |
| `bilheteria` | não | Cria volume, segredos, pod e banco, constrói a imagem, faz backup, migra o banco, troca a API (ou volta à anterior) e ativa o início automático e o backup diário |

A ordem da role `bilheteria`:

1. Confere se as duas senhas estão no cofre e se servem. Se não, para antes de mexer em qualquer coisa.
2. Cria volume, segredos, pod e banco, e espera o banco aceitar conexões.
3. Garante que o banco exige senha em `localhost`, também em volumes antigos.
4. Confere a senha do dono e a altera se for diferente da do cofre.
5. Instala os programas de backup e, na primeira vez, marca como `:boa` a imagem que já estava no ar e respondendo.
6. Constrói a imagem. Se falta aplicar uma migração, faz um backup; sem ele, para.
7. Migra o banco. Se falhar, a API anterior continua no ar, e o playbook mostra o código de saída e as últimas 20 linhas.
8. Apaga configurações gravadas no papel da API, se houver, e dá a ele login e senha.
9. Troca a API, se preciso, e espera `/actuator/health` e `/sessoes` responderem; com imagem nova, espera mais 30 segundos e confere que ela não caiu. Se falhar, [volta à anterior](decisoes/021-voltar-a-versao-anterior.md) e termina em erro.
10. Marca a imagem que respondeu como `:boa`, e a de antes como `:anterior`.
11. Ativa a [unidade que liga o pod](decisoes/022-inicio-automatico.md) e o temporizador do [backup](decisoes/023-backup-e-restauracao.md).

A imagem é reconstruída a cada execução, mas o cache produz a mesma imagem quando nada mudou. A API só é recriada quando o container em execução difere do que deveria ser: outra imagem (`image_strict`) ou outra senha (a etiqueta `segredo`, com o número do segredo do Podman). Como a comparação é com o container, e não com o que mudou nesta execução, uma execução interrompida se resolve rodando o playbook de novo.

Para rodar só a segunda parte, sem `sudo`:

```bash
ansible-playbook -i ansible/inventory.ini ansible/site.yml --tags bilheteria --ask-vault-pass
```
