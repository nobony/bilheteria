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

`scripts/testar-imagem.sh` cobre o que o `./mvnw test` não alcança, com a imagem pronta e um banco vazio: a API se recusa a subir antes da migração, o perfil `migracao` termina com código 0, a API sobe e lista as sessões, a página inicial e os arquivos dela abrem sem login, quem entrou continua conectado depois de o container da API ser trocado, e um evento tirado de cartaz continua fora depois de outra migração. Ele cria e apaga os próprios containers e roda na CI depois da construção da imagem.

A CI também verifica os tipos e constrói as telas e confere o Ansible. **As telas não têm teste automático**: foram conferidas à mão no navegador.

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
