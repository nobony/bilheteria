# Etapa 11: OpenShift

Situação: concluída em 25/12/2026. **Testada só em um cluster local; nada foi publicado.**

## Problema

O site só sabia rodar em uma máquina, com Podman e Ansible. Não havia como publicá-lo em um OpenShift.

## O que mudou

- `openshift/` publica o banco, a migração, a API e o endereço com HTTPS, com um comando: `bash openshift/publicar.sh`. O passo a passo está no [README](../../README.md#publicar-no-openshift).
- Os pods rodam com um usuário sorteado, sem privilégio, sem escrever na própria raiz e sem token do cluster.
- Atrás do roteador, cada visitante continua com a própria cota de pedidos. No código Java, nada mudou: é uma variável no `api.yaml`, um teste e um comentário.
- A CI confere o formato dos YAML e a sintaxe dos scripts.

## Decisões

[24](../decisoes/024-publicar-no-openshift.md) (imagem e ordem da publicação), [25](../decisoes/025-banco-e-segredos-no-openshift.md) (banco e senhas) e [26](../decisoes/026-endereco-do-visitante-atras-do-roteador.md) (endereço do visitante).

## O Developer Sandbox

Conferido em 25/12/2026, sem entrar na conta.

| O quê | Valor | Fonte |
|---|---|---|
| Duração | 30 dias; dá para exportar e começar outra | [FAQ](https://developers.redhat.com/developer-sandbox/FAQ) |
| Pods | "automatically deleted after running for 12 consecutive hours" | FAQ, e o `Idler` de 43.200 s na [configuração da plataforma](https://github.com/codeready-toolchain/host-operator/blob/master/deploy/templates/nstemplatetiers/base1ns/cluster.yaml) |
| Memória, processador e disco | 30 GiB, 3 CPUs reservadas e 80 GiB de volumes; construções à parte, 14 GiB | [configuração da plataforma](https://github.com/codeready-toolchain/host-operator/blob/master/deploy/templates/nstemplatetiers/base1ns/ns_dev.yaml). Pode não ser a que a sua conta usa: confira com `oc describe quota` |
| Limite de um container que não pede nada | 1 CPU e 1.000 MiB | o mesmo arquivo. Por isso o `BuildConfig` pede o próprio limite |
| Rede dentro do projeto | liberada entre os pods | o mesmo arquivo |
| Imagens próprias | a FAQ diz que "Custom images may be automatically shut down", em uma resposta sobre máquinas virtuais | FAQ. Não se sabe se vale para estes pods |

O site pede 150m de CPU e 512 MiB somando API e banco (o dobro durante uma atualização, menos o banco).

## O cluster de teste

O plano era um MicroShift em container. O [jeito oficial](https://github.com/microshift-io/microshift) exige `sudo` e módulos do kernel (`openvswitch`) que não estavam carregados e que um usuário comum não carrega. Ficou o [kind](https://kind.sigs.k8s.io/docs/user/rootless/) sem root, com:

- o **roteador de verdade do OpenShift** (`quay.io/openshift/origin-haproxy-router:5.0`) e a definição de `Route` do repositório [openshift/router](https://github.com/openshift/router/tree/release-5.0/deploy);
- a **SCC imitada:** PodSecurity `restricted` recusa o que pede privilégio, e uma regra de admissão põe em cada pod o usuário 54321, do grupo 0;
- as `NetworkPolicy` aplicadas pelo kindnet.

Para repetir, em um Linux com Podman sem root: baixe `kind` 0.33.0 e `oc` 5.0.6 das páginas oficiais, confira as somas, ponha em `~/tmpclaude-e11/bin` e rode `bash openshift/teste/montar.sh` e `bash openshift/teste/provar.sh`. `bash openshift/teste/apagar.sh` apaga o cluster. Nada é escrito em `~/.kube`.

## O que a revisão e o ataque acharam

Corrigido em 25/12/2026 por quem não escreveu nem revisou, e conferido no mesmo dia rodando todas as provas abaixo de novo.

| Achado | Como ficou |
|---|---|
| (segurança média) 230 logins de uma máquina, mandando o corpo bem devagar, prendiam a API: os outros recebiam `503` | Limite de conexões por endereço na `Route` ([decisão 26](../decisoes/026-endereco-do-visitante-atras-do-roteador.md)). Vários endereços ainda derrubam ([limites](../../README.md#limites-atuais)) |
| A volta automática podia voltar para uma versão que nunca ficou pronta e dizer que deu certo | O script confere a versão atual antes e a volta depois |
| O nome da imagem ia cru para um `sed`: dava para executar comando e acrescentar YAML | Só letras, números e `. _ / : @ -` |
| Esperando a migração, o script não dizia nada; imagem que não baixa deixava o registro vazio | Mostra o que espera, o pod e o `Job` |
| "Não escreve na raiz" era provado em uma pasta que o usuário não escreveria de qualquer jeito | A prova usa `/var/tmp`, aberta a todos |
| `readinessProbe` e `minReadySeconds` podiam sumir sem a prova notar | `provar.sh prontidao` |
| Sem a imagem `v1` no Podman, duas provas falhavam sem explicar | Mensagem com o comando |
| Cópia do banco podia ir para o Git; o `/tmp` da API não tinha tamanho máximo | `*.dump` no `.gitignore`; `sizeLimit` de 64 MiB |
| O teste dizia que o volume passa a ser do `fsGroup`, e no kind não passa | Comentário corrigido; está em "O que não foi provado" |
| A prova da venda deu 98 recusas em vez de 99, uma vez em seis | A outra resposta era um `403`: o teste gravava o mesmo arquivo de cookies em paralelo, e um pedido saía sem o código contra CSRF. Defeito do teste, e nunca houve segunda venda. Corrigido, 32 disputas seguidas deram 1 venda e 99 recusas |
| API antiga atendendo durante a migração, volta sem conferir a migração mínima, duas publicações juntas, etiquetas móveis, saída livre para a internet | Só documentado ([decisão 24](../decisoes/024-publicar-no-openshift.md), [26](../decisoes/026-endereco-do-visitante-atras-do-roteador.md) e [README](../../README.md#publicar-no-openshift)) |

O autor já tinha registrado, e continua valendo: a volta não confere a migração mínima, a rede do Sandbox libera os pods do mesmo projeto e um balanceador pode esconder os endereços.

**Resistiu** (conferido pelas provas abaixo): o `X-Forwarded-For` forjado pela `Route`, o acesso de outro projeto ao banco e à API, o pod privilegiado e as 100 compras do mesmo lugar. **Não foi testado:** tudo o que está em "O que não foi provado", e o ataque de conexões lentas vindo de vários endereços.

## Provas

Medidas em 25/12/2026, no Fedora 45 do WSL. Os números são da rodada do autor.

| Afirmação | Como repetir |
|---|---|
| Do zero (cluster, imagem e publicação), o site responde pela `Route`: 406 s, com a construção em cache | `bash openshift/teste/montar.sh` |
| `http` vai para `https`, o cookie só viaja por `https` e uma compra é feita pela `Route` | bash openshift/teste/provar.sh compra |
| API e banco rodam como usuário 54321, grupo 0, sem escrever na raiz e sem token; um pod privilegiado é recusado | bash openshift/teste/provar.sh seguranca |
| Publicar de novo a mesma versão não muda pods, gerações nem senhas | bash openshift/teste/provar.sh repetir |
| Atualização com um pedido a cada 0,1 s: 509 pedidos, nenhum erro (65 s) | bash openshift/teste/provar.sh atualizar |
| Uma versão que não fica pronta não recebe pedidos (2.033 pedidos, nenhum erro, 256 s até desistir) e o script volta à anterior; com migração errada o `Deployment` nem é tocado | bash openshift/teste/provar.sh quebrada |
| Com duas cópias da API, 100 compras do mesmo lugar, 50 de cada vez: 1 aceita, 99 `409`, uma linha no banco; o acesso vale nas duas | bash openshift/teste/provar.sh venda |
| Apagado o pod do banco, o site volta em segundos sem a API reiniciar; as vendas continuam, inclusive depois de `oc delete -k`; o `pg_dump` de uma linha tem as vendas | bash openshift/teste/provar.sh banco |
| 230 logins lentos de um endereço: outro endereço continua recebendo `200`. Sem o limite na `Route`, `503` | bash openshift/teste/provar.sh lentas |
| Sem o banco, o pod da API sai do ar sem reiniciar; o `Deployment` aplicado tem a `readinessProbe` e o `minReadySeconds` | bash openshift/teste/provar.sh prontidao |
| Publicada uma quebrada por cima de outra interrompida, nada é desfeito, o script diz e a boa continua atendendo; nome de imagem estranho é recusado | bash openshift/teste/provar.sh quebrada |
| 30 cadastros dizendo vir de 30 endereços: 10 recusados. Sem a anotação da `Route`, nenhum | bash openshift/teste/provar.sh endereco_forjado |
| Um pod qualquer e outro projeto não alcançam o banco nem a API; com a regra do Sandbox, um pod do mesmo projeto alcança | bash openshift/teste/provar.sh rede |
| A imagem é construída em 136 s, sem cache, com 3 GiB e 2 CPUs | `podman build --no-cache --memory=3g --cpu-period=100000 --cpu-quota=200000 .` |
| No Podman nada mudou: 275 testes da API e a verificação da imagem passam | `./mvnw test` e `bash scripts/testar-imagem.sh IMAGEM` |

## O que não foi provado

- **Nada rodou no Developer Sandbox,** nem em um OpenShift completo. Ficam sem prova: o `BuildConfig` e o `ImageStream` (só existem no OpenShift, e a CI também não os confere), a construção lá dentro, a SCC real, o endereço que o roteador deles vê, as cotas, o download da imagem do Docker Hub, o desligamento automático e o certificado público.
- A construção foi medida com o Podman local, com os limites do `BuildConfig` (3 GiB e 2 CPUs), e não pelo OpenShift.
- **As permissões do volume sob a SCC real não foram testadas:** no kind o volume é aberto a todos (`0:0`, modo `777`).
- O usuário sorteado foi imitado com um número pequeno (54321). No OpenShift ele passa de um bilhão.
- O teste de carga não foi repetido no cluster.

## O que não deu certo

- **Redes próprias do Podman falham neste WSL** ([decisão 4](../decisoes/004-pod-em-vez-de-rede.md)), e o kind precisa de uma. Funcionou desligando as regras de firewall do Netavark, só para os comandos do teste.
- O usuário 1.000.660.000, como o do OpenShift, não existe dentro de um kind sem root.
- O `router_rbac.yaml` do repositório do roteador não dá acesso aos `EndpointSlice`, e o roteador não ficava pronto.
- O primeiro `montar.sh` completo terminou com o site em `503`: o arquivo do roteador recriava o projeto dele sem o rótulo que a `NetworkPolicy` procura. A ordem foi corrigida. No OpenShift o rótulo é da plataforma.
- Sem `wildcardPolicy` escrita, o roteador recusava a `Route` no teste (no OpenShift a API preenche o valor).
- `oc apply` de novo escreve `statefulset configured` mesmo sem mudança: o cluster acrescenta um campo ao modelo do volume. Nada muda de fato (a geração e os pods continuam os mesmos).

## O que ficou de fora

Backup automático no cluster, réplica do banco, cofre externo, publicação pela CI e domínio próprio.
