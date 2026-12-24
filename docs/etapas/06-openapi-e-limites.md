# Etapa 6: documentação OpenAPI e limite de pedidos

Situação: **concluída** em 24/12/2026. Quem conferiu as correções não as escreveu: leu a diferença e repetiu os testes.

## Problema

Um programa podia tentar senhas, criar contas e pedir o que quisesse sem limite. A API só tinha documentação escrita à mão.

## O que mudou

- Passou do limite, a API responde `429` com `Retry-After`. Mostram o motivo: entrar e criar conta (ao enviar), a compra e a cabine (nas ações de uma página já aberta). Ao abrir ou recarregar `/cabine`, `/ingressos`, `/ingresso`, `/` ou `/evento` com a cota esgotada sai o aviso genérico de falha, porque `GET /conta` falha antes.
- A API tem contrato em `/v3/api-docs` e página em `/swagger-ui.html`.

## Decisões

- [Limite de pedidos em memória](../decisoes/017-limite-de-pedidos.md)
- [Documentação OpenAPI](../decisoes/018-openapi.md)

## O que as verificações acharam

| Achado | Quem achou | Gravidade | Situação |
|---|---|---|---|
| Toda resposta de erro do contrato apontava para um esquema `Erro` que não existia, e o formulário de entrar aparecia sem campos | revisão | BLOCKING | corrigido, com teste |
| Quem gastava a cota não conseguia sair da conta | segurança | baixa | `POST /conta/sair` fora do limite, com teste |
| Faltava o `406` em duas rotas, e o login listava `415`, que não acontece | revisão | NIT | corrigido; o `400` do login fica, só para formulário mal codificado |
| O teste do contador não percebia a retirada do `synchronized` | revisão | SUGGESTION | teste refeito; com o `synchronized` retirado, falhou em 5 de 5 execuções |
| "Outro site não gasta a cota de ninguém" valia só para envios | revisão | SUGGESTION | texto da decisão 17 corrigido |
| Visitantes dividem a cota de leitura também no uso normal | revisão | SUGGESTION | registrado nos [limites atuais](../../README.md#limites-atuais) |
| Os exemplos da página eram textos embaralhados | conferência | NIT | exemplos legíveis; um teste confere se a API os aceitaria. Escritos na conferência, sem outra revisão |
| O estilo embutido do Swagger é barrado pela CSP, e o logo sai preto | revisão | NIT | aceito |
| `swagger-config` repete o cabeçalho `Host` em um campo que a página não usa (com `no-store`) | segurança | informativa | aceito |
| 100 tentativas de um endereço bloqueiam por 15 minutos o login de todos que o dividem | segurança | limite | aceito, já nos [limites atuais](../../README.md#limites-atuais) |

## Provas

| Afirmação | Como repetir |
|---|---|
| Passam exatamente N pedidos simultâneos; a janela vira; as chaves têm teto | `./mvnw test -Dtest=ContadorTest` |
| Contas, endereços e pares contam separado; a recusa vem antes do bcrypt; sem CSRF não conta; `X-Forwarded-For` é ignorado; dá para sair com a cota gasta | `./mvnw test -Dtest=LimiteDePedidosTest` |
| Toda rota de controller está no contrato; todo `$ref` existe; a página abre com a CSP | `./mvnw test -Dtest=DocumentacaoDaApiTest` |
| 274 testes passaram em 24/12/2026 | `./mvnw test` |

Medido uma vez em 24/12/2026, com roteiros que não estão no repositório:

- 90 envios simultâneos: 60 passam. 30 logins do mesmo par: 10 passam. 700 leituras: passam exatamente 600, contando as anteriores.
- Ataque de 60 s com 50 pedidos simultâneos, cerca de 142 mil pedidos: 10 respostas `401` e o resto `429`; a memória da API foi de 349 para 415 MB.
- Uso normal com 3 mapas abertos: 51 leituras e 6 envios em um minuto.
- "Try it out" no Edge funcionou para ler, criar conta, entrar, comprar e criar sala como administrador.
- Sabotagem: das 7 proteções retiradas, os testes perceberam 6; a sétima era o `synchronized` do contador, coberto depois.
- Implantação do zero: `changed=8`, e depois `changed=0`. Atualização da versão `a9345ed` direto para esta: nenhuma das 1.044 reservas e das 55 sessões mudou, `changed=0` na segunda execução, e `testar-imagem.sh` passou. Feita antes das correções desta tabela, que não mexem no banco nem na implantação.

## O que ficou de fora

- Não verificado: outros navegadores, clientes de vários endereços, o endereço que a API vê para alguém de fora da máquina, e "Try it out" em `PUT` e `DELETE`.
- Os [limites da contagem](../decisoes/017-limite-de-pedidos.md#consequências).
