# Etapa 2: login com papéis

Situação: **concluída** em 24/12/2026. As correções foram conferidas por quem não as escreveu.

## Problema

Quem tinha o código do ingresso conseguia vê-lo, e "Meus ingressos" dependia do navegador: limpar os dados ou trocar de aparelho apagava a lista. Também não havia como separar quem compra de quem administra.

## O que mudou

- Navegar continua público. Comprar e ver ingressos exige uma conta.
- Cada pessoa só vê as próprias compras, em qualquer aparelho.
- `/admin/**` está fechado para quem não é administrador. Ainda não há nada lá dentro: é a etapa 3.
- Quem escolhe os lugares antes de entrar volta à mesma sessão com eles marcados. O mesmo vale se o acesso vencer no meio da compra.
- As compras antigas continuam ocupando os lugares, mas não abrem mais pelo site.

## Decisões

- [Login com cookie e acesso guardado no PostgreSQL](../decisoes/009-login-com-sessao-no-banco.md)
- [Contas, papéis e dono da compra](../decisoes/010-contas-e-dono-da-compra.md)
- Atualizadas: [código da compra](../decisoes/007-codigo-gerado-pelo-cliente.md) e [papel da API](../decisoes/008-papel-da-api-e-migracao-separada.md#o-que-uma-api-invadida-ainda-consegue)

## O que as verificações acharam

| Achado | Quem achou | Gravidade | Situação |
|---|---|---|---|
| Com outra conta aberta em outra aba, o topo mostrava Bruno e a lista ainda era da Ana | revisão | bloqueia | corrigido: a tela é refeita quando a conta muda |
| Recarregar a página durante o envio perdia a dúvida: a compra era gravada, e a tela dizia que outra pessoa tinha reservado | revisão | bloqueia | corrigido: o código é guardado antes do envio |
| Os comandos do README colavam no SQL um e-mail escrito por outra pessoa, e eles rodam como dono do banco | segurança | média | corrigido nos dois lados: variável do `psql` e e-mail sem aspas, crase nem barra |
| O acesso era lido do banco sem conferir as classes Java dentro dele | segurança | baixa a média | corrigido: lista de classes permitidas |
| Login certo com falha logo depois voltava ao formulário sem explicação | revisão | sugestão | corrigido: a tela diz o que houve e o que fazer |
| O "Entrar" do topo, dentro do login, esquecia para onde a pessoa ia voltar | revisão | sugestão | corrigido: ele some nas telas de login |
| O nome digitado e a compra em dúvida da Ana apareciam para o Bruno, e um código alheio prendia a tela em `409` | revisão | sugestão | corrigido: o rascunho tem dono |
| Abrir outra sessão apagava a compra em dúvida | revisão | sugestão | corrigido: um rascunho por sessão |
| Com o banco congelado e muita gente, saíam alguns `500` e até dois JSON na mesma resposta | revisão | sugestão | corrigido em parte: os JSON grudados acabaram; restam raros `500` e respostas grandes cortadas no meio ([por quê](../arquitetura.md#quando-o-banco-falha)) |
| Oito sabotagens no código passavam nos testes, como cookies sem `Secure` e login com o banco fora virando "senha errada" | revisão | sugestão | corrigido: um teste para cada falha apontada |
| `/conta` com resposta estragada deixava a página em branco | revisão | detalhe | corrigido |
| Conta apagada à mão com a pessoa conectada: `500` ao comprar | revisão | detalhe | aceito: está nos [limites atuais](../../README.md#limites-atuais) |
| `/error` aberto direto responde `500`, e `%zz` no login responde `400` sem explicação | revisão | detalhe | aceito: ninguém chega lá pelas telas |
| Com um envio ainda a caminho, um `409` fazia a tela trocar de código, e a mesma pessoa podia comprar duas vezes | conferência da revisão | sugestão | corrigido: nenhuma recusa apaga a dúvida anterior |
| Trocar a ordem do filtro que trata as falhas do banco não quebrava nenhum teste | conferência da revisão | sugestão | corrigido: teste novo em `ContratoHttpTest` |
| Um texto ou uma lista no lugar do acesso passava pelo filtro de classes e dava `500` em todas as páginas daquele acesso | conferência da segurança | baixa | corrigido: só um login completo é aceito |
| Uma API invadida consegue forjar o acesso de um administrador que já exista | conferência da segurança | limite | aceito e escrito na [decisão 8](../decisoes/008-papel-da-api-e-migracao-separada.md#o-que-uma-api-invadida-ainda-consegue); a etapa 3 precisa considerá-lo |

Os avisos oficiais de segurança do Spring e do Tomcat foram consultados em 24/12/2026. As versões usadas (Spring Security 7.2.1, Spring Session 4.2.0, Spring Framework 7.1.1 e Tomcat 11.0.30) já trazem as correções publicadas até essa data.

## Provas

| Afirmação | Como repetir |
|---|---|
| Cadastro, login, logout, CSRF, acesso vencido e `/admin` | `./mvnw test`, teste `LoginTest` |
| Um cliente não vê nem descobre o ingresso de outro | `./mvnw test`, testes `ContratoHttpTest` e `CompraTest` |
| A API não consegue criar nem promover administrador | `./mvnw test`, teste `PermissoesDaApiTest` |
| Uma API invadida consegue se passar por um administrador que já exista | `./mvnw test`, teste `LoginTest` |
| Não há venda dupla com várias pessoas conectadas | `./mvnw test`, teste `ReservaConcorrenteTest` |
| Trocar a API não desconecta ninguém | `podman build -t bilheteria-api . && bash scripts/testar-imagem.sh localhost/bilheteria-api` |

**Medido pelo autor em 24/12/2026, em ambiente temporário e antes da revisão. Não é repetível, porque os scripts não foram guardados.**

| Experimento | Resultado |
|---|---|
| Atualização a partir da etapa 1, com uma compra feita nela | As 4.536 reservas ficaram idênticas nas colunas que já existiam, e a segunda execução deu `changed=0` |
| 100 logins com senha errada e 100 com e-mail sem conta, duas vezes, um por vez | Medianas de 55,9 e 54,9 ms com conta, 55,3 e 54,8 ms sem conta |
| Banco congelado, e depois morto, com alguém conectado | `503`. Depois de o banco voltar, o acesso continuou valendo |
| Compra gravada, resposta perdida e acesso vencido, no navegador | Depois de entrar de novo, a tela achou a compra e abriu o ingresso |

**Medido pela revisão em 24/12/2026, antes das correções desta página. Também sem scripts guardados.**

| Experimento | Resultado |
|---|---|
| 12.000 `POST` com conteúdo aleatório | Nenhuma resposta `5xx` |
| 40 cadastros simultâneos do mesmo e-mail | Um aceito |
| 150 pessoas comprando em 4 sessões | 142 compras aceitas e 11.618 recusadas com `409`. Nenhuma venda dupla ou compra pela metade |
| Atualização a partir de `a9345ed` | Nenhuma das 1.051 reservas alterada, 19 s fora do ar com a máquina carregada |
| Atualização a partir da etapa 1 | Nenhuma das 4.561 reservas alterada, 16 s fora do ar |
| Banco congelado | `503` em até 15 s |
| 32 sabotagens no código | 23 pegas pelos testes, 8 não e 1 sem efeito |

**Medido por quem corrigiu, em 24/12/2026, depois das correções. Também sem scripts guardados.**

| Experimento | Resultado |
|---|---|
| 90 clientes simultâneos por 55 s, com o banco congelado duas vezes por 17 s | Versão anterior: 54 respostas `500` e 26 com JSON grudado, em cerca de 15 mil pedidos. Corrigida, em três rodadas: 6 respostas `500` em cerca de 45 mil pedidos e nenhum JSON grudado. Nas duas: nenhuma venda dupla, compra pela metade ou `409` em compra gravada; espera máxima de 18 s |
| E-mail `x')or(email>'@!` no comando de virar administrador, com a transação desfeita | Colado no SQL, promoveria todas as contas. Pela variável, só a que tem exatamente esse texto. O cadastro agora o recusa com `400` |
| 18 roteiros no navegador, com os casos da tabela de achados | Na versão anterior, os 12 dos achados falharam. Corrigida, passaram todos |
| Oito sabotagens, uma para cada teste novo | Todas pegas |
| Atualização a partir de `a9345ed`, com uma compra feita nela | Nenhuma das 1.043 reservas alterada, segunda execução com `changed=0` e 15 consultas seguidas sem resposta, uma a cada meio segundo |

**Medido pela conferência, em 24/12/2026, sobre as primeiras correções. Também sem scripts guardados.**

| Experimento | Resultado |
|---|---|
| 150 pessoas comprando em 4 sessões por 15 s | 145 compras aceitas e 10.740 recusadas com `409`. Nenhuma venda dupla ou compra pela metade |
| Atualização a partir de `a9345ed` | Nenhuma das 1.051 reservas alterada, cerca de 10 s fora do ar com a máquina ocupada |
| CSRF de verdade, com uma página em outra porta tentando cadastro, login, logout e compra por formulário, `fetch` e `sendBeacon` | Todos recusados, com `403` ou barrados pelo próprio navegador, e nada foi gravado |

**Medido nas últimas correções, em 24/12/2026. Também sem scripts guardados.**

| Experimento | Resultado |
|---|---|
| No navegador: envio preso no caminho, página recarregada, `409`, outro lugar comprado, e só então o primeiro envio chega | Antes, duas compras. Depois, uma |
| Os roteiros do navegador, agora 22 | Passaram todos |
| Duas sabotagens: a ordem do filtro e a conferência do tipo do acesso | As duas pegas |

**Medido pela conferência final, em 24/12/2026. Também sem scripts guardados.**

| Experimento | Resultado |
|---|---|
| O envio preso, com cinco recusas diferentes simuladas no navegador e com troca de conta na mesma aba | Nenhuma compra em dobro, e sempre havia como continuar |
| Atualização a partir de `a9345ed`, com uma compra de dois lugares | Nenhuma das 1.044 reservas alterada |

## O que não deu certo

- **Uma correção criou um erro pior.** Para um código alheio não prender a tela, a revisão sugeriu começar um envio novo depois de um `409`, e a sugestão foi aceita. Só que o primeiro envio podia ainda estar a caminho, e a mesma pessoa acabava com duas compras. A conferência achou.
- **A primeira conclusão sobre administradores estava errada.** O ataque testou o acesso forjado em um banco sem administrador e concluiu que não dava para chegar a `/admin`. Com um administrador cadastrado, dá.
- **O perfil `migracao` parou de iniciar.** As classes de login pediam peças que só existem com o servidor web ligado. Os testes em Java passavam; quem pegou foi o playbook, que manteve a versão anterior no ar.
- **Um cookie com caractere nulo dava erro `500`.** O teste foi escrito por suspeita, e falhou. O motivo está na [decisão 9](../decisoes/009-login-com-sessao-no-banco.md#consequências).
- **Um acesso ilegível derrubava o site inteiro para aquela pessoa.** A primeira versão da documentação aceitava isso como um limite. Ao estragar um acesso de propósito, até as páginas públicas deram `500`; virou correção, com teste.
- **Recarregar a página com a compra em dúvida e o acesso vencido deixava a tela em "Abrindo a sala" para sempre.** Só apareceu com o navegador.
- **Dois testes não testavam nada.** O dos cookies conferia uma lista vazia, e a primeira versão do teste de `Secure` usava um servidor simulado, que monta o cookie de outro jeito.
- **A tela da compra tinha dois jeitos de dizer a mesma coisa:** o código do envio e uma marca de "incerto". Os dois erros mais graves da revisão moravam na diferença entre eles. Agora existe só o código em dúvida, e a tela ficou mais curta.

## O que ficou de fora

- Limite de tentativas de login e de cadastros: etapa 6.
- Trocar e recuperar senha, apagar a conta e confirmar o e-mail: estão nos [limites atuais](../../README.md#limites-atuais).
- O banco garantir de quem é a compra: etapa 5, com a tabela `compra`.
- Proteger as ações de administrador de uma API invadida, que [pode se passar por um](../decisoes/008-papel-da-api-e-migracao-separada.md#o-que-uma-api-invadida-ainda-consegue): etapa 3. Ao dar à API permissão para cadastrar eventos e preços, tudo o que ela puder fazer pelo administrador, um invasor também poderá.
- Testes automáticos das telas: etapa 8. Os primeiros devem ser os casos que a revisão achou:
  - outra aba troca de conta com a lista, um ingresso ou o mapa abertos;
  - a página é recarregada no meio do envio de uma compra;
  - outra pessoa entra na aba em que havia uma compra em dúvida;
  - o acesso vence com uma compra em dúvida;
  - um envio atrasado chega depois de um `409` e de outra compra.
