# Bilheteria

Site e API de venda de ingressos para cinema e teatro. A pessoa escolhe a sessão, marca até seis lugares no mapa da sala, entra na conta, guarda os lugares por 10 minutos, faz um pagamento simulado e recebe um ingresso com código. Cada um só vê os próprios ingressos, e pode cancelar uma compra antes da sessão.

Projeto de estudo, em desenvolvimento. A programação é fictícia, o pagamento é simulado e nada é cobrado.

![Letreiro com as próximas sessões, cartazes de cinema e palco de teatro](docs/imagens/inicio.png)

| Escolha dos lugares | Ingresso |
|---|---|
| ![Mapa de lugares em curva, com o palco no alto](docs/imagens/lugares.png) | ![Ingresso com canhoto, lugares e código](docs/imagens/ingresso.png) |

O administrador tem a cabine, onde cria eventos, salas e sessões:

![Cabine: cartaz do evento, ficha para preencher e agenda de sessões](docs/imagens/cabine.png)

## A regra central

**O mesmo assento nunca é vendido duas vezes na mesma sessão, mesmo com pedidos simultâneos.**

Quem garante isso é o banco. A tabela `reserva` tem um índice único em `(sessao_id, assento_id)`, que conta só as reservas não canceladas. A API não pergunta antes se o lugar está livre, porque outro pedido poderia passar entre a pergunta e a gravação. Ela tenta gravar: o PostgreSQL aceita a primeira reserva e recusa as outras, que recebem `409 Conflict`.

Em uma compra de vários lugares, ou a pessoa fica com todos, ou com nenhum.

O teste `ReservaConcorrenteTest` dispara 50 pedidos simultâneos para o mesmo assento:

| Banco | Reservas gravadas |
|---|---|
| Com a restrição única | 1 |
| Sem a restrição (removida só para comparar) | 50 |

Se a rede cair no meio da compra, a tela descobre pelo código se ela foi gravada, e repetir o pedido não compra duas vezes. Veja a [decisão 7](docs/decisoes/007-codigo-gerado-pelo-cliente.md).

Em um teste de carga com 500 pessoas ao mesmo tempo, no uso normal e disputando a mesma sala, não houve lugar vendido duas vezes nem erro do site, e o p95 ficou abaixo de 150 ms em todas as rotas (24/12/2026, k6 na mesma máquina, com o limite de pedidos aumentado). [Os números e como repetir](docs/etapas/09-carga.md). Ter 500 pessoas conectadas não é receber 500 pedidos no mesmo instante: no uso normal foram uns 115 por segundo, e quando as 500 pediram juntas os mesmos lugares só uma levou, com a resposta da compra em até 2,6 s (p95).

## Tecnologias

- **API:** Java 25, Spring Boot 4.2, Spring Security, Spring Session, Flyway, springdoc (OpenAPI)
- **Banco:** PostgreSQL 18
- **Telas:** React, TypeScript e Vite
- **Infraestrutura:** Podman sem root, imagens UBI 10 e Ansible; arquivos para OpenShift

## Como rodar

O projeto foi feito e testado no Fedora 45. No servidor, só o Podman e o Ansible são necessários: Node e Maven rodam dentro da construção da imagem.

### Em uma máquina nova

Instale o Ansible e a coleção do Podman. A coleção precisa existir antes, porque o Ansible confere todos os módulos antes de executar a primeira tarefa.

```bash
sudo dnf install git ansible-core ansible-collection-containers-podman
git clone https://github.com/nobony/bilheteria.git
cd bilheteria
```

O banco tem duas senhas: a do dono, usada só nas migrações, e a do papel com que a API entra. As duas ficam em `ansible/group_vars/bilheteria/vault.yml`, criptografadas com a senha de cofre do autor. Troque esse arquivo por um seu, com senhas sorteadas:

```bash
{ echo "vault_db_senha: \"$(head -c 24 /dev/urandom | base64 -w0)\""
  echo "vault_api_senha: \"$(head -c 24 /dev/urandom | base64 -w0)\""
} | ansible-vault encrypt --output ansible/group_vars/bilheteria/vault.yml
```

O comando pede para você criar a senha do cofre. Guarde-a: ela será pedida sempre que o playbook rodar. As senhas do banco não aparecem na tela nem são gravadas em texto aberto.

### Subir tudo

```bash
ansible-playbook -i ansible/inventory.ini ansible/site.yml -K --ask-vault-pass
```

