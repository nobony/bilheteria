# Testes

## O que é automático

Roda com `./mvnw test` e na CI, a cada push na `main` e em cada pull request.

| Teste | O que garante |
|---|---|
| `ReservaConcorrenteTest` | Com cinco pessoas conectadas. 50 pedidos juntos para o mesmo lugar: um `201` e 49 `409`. 50 compras de 3 lugares disputando 8: só `201` ou `409`, nenhuma pela metade, nenhum lugar repetido. Não prova a proteção contra *deadlock*: [ele passa mesmo sem a ordenação](etapas/00-base.md#o-que-não-deu-certo). Pedidos juntos com o mesmo código: uma compra só, da mesma pessoa ou de pessoas diferentes |
| `AdministracaoTest` | O cadastro pela API. Pergunta ao Spring quais são as rotas de `/admin` e confere que todas barram visitante e cliente. Dados fora da regra, horário com fuso ou no passado, preço quebrado. Depois de toda mudança permitida, o ingresso vendido continua igual. Limites exatos da sobreposição, duração que muda, versão antiga recusada e registro de quem mudou |
| `AdministracaoConcorrenteTest` | Doze sessões sobrepostas criadas juntas: fica uma. Vinte vezes, vender e cancelar sem devolução juntos: nunca os dois. Vender e tirar de cartaz juntos: o que foi vendido vale, e depois ninguém compra |
| `MigracaoDeBancoAntigoTest` | A `V5` em um banco com evento só com nome e sessões já sobrepostas, e a `V7` em um banco com vendas, que ficam iguais. Cria e apaga o banco `bilheteria_teste_migracao` |
| `ReservaTemporariaTest` | As regras dos lugares guardados: prazo, tudo ou nada, uma por pessoa, trocar não ganha tempo, vencido volta a ficar livre no mapa e no catálogo, sessão que não vende, e a compra com e sem guarda. Com threads: 20 pessoas no mesmo lugar e no mesmo lugar vencido (uma consegue), conjuntos sobrepostos e troca de lugar contra quem pede os dois (nenhum erro além de "ocupado"), pedidos juntos da mesma pessoa e compra contra guarda. Não foi conferido se os testes de *deadlock* falham sem a proteção |
| `PagamentoTest` | Pagamento e cancelamento: valor igual à soma, cartão recusado sem vender e sem mexer na guarda, repetir sem cobrar, lugar volta à venda, só a dona e só antes da sessão, compra sem pagamento, sessão com e sem devolução |
| `CancelamentoConcorrenteTest` | Com threads e HTTP: o mesmo código pago 10 vezes juntas, 10 cancelamentos juntos, 20 vezes cancelar contra comprar o mesmo lugar, e o administrador devolvendo a sessão enquanto outros compram e cancelam. Confere que cada compra tem um pagamento, estornado se e somente se cancelada |
| `CompraTest` | As regras da compra: tudo ou nada, preço do dia, sessão que já começou, lugar de outra sala, evento não publicado, pedido repetido, código de outra pessoa e compra de antes das contas |
| `ContratoHttpTest` | As respostas da API a pedidos fora da regra: guarda de lugares (login, CSRF, formato, `409`, mapa sem revelar quem guardou), sete lugares, nome vazio ou com caractere invisível, sessão inexistente, `Accept` errado e corpo grande. Preço que mudou depois de visto. Comprar e ver ingressos sem login, ingresso de outra pessoa igual a inexistente, rotas públicas, rota esquecida que nasce fechada e cabeçalhos de segurança. Falha do banco nos filtros: vira `503`, sem pedaço da resposta anterior, e o filtro que cuida disso vem antes do que lê o acesso |
| `LoginTest` | Com servidor, cookies e banco de verdade: cadastro, login certo e errado, logout que também derruba o cookie copiado, código que muda a cada login, e-mail repetido (com maiúsculas e simultâneo), senha fora da regra e fora dos logs, CSRF ausente, acesso vencido, cookie inventado, objeto Java estranho ou de outro tipo no lugar do acesso, o limite do acesso forjado por uma API invadida, visitante que não ocupa o banco e `/admin` só para administrador |
| `LoginEmSituacaoRaraTest` | `COOKIE_SEGURO` marca os dois cookies, e o login com o banco fora do ar responde `503`, e não "senha errada" |
| `PermissoesDaApiTest` | O papel da API consegue ler o catálogo e reservar (e, em `reserva_temporaria`, só muda o dono e o prazo), e é recusado ao alterar reservas e pagamentos (fora as datas de cancelamento e estorno, que não se desfazem), apagar qualquer coisa do catálogo, mudar o horário ou a sala de uma sessão, cancelar uma sessão com ingresso válido, sobrepor sessões, publicar ao criar, criar tabela, criar ou promover administrador, trocar senha, ler o histórico do Flyway, virar dono, criar large objects e ler arquivos do servidor. Também não entra nos bancos `postgres` e `template1`. As permissões, por tabela e por coluna, são comparadas com uma lista exata: uma a mais quebra o teste |
| `ContadorTest` | O contador do limite, com relógio adiantado pelo teste: passam exatamente N entre pedidos simultâneos, a janela vira, a espera diminui, as chaves têm teto e o e-mail é normalizado |
| `LimiteDePedidosTest` | O limite na aplicação inteira, com números pequenos: login por par e por endereço (o certo também conta), recusa antes do bcrypt, sem CSRF não conta, conta separada de endereço, `X-Forwarded-For` ignorado, `Retry-After`, formato do erro e o que fica de fora |
| `DocumentacaoDaApiTest` | Toda rota de controller, mais entrar e sair, está no contrato com descrição; o que exige e devolve; servidor `/` mesmo com outro `Host`; a página abre com a CSP e envia o CSRF. Não abre navegador |
| `ProgramacaoDemoTest` | Rodar `demo.sql` duas vezes não duplica nada, e rodar depois de um administrador mexer não desfaz nada |

Os outros testes usam limites enormes (`application-test.properties`): o filtro continua ligado.

`Navegador` não é teste: é um cliente HTTP que guarda cookies e devolve o código anti-CSRF, como as telas fazem.

Os testes usam duas conexões. A aplicação entra como `bilheteria_api`, igual à produção. O Flyway e `DadosDeTeste`, que cria salas e sessões, entram como dono.

Papéis são do servidor PostgreSQL inteiro, então o banco `bilheteria_teste` usa o mesmo papel do banco real. Por isso os testes não mexem na senha dele: recebem a que existe em `DB_API_SENHA`. Quem prepara o papel é o playbook, na máquina, e um passo do `ci.yml`, na CI.

Na CI, o papel nasce com poderes de sobra, e os testes conferem que a migração os retira.

`scripts/testar-imagem.sh` cobre o que o `./mvnw test` não alcança, com a imagem pronta e um banco vazio: a API se recusa a subir antes da migração, o perfil `migracao` termina com código 0, a API sobe e lista as sessões, a página inicial e os arquivos dela abrem sem login, quem entrou continua conectado depois de o container da API ser trocado, um evento tirado de cartaz continua fora depois de outra migração, e os programas de backup do playbook funcionam: os acessos não vão na cópia; sem a confirmação nada é trocado; duas restaurações seguidas trazem o banco de volta, com as mesmas permissões e um backup antes de cada uma; um backup cortado não ganha o nome final; e só os mais velhos saem. A volta de versão, as unidades do systemd e o início automático **não têm teste automático**: foram [provados à mão](etapas/10-implantacao.md#provas). Ele cria e apaga os próprios containers e roda na CI depois da construção da imagem.

A CI também verifica os tipos e constrói as telas e confere o Ansible.

## As telas

Um navegador de verdade (Chromium) usa o site da imagem pronta, com um PostgreSQL vazio e descartável. Roda na CI, no mesmo job que constrói a imagem, e na sua máquina com:

```bash
bash scripts/testar-telas.sh localhost/bilheteria-api
```

Só precisa do Podman e de uma imagem já construída (`podman build -t bilheteria-api .`). O navegador vem do container oficial do Playwright, que ocupa cerca de 2,6 GB e é baixado na primeira vez. Os tempos medidos estão no [registro da etapa](etapas/08-testes-das-telas.md#provas). O `npm ci` baixa o pacote de testes do registro do npm a cada rodada.

Opções depois do nome da imagem vão para o `playwright test`, como `-g "cartão"` para rodar só alguns.

| Arquivo em `e2e/testes` | O que garante |
|---|---|
| `caminhos.spec.ts` | Criar conta, sair e entrar; senha errada; comprar do cartaz ao ingresso, também no tamanho de celular; total de dois lugares no canhoto e no ingresso; cartão recusado não vende, e o segundo clique de um clique duplo não paga; mudança de preço recusa a compra, mostra o valor novo e aceita a seguinte; cancelar devolve o lugar e tira a compra de "Próximos"; cliente não vê a cabine nem o ingresso de outra pessoa; administrador cria sala, evento e sessão, publica, e o cliente vê |
| `reserva.spec.ts` | Duas pessoas no mesmo lugar; o prazo da reserva temporária vencendo na tela |
| `compra-em-duvida.spec.ts` | Os cinco casos da [etapa 2](etapas/02-login.md#o-que-ficou-de-fora): troca de conta em outra aba (lista, ingresso e mapa), recarregar no meio do envio, outra pessoa na aba, acesso vencido e envio atrasado. E erro `500` ou `502` no envio: a compra fica em dúvida e a nova tentativa usa o mesmo código |
| `limite.spec.ts` | Passar de 10 tentativas de login mostra o aviso da bilheteria, com o tempo de espera |
| `acessibilidade.spec.ts` | Comprar só com o teclado; o verificador automático [axe](https://github.com/dequelabs/axe-core) em sete telas |

O que é simulado, porque o navegador não faz sozinho ou levaria minutos:

| Situação | Como o teste simula |
|---|---|
| Voltar à aba | Dispara o evento `focus` ou `visibilitychange` |
| Acesso vencido | Apaga os cookies do navegador |
| Reserva temporária que acabou antes da hora | Solta a reserva pela API. O prazo vencendo de verdade é testado à parte, com 5 segundos |
| Envio que se perde ou demora | Intercepta o pedido no navegador; o envio atrasado é reenviado pelo próprio teste |
| Erro `500` e `502` | O navegador responde no lugar da bilheteria, ou troca a resposta depois de a compra ser gravada |
| Clique duplo | Só o segundo clique, contado como o segundo seguido, é feito em cima de "Pagar" |

Como os testes são feitos:

- Os elementos são achados pelo que a pessoa vê (papel, rótulo, texto), e não por classe CSS.
- Não há espera de tempo fixo nem repetição automática (`retries: 0`): um teste instável precisa aparecer.
- Cada teste cria as próprias contas, sala, evento e sessão. A preparação é pela API; o que está sendo testado é feito na tela.
- O `scripts/testar-telas.sh` aumenta os limites de pedidos, menos o de tentativas de login por e-mail, que é o real. Ele sobe também uma segunda API, com a reserva temporária de 5 segundos.
- Se um teste falha, o registro do que o navegador viu (*trace*) fica em `e2e/resultados`; na CI, vira um artefato guardado por 3 dias.

O que eles **não** cobrem:

- Outros navegadores (Firefox, Safari) e aparelhos de verdade. O celular é o Chromium com tela pequena e toque.
- Aparência: nenhuma imagem é comparada.
- Leitor de tela. O verificador automático só acha parte dos problemas, e uma regra dele está desligada porque dá alarme falso no letreiro (o motivo está no arquivo). Ele não passa pelas telas da cabine.
- O aviso de compra em dúvida na tela "Esta sessão não está à venda". Tirar esse aviso não deixa teste vermelho.
- O `504` e outros erros `5xx` não são provocados um a um: a tela os trata pelo mesmo caminho do `500` e do `502`.
- Editar evento, mudar preço, cancelar sessão e arquivar sala na cabine; imprimir o ingresso; compras antigas guardadas no navegador.

## OpenShift

A CI só confere o formato dos YAML de `openshift/` (`kubeconform`; `Route`, `BuildConfig` e `ImageStream` ficam de fora) e a sintaxe dos scripts. O comportamento é testado à mão, com `openshift/teste/montar.sh` e `provar.sh`, em um cluster local: o que eles cobrem está no [registro da etapa 11](etapas/11-openshift.md#provas).

`LimiteAtrasDeProxyTest`, que roda com os outros testes da API, confere que atrás de um proxy cada visitante tem a própria cota.

## Carga

O teste com 500 pessoas, com a conferência do banco depois de cada rodada, não é automático nem roda na CI. Como repetir está em [carga/README.md](../carga/README.md), e os resultados, no [registro da etapa 9](etapas/09-carga.md).

## O que foi experimento pontual

Feitos uma vez, em 24/12/2026, **antes das correções que eles motivaram** e quando a API ainda usava o dono do banco. Os scripts não foram guardados, então estes números não podem ser reproduzidos com um comando do repositório.

| Experimento | Resultado |
|---|---|
| 3.120 compras de 4 lugares, disputando 14 lugares por sessão em 52 sessões | 135 aceitas e 2.985 recusadas. Nenhuma venda dupla, compra parcial ou erro interno |
| 12.000 pedidos aleatórios à API | 40 respostas `500`, das quais 39 por caractere nulo no nome |
| Banco morto e religado após 5 s | A API voltou a responder em cerca de 10 s |
| Conexão com o banco congelada | A API não se recuperava. Motivou o `socketTimeout` |
| Limite de memória do container da API | Com 160 MB não sobe, com 192 MB cai sob carga, com 256 MB aguentou |

As medições seguintes estão no registro de cada etapa: [base, depois das correções](etapas/00-base.md#provas), [papel do banco](etapas/01-papel-do-banco.md#provas), [login](etapas/02-login.md#provas) e [administração](etapas/03-administracao.md#provas).
