# Testes

## O que é automático

Roda com `./mvnw test` e na CI, a cada push na `main` e em cada pull request.

| Teste | O que garante |
|---|---|
| `ReservaConcorrenteTest` | Com cinco pessoas conectadas. 50 pedidos juntos para o mesmo lugar: um `201` e 49 `409`. 50 compras de 3 lugares disputando 8: só `201` ou `409`, nenhuma pela metade, nenhum lugar repetido. Não prova a proteção contra *deadlock*: [ele passa mesmo sem a ordenação](etapas/00-base.md#o-que-não-deu-certo). Pedidos juntos com o mesmo código: uma compra só, da mesma pessoa ou de pessoas diferentes |
| `CompraTest` | As regras da compra: tudo ou nada, preço do dia, sessão que já começou, lugar de outra sala, evento não publicado, pedido repetido, código de outra pessoa e compra de antes das contas |
| `ContratoHttpTest` | As respostas da API a pedidos fora da regra: sete lugares, nome vazio ou com caractere invisível, sessão inexistente, `Accept` errado e corpo grande. Comprar e ver ingressos sem login, ingresso de outra pessoa igual a inexistente, rotas públicas, rota esquecida que nasce fechada e cabeçalhos de segurança. Falha do banco nos filtros: vira `503`, sem pedaço da resposta anterior, e o filtro que cuida disso vem antes do que lê o acesso |
| `LoginTest` | Com servidor, cookies e banco de verdade: cadastro, login certo e errado, logout que também derruba o cookie copiado, código que muda a cada login, e-mail repetido (com maiúsculas e simultâneo), senha fora da regra e fora dos logs, CSRF ausente, acesso vencido, cookie inventado, objeto Java estranho ou de outro tipo no lugar do acesso, o limite do acesso forjado por uma API invadida, visitante que não ocupa o banco e `/admin` só para administrador |
| `LoginEmSituacaoRaraTest` | `COOKIE_SEGURO` marca os dois cookies, e o login com o banco fora do ar responde `503`, e não "senha errada" |
| `PermissoesDaApiTest` | O papel da API consegue ler o catálogo e reservar, e é recusado ao apagar ou alterar reservas, mudar preço, criar evento ou tabela, criar ou promover administrador, trocar senha, ler o histórico do Flyway, virar dono, criar large objects e ler arquivos do servidor. Também não entra nos bancos `postgres` e `template1`. As permissões são comparadas com uma lista exata: uma a mais quebra o teste |
| `ProgramacaoDemoTest` | Rodar `demo.sql` duas vezes não duplica nada |

`Navegador` não é teste: é um cliente HTTP que guarda cookies e devolve o código anti-CSRF, como as telas fazem.

Os testes usam duas conexões. A aplicação entra como `bilheteria_api`, igual à produção. O Flyway e `DadosDeTeste`, que cria salas e sessões, entram como dono.

Papéis são do servidor PostgreSQL inteiro, então o banco `bilheteria_teste` usa o mesmo papel do banco real. Por isso os testes não mexem na senha dele: recebem a que existe em `DB_API_SENHA`. Quem prepara o papel é o playbook, na máquina, e um passo do `ci.yml`, na CI.

Na CI, o papel nasce com poderes de sobra, e os testes conferem que a migração os retira.

`scripts/testar-imagem.sh` cobre o que o `./mvnw test` não alcança, com a imagem pronta e um banco vazio: a API se recusa a subir antes da migração, o perfil `migracao` termina com código 0, a API sobe e lista as sessões, a página inicial e os arquivos dela abrem sem login, e quem entrou continua conectado depois de o container da API ser trocado. Ele cria e apaga os próprios containers e roda na CI depois da construção da imagem.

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

As medições seguintes estão no registro de cada etapa: [base, depois das correções](etapas/00-base.md#provas), [papel do banco](etapas/01-papel-do-banco.md#provas) e [login](etapas/02-login.md#provas).
