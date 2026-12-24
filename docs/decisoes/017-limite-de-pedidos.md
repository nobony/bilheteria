# 17. Limite de pedidos em memória, em um filtro da própria API

## Contexto

Um programa podia tentar senhas à vontade, criar contas em massa e sobrecarregar a API: cada login gasta processador de propósito (bcrypt). É uma API só, em uma máquina.

Medido em 24/12/2026: no pod com porta publicada, o que vem da própria máquina chega ao container sempre com o mesmo endereço, o da máquina. Nesta instalação, portanto, todos os visitantes contam juntos.

## Decisão

Um filtro pequeno (`LimiteDePedidos`), na cadeia do Spring Security, **depois da conferência de CSRF** (envios vindos de outro site são recusados antes e não gastam cota) e **antes de o login conferir a senha** (o pedido recusado não chega ao bcrypt).

| Regra | Contado por | Limite | Janela |
|---|---|---|---|
| Entrar | par endereço + e-mail | 10 | 15 min |
| Entrar | endereço | 100 | 15 min |
| Criar conta | endereço | 20 | 1 h |
| `POST`, `PUT` e `DELETE` de quem está conectado | conta | 60 | 1 min |
| Todo o resto | conta, ou endereço para visitante | 600 | 1 min |

- Os números são propriedades (`bilheteria.limite.*`, em `application.properties`), porque o teste de carga vai simular 500 pessoas de um endereço só.
- Telas, arquivos, a página do Swagger e `/actuator/health` ficam de fora (`SEM_LIMITE`, em `Seguranca`). `POST /conta/sair` também: quem gastou a cota precisa conseguir sair.
- Passou: `429` no formato dos outros erros, com `Retry-After` em segundos.
- **Janela fixa em memória** (`Contador`): começa no primeiro pedido da chave. A contagem é `synchronized`, então pedidos juntos não furam o limite.
- **Memória com teto:** 10.000 chaves por regra. Cada regra tem o seu contador; cheio, sai a janela mais antiga.
- O login conta o endereço antes do par: um endereço estourado não cria mais chaves de e-mail.
- A conta nunca é travada só pelo e-mail, ou qualquer pessoa bloquearia a dona.
- **`X-Forwarded-For` não é lido** (`server.forward-headers-strategy=none`), porque quem pede escreve nele o que quiser.

## Consequências

- Zera quando a API reinicia. Com mais de uma cópia, cada uma contaria a sua.
- A conferência de CSRF não vale para `GET`: uma página de outro site pode gastar a cota de visitante do endereço de quem a abre (dedução, não testada). A cota de leitura de quem está conectado, não, porque o cookie de login é `SameSite=Strict` e não vai nesses pedidos.
- Na virada da janela passa até o dobro.
- Quem divide o endereço divide a cota de visitante, a de criar conta e as 100 tentativas de login. Neste pod, são todos: um só abusador faz os outros receberem `429`.
- **Atrás de um proxy (OpenShift), todos teriam o endereço do proxy.** Será preciso configurar em qual cabeçalho confiar, e só vindo dele.
- Quem tem muitos endereços (comum em IPv6) ganha uma cota em cada um, e com muitos deles consegue empurrar chaves antigas para fora do teto.
- Não protege contra quem só quer derrubar o site: o pedido recusado ainda chega ao servidor.

## Alternativas

- **Bucket4j:** pronto e com mais recursos, mas é uma dependência e um modelo (balde de fichas) para explicar; aqui bastam contar e zerar.
- **Proxy na frente (nginx, HAProxy):** barra mais cedo, mas não sabe qual é a conta, e hoje não há proxy.
- **Tabela no PostgreSQL:** vale para várias cópias, mas cada pedido viraria uma escrita no banco, justo quando ele precisa de folga.
- **Redis:** resolve várias cópias e reinício, que hoje não são problema: veja a [decisão 19](019-redis.md).
- **Travar a conta por e-mail:** para a tentativa de senha, mas deixa qualquer um bloquear o dono.
- **Janela deslizante:** sem o dobro na virada, porém guarda mais por chave e é mais difícil de explicar.