O Ansible pede a senha do `sudo` (`-K`), usada só para instalar pacotes e ligar o *linger* do seu usuário, e a senha do cofre. Quando ele terminar, abra <http://localhost:8080>.

O mesmo comando serve para atualizar, e [não desfaz o que um administrador mudou](docs/decisoes/013-demonstracao-nao-desfaz.md). Se nada mudou, ele não troca nenhum container; só a programação fictícia ganha os dias que faltam. Se o código mudou, ele reconstrói a imagem, migra o banco e troca só o container da API, que fica alguns segundos fora do ar. Se falta aplicar uma migração, ele antes faz um backup. Se a migração falhar, ele para antes da troca, e a API anterior continua no ar. Se a API nova não responder, ou cair nos 30 segundos seguintes, ele [põe a anterior de volta](#voltar-à-versão-anterior) e termina em erro.

Os valores padrão (nomes, portas, imagem e perfil) estão em `ansible/roles/bilheteria/defaults/main.yml`. Para subir sem a programação fictícia, acrescente `-e bilheteria_perfil=`. Isso não apaga a programação que já foi criada.

A programação fictícia cobre 30 dias e é renovada a cada execução do playbook. Se ele ficar um mês sem rodar, o site fica sem sessões até a próxima vez.

**Trocar uma senha do banco:** mude o valor com `ansible-vault edit ansible/group_vars/bilheteria/vault.yml` e rode o playbook. Ele altera a senha dentro do banco e, se for a da API, recria o container dela. Use aspas, uma linha só e nada de `${`; fora disso, o playbook recusa a senha antes de começar.

Não troque a senha do dono na mesma execução que atualiza de uma versão sem `vault_api_senha`. A API antiga entra no banco como dono: se a migração falhar depois da troca, ela continua no ar, mas sem acesso ao banco. Atualize primeiro e troque a senha depois.

### Ligar sozinho depois de reiniciar

O playbook deixa o site ligando sozinho quando o Linux liga, sem ninguém entrar na conta. Para ver ou desligar isso:

```bash
systemctl --user status bilheteria.service
systemctl --user disable bilheteria.service
```

**No Windows com WSL** há um passo que o playbook não faz: o Windows não liga o WSL sozinho, e o WSL se desliga quando nada no Windows o usa, [mesmo com serviços do systemd rodando](https://learn.microsoft.com/en-us/windows/wsl/systemd). Basta abrir um terminal do Fedora, e o site volta. Para ligar ao entrar no Windows, um comando como este, no PowerShell como administrador, cria uma tarefa que mantém o WSL aberto (**não foi testado neste projeto**; troque o nome da distribuição pelo seu):

```powershell
schtasks /create /tn Bilheteria /sc onlogon /tr "wsl.exe -d FedoraLinux-45 --exec sleep infinity"
```

### Voltar à versão anterior

Se a versão nova não responde, ou cai logo depois, o playbook volta sozinho. Se o defeito só apareceu depois, na pasta do projeto:

```bash
ansible-playbook ansible/voltar.yml
```

Volta a API com as telas; o banco continua como está. O código da pasta continua o novo, então **rodar o `site.yml` põe a versão nova outra vez**: volte o código antes (`git revert`). A volta é [recusada](docs/decisoes/021-voltar-a-versao-anterior.md) quando a versão anterior mostraria dados errados com o banco atual. Voltar a versão também **pode reabrir uma falha** que a nova tinha corrigido.

### Backup e restauração

O banco é copiado todo dia, e antes de cada migração, para `~/backups/bilheteria/`. São guardadas 7 cópias de cada tipo. Elas têm os e-mails, as senhas embaralhadas e os códigos das compras, e não têm os acessos (quem estava conectado): só o seu usuário lê.

```bash
systemctl --user start bilheteria-backup.service    # fazer um backup agora
systemctl --user status bilheteria-backup.service   # o último deu certo?
journalctl --user -u bilheteria-backup.service      # o que ele disse
ls -l ~/backups/bilheteria/
```

Para restaurar, escolha o arquivo:

```bash
bash ~/.local/share/bilheteria/restaurar.sh ~/backups/bilheteria/ARQUIVO.dump
```

> **Restaurar um arquivo é executar o que há dentro dele, com poder total sobre o banco, antes mesmo da confirmação.** Só restaure um arquivo seu, guardado em um lugar que só você altera.

O programa lê o arquivo em um banco separado, mostra quantos lugares vendidos há no banco atual e no arquivo, e só troca se você escrever o nome da instalação (`bilheteria`). Aí ele para a API, faz um backup do banco atual, troca os bancos e liga a API, o que pode levar uns 2 minutos. O banco antigo continua no servidor, sem acesso para a API: para voltar a ele, restaure o arquivo `antes-de-restaurar`.

Quem estava conectado precisa entrar de novo. A restauração devolve o passado inteiro: **senhas antigas voltam a valer, contas apagadas reaparecem e quem deixou de ser administrador volta a ser.** Confira isso depois. Se o programa for interrompido à força (terminal fechado, máquina desligada), rode o playbook: ele liga a API de novo.

Em uma máquina nova, rode o playbook primeiro (ele cria o banco e os papéis) e restaure depois. O backup fica na mesma máquina e sem cifra: **copie-o para outro lugar** se os dados importarem.

### Virar administrador

Toda conta nasce de cliente, e a API não tem permissão para mudar isso. Crie a conta pelo site e promova-a como dono do banco:

```bash
podman exec -i bilheteria-db psql -U bilheteria -v email='voce@exemplo.com' <<'SQL'
update usuario set papel = 'administrador' where lower(email) = lower(:'email');
SQL
```

A resposta certa é `UPDATE 1`. `UPDATE 0` quer dizer que não há conta com esse e-mail. Vale na hora, sem sair e entrar. Para desfazer, troque `administrador` por `cliente`. O link **Cabine** aparece no topo do site ao recarregar a página.

O e-mail foi escrito por outra pessoa, e o comando roda com todos os poderes. Por isso ele vai em uma variável (`-v` e `:'email'`), que o `psql` trata como texto, e não colado no meio do SQL. Troque só o que está entre as aspas.

### Ver o que os administradores mudaram

Cada mudança feita na cabine deixa uma linha que a API não consegue alterar nem apagar:

```bash
podman exec bilheteria-db psql -U bilheteria -c "
  select quando at time zone 'America/Sao_Paulo' as quando, email, acao
  from registro_admin join usuario on usuario.id = usuario_id order by quando desc limit 20"
```

### Passar uma compra antiga para uma conta

As compras feitas antes de existir login não têm dono: os lugares continuam ocupados, mas o ingresso não abre pelo site. Os códigos guardados no navegador aparecem em "Meus ingressos". Para ligar uma compra a uma conta:

```bash
podman exec -i bilheteria-db psql -U bilheteria -v email='voce@exemplo.com' -v codigo='CODIGO-DA-COMPRA' <<'SQL'
update reserva set usuario_id = usuario.id from usuario
where lower(usuario.email) = lower(:'email') and codigo = :'codigo' and usuario_id is null;
SQL
```

O número depois de `UPDATE` é a quantidade de lugares da compra. `UPDATE 0` quer dizer que a conta não existe, que o código está errado ou que a compra já tem dono.

### Acrescentar a senha da API ao cofre

Só para quem já tinha um cofre com `vault_db_senha` e atualizou o código. Sem a senha nova, o playbook para antes de mexer nos containers. Na pasta do projeto:

```bash
cofre=ansible/group_vars/bilheteria/vault.yml
aberto=$(ansible-vault decrypt --output - "$cofre") &&
  printf '%s\nvault_api_senha: "%s"\n' "$aberto" "$(head -c 24 /dev/urandom | base64 -w0)" |
  ansible-vault encrypt --output "$cofre"
unset aberto
```

A senha do cofre é pedida três vezes: uma para abrir e duas para fechar. Use a mesma. O conteúdo aberto fica só na memória do terminal, e nenhum valor aparece na tela.

O playbook também corrige os volumes antigos, em que o PostgreSQL aceitava conexões por `localhost` sem conferir a senha.

## Publicar no OpenShift

Os arquivos de `openshift/` publicam o site no [Developer Sandbox](https://developers.redhat.com/developer-sandbox) da Red Hat, um OpenShift gratuito por 30 dias. **Nunca foram publicados lá:** foram testados em um cluster local, com o roteador do OpenShift. O que isso prova e o que não prova está no [registro da etapa](docs/etapas/11-openshift.md).

**O que depende de você:** criar a conta (a Red Hat pede um telefone para conferir) e instalar o `oc`, o programa de linha de comando do OpenShift.

1. Crie a conta em <https://developers.redhat.com/developer-sandbox> e abra o console do OpenShift.
2. Baixe o `oc` pelo console (menu **?**, **Command line tools**) e coloque-o em uma pasta do `PATH`.
3. No console, clique no seu nome, **Copy login command**, e rode o comando no terminal. Ele tem um token: **não o guarde em arquivo do projeto nem o mostre**.
4. O OpenShift constrói a imagem a partir do ramo `main` do GitHub. Se você mudou o código, envie-o antes.
5. Na pasta do projeto, no Linux ou no WSL:

```bash
bash openshift/publicar.sh
```

Ele sorteia as senhas do banco, cria o banco, constrói a imagem (vários minutos), migra, sobe a API e escreve o endereço `https://...`. Rodar de novo atualiza. Se a migração falhar, ou a versão nova não ficar pronta, a que está no ar continua. Não rode duas publicações ao mesmo tempo.

**Para virar administrador,** crie a conta pelo site e rode, trocando o e-mail:

```bash
oc exec -i statefulset/bilheteria-db -- psql -U bilheteria -v email='voce@exemplo.com' <<'SQL'
update usuario set papel = 'administrador' where lower(email) = lower(:'email');
SQL
```

**O Sandbox desliga tudo de tempos em tempos** ([os pods são apagados depois de 12 horas](https://developers.redhat.com/developer-sandbox/FAQ)). Para religar, sem construir de novo:

```bash
oc scale statefulset/bilheteria-db deployment/bilheteria-api --replicas=1
```

| Para | Comando |
|---|---|
| Ver o que está no ar | `oc get pods,route` |
| Ler o registro da API | `oc logs deployment/bilheteria-api` |
| Voltar à versão anterior da API | `oc rollout undo deployment/bilheteria-api` (antes, leia a [decisão 24](docs/decisoes/024-publicar-no-openshift.md)) |
| Tirar uma cópia do banco | `oc exec statefulset/bilheteria-db -- pg_dump -U bilheteria -Fc --exclude-table-data='spring_session*' bilheteria > bilheteria.dump` |
| Ter duas cópias da API | `oc scale deployment/bilheteria-api --replicas=2` (o limite de pedidos dobra) |

Para tirar o site do ar, **mantendo os dados**:

```bash
oc delete -k openshift
oc delete deployment/bilheteria-api job/bilheteria-migracao
oc delete -f openshift/imagem.yaml
```

Os dados e as senhas só saem com o comando abaixo, **que não tem volta**:

```bash
oc delete pvc/dados-bilheteria-db-0 secret/bilheteria-banco-dono secret/bilheteria-banco-api
```

A cópia do banco tem os e-mails e as senhas embaralhadas: não a envie ao Git.

## Como desenvolver

Requisitos: o banco no ar (comando acima), JDK 25 (`sudo dnf install java-25-openjdk-devel`) e Node 24.

API, na porta 18080 para não disputar a 8080 com o container:

```bash
export DB_API_SENHA=$(podman secret inspect --showsecret --format '{{.SecretData}}' bilheteria_api_senha)
SERVER_PORT=18080 ./mvnw spring-boot:run
```

A API não cria tabelas. Se você escreveu uma migração, aplique-a antes, como dono do banco. O comando termina sozinho:

```bash
export DB_SENHA=$(podman secret inspect --showsecret --format '{{.SecretData}}' bilheteria_db_senha)
SPRING_PROFILES_ACTIVE=migracao,demo ./mvnw spring-boot:run
```

Telas, em outro terminal:

```bash
cd web
npm ci
npm run dev
```

Abra <http://localhost:5173>. O Vite encaminha para a API as chamadas a `/eventos`, `/sessoes`, `/reservas`, `/conta` e `/admin`.

Este modo usa o mesmo banco do container: as compras feitas aqui aparecem lá.

## Como testar

Os testes usam um banco separado. Crie-o uma vez:

```bash
podman exec bilheteria-db createdb -U bilheteria bilheteria_teste
```

Depois, com `DB_API_SENHA` e `DB_SENHA` definidas como acima (os testes preparam os dados como dono e exercitam a API com o papel dela):

```bash
./mvnw test
```

As telas têm testes próprios, com um navegador de verdade sobre a imagem pronta. Só precisam do Podman:

```bash
podman build -t bilheteria-api .
bash scripts/testar-telas.sh localhost/bilheteria-api
```

O que os testes cobrem e o que foi medido à parte está em [docs/testes.md](docs/testes.md).

A cada push na `main` e em cada pull request, o GitHub Actions roda os testes da API, constrói as telas, confere o Ansible com o `ansible-lint`, constrói a imagem, testa-a em um banco vazio e usa as telas dela com um navegador.

## Mapa das pastas

| Caminho | O que tem |
|---|---|
| `src/main/java` | API em Spring Boot |
| `src/main/resources/db/migration` | Tabelas do banco, em ordem de criação (Flyway) |
| `src/main/resources/demo.sql` | Programação fictícia do perfil `demo` |
| `src/test` | Testes da API, inclusive os de concorrência |
| `web/` | Telas em React |
| `e2e/` | Testes das telas com Playwright. Ficam fora da imagem |
| `Containerfile` | Receita da imagem: constrói as telas, depois a API |
| `ansible/` | Instala os pacotes, sobe o banco, migra, sobe a API, cuida do backup e da volta de versão |
| `openshift/` | Publica no OpenShift: YAML, `publicar.sh` e, em `teste/`, o cluster local de teste |
| `.github/workflows/ci.yml` | Verificações automáticas |
| `AGENTS.md` | Regras, comandos e armadilhas para quem vai mexer |
| `scripts/` | Verificação da imagem, das telas e da documentação |
| `medicoes/` | Medições de desempenho: roteiros, resultados e como repetir |
| `carga/` | Teste de carga com 500 pessoas, em k6, e a conferência do banco |
| `docs/` | Arquitetura, API, testes, design system e decisões |

## Documentação

- [Por onde começar](docs/README.md)
- [Como foi feito, inclusive o uso de IA](docs/como-foi-feito.md)
- [Arquitetura](docs/arquitetura.md)
- [API](docs/api.md). Com o site no ar, a referência interativa (OpenAPI) fica em `http://localhost:8080/swagger-ui.html`
- [Testes](docs/testes.md)
- [Design system](docs/design-system.md)
- [Decisões](docs/decisoes/README.md)

## Limites atuais

**Antes de publicar na internet, seria preciso resolver:**

- **O [limite de pedidos](docs/decisoes/017-limite-de-pedidos.md) é simples.** Zera quando a API reinicia, e nesta instalação todos os visitantes chegam com o mesmo endereço: um abusador esgota a cota dos outros. O uso normal também pesa: cada mapa de lugares aberto consulta cerca de 6 vezes por minuto, e uns 100 mapas de visitantes já gastariam as 600 leituras por minuto (estimativa, não medida com 100). No [teste de carga](docs/etapas/09-carga.md#os-outros-cenários), com 500 pessoas no mesmo endereço, 400 logins e cerca de metade dos pedidos foram recusados. Quem tem muitos endereços ou contas ganha várias cotas, e atrás de um proxy é preciso configurar de onde vem o endereço (no OpenShift, [já está](docs/decisoes/026-endereco-do-visitante-atras-do-roteador.md)).
- **Um cliente pode esgotar a sala.** O limite de seis lugares vale por compra, e nada impede várias compras seguidas.
- **Dá para segurar lugares sem comprar.** Basta guardar de novo quando o prazo acaba, soltar e guardar outra vez, passar por outra sessão (os três recomeçam os 10 minutos; "Trocar lugares" é soltar e guardar de novo) ou usar várias contas. Com duas abas em sessões diferentes, guardar em uma solta o que a outra tinha. O limite de pedidos não impede isso: renovar pede poucos pedidos.
- **O e-mail não é confirmado.** Dá para criar conta com o endereço de outra pessoa, e o cadastro revela se um e-mail já tem conta.
- **Não dá para trocar nem recuperar a senha, nem apagar a conta pelo site.** Quem apagar uma conta direto no banco precisa apagar também os acessos dela em `spring_session`; senão, a pessoa continua conectada e recebe erro `500` ao comprar. Senhas comuns também não são recusadas; só o tamanho é conferido.
- **No Podman: uma máquina só, sem HTTPS, e aberta apenas em `127.0.0.1`.** Com HTTPS, a API precisa de `COOKIE_SEGURO=true`, que o playbook ainda não define. Os arquivos do OpenShift definem.
- **Restaurar um backup executa o conteúdo do arquivo** como dono do banco, antes da confirmação. Nada confere de onde ele veio ([decisão 23](docs/decisoes/023-backup-e-restauracao.md)).
- **O backup fica na mesma máquina, sem cifra,** e perde até um dia de vendas. Nada avisa quando ele falha: é preciso [olhar](#backup-e-restauração). Os bancos deixados por restaurações ocupam disco até alguém apagá-los. Um banco esvaziado por engano continua gerando cópias, que em 7 dias empurram as boas para fora.

**Funcionamento:**

- **Uma versão nova que não sobe ainda deixa o site fora do ar por um tempo,** até o playbook desistir dela (cerca de um minuto e meio) e ligar a anterior. E se a anterior for mais antiga que o cancelamento, ele não volta, e o site fica fora do ar.
- **A volta automática só olha se a API responde.** Um defeito que não impede isso passa, e a volta é [manual](#voltar-à-versão-anterior). Só dá para voltar uma versão. A volta de versão e o início automático não têm teste automático na CI: foram [provados à mão](docs/etapas/10-implantacao.md#provas).
- **No Windows, o site não liga sozinho** sem uma [tarefa do Windows](#ligar-sozinho-depois-de-reiniciar) que o projeto não cria nem testou.
- **Marcar no mapa não segura o lugar.** Ele fica guardado depois de "Guardar lugares", por 10 minutos, e só é seu depois de confirmar.
- **Os lugares guardados contam como ocupados no catálogo também para quem os guardou.** Quem guardou os últimos vê "Esgotado" na página do evento, mas a sessão continua abrindo.
- **Durante a atualização, a API anterior ignora o que está guardado.** O banco continua impedindo a venda dupla.
- **O pagamento é simulado.** Não há cartão nem dinheiro: a pessoa escolhe se o cartão de mentira aprova ou recusa. O que faltaria para cobrar de verdade está na [decisão 15](docs/decisoes/015-pagamento-simulado.md).
- **Cancela-se a compra inteira,** só antes do horário da sessão, e até 10 compras por conta em 24 horas. Não dá para cancelar um lugar só nem trocar de lugar ou de sessão.
- **Com várias contas ainda dá para encher o banco** comprando e cancelando. O limite de pedidos só reduz a velocidade.
- **"Meus ingressos" não tem paginação:** vem tudo de uma vez.
- **As telas só são testadas no Chromium,** e sem comparar aparência. O que os testes deixam de fora está em [docs/testes.md](docs/testes.md#as-telas).
- **Ao atualizar de antes do cancelamento (etapa 5),** a API anterior mostra um ingresso cancelado como válido e o lugar como ocupado enquanto a atualização não termina.
- **O cadastro é simples.** De uma sessão só muda o preço, e de uma sala não muda nada: para corrigir, cancela-se ou arquiva-se e cria-se outra. Não dá para repetir uma sessão em vários dias de uma vez, apagar um rascunho nem enviar a imagem de um cartaz. Se o acesso vence no meio de um formulário da cabine, o que não foi salvo se perde.
- **Uma API invadida consegue estragar a programação,** e cancelar ingressos, mas não apagá-los nem mudar o que está escrito neles. Também consegue gravar um pagamento sem venda ou um estorno sem cancelamento; não altera valor, não apaga e não desfaz. A lista exata está na [decisão 8](docs/decisoes/008-papel-da-api-e-migracao-separada.md#o-que-uma-api-invadida-ainda-consegue).
- **O OpenShift só foi testado localmente.** Nada foi publicado no Developer Sandbox: a construção da imagem lá, o endereço do visitante atrás do roteador deles e as cotas não foram conferidos.
- **No OpenShift, conexões lentas vindas de quatro ou mais endereços ainda derrubam o site.** O roteador limita cada endereço a 60 conexões em atendimento ([decisão 26](docs/decisoes/026-endereco-do-visitante-atras-do-roteador.md)). Se o roteador do Sandbox enxergar o endereço de um balanceador, e não o do visitante, as 60 são de todos juntos: um só abusador tira o site do ar, e muito movimento também é recusado. Isso não foi conferido.
- **No OpenShift** há uma cópia do banco, sem backup automático; o Sandbox desliga o site e expira; e, lá dentro do projeto, as regras de rede não separam um pod do outro ([decisão 26](docs/decisoes/026-endereco-do-visitante-atras-do-roteador.md)).

## Licenças de terceiros

A fonte [Archivo](https://github.com/Omnibus-Type/Archivo) é distribuída junto com o site sob a SIL Open Font License 1.1. O texto está em `web/public/licencas/archivo-OFL.txt` e, no site, em `/licencas/archivo-OFL.txt`.

A página da documentação usa o [springdoc-openapi](https://github.com/springdoc/springdoc-openapi) e o [Swagger UI](https://github.com/swagger-api/swagger-ui), dentro da imagem, sob a Apache License 2.0.
