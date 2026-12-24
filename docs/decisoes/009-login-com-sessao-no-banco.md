# 9. Login com cookie e acesso guardado no PostgreSQL

## Contexto

Comprar e ver ingressos passou a exigir uma conta. A API precisa lembrar quem está conectado entre um pedido e outro.

As telas e a API têm a mesma origem ([decisão 6](006-telas-na-mesma-imagem.md)). O playbook troca o container da API a cada versão, e no OpenShift (etapa 11) pode haver mais de uma cópia dela.

## Decisão

- **Spring Security, com um cookie que só leva um código sorteado.** Quem é a pessoa fica no servidor. O cookie é `HttpOnly` (o JavaScript não lê) e `SameSite=Strict` (o navegador não o envia em pedidos que nascem em outro site).
- **O acesso fica em duas tabelas do PostgreSQL**, pelo Spring Session JDBC. A migração `V4` as cria com o esquema oficial da versão usada.
- **O acesso vence depois de 30 minutos sem uso** e acaba na hora em que a pessoa sai. O código do cookie muda a cada login, para que um código plantado antes não sirva depois.
- **Proteção contra CSRF ligada.** O servidor manda um segundo cookie, `XSRF-TOKEN`, que a tela lê e devolve no cabeçalho `X-XSRF-TOKEN`. Outro site não consegue ler o cookie, então não consegue montar o pedido. É a configuração `csrf.spa()` do Spring Security.
- **Tudo nasce fechado.** `Seguranca` lista o que é público; o resto exige login.
- **`COOKIE_SEGURO=true`** faz os cookies só andarem em HTTPS. O padrão é `false`, porque a instalação atual usa `http://localhost`.

## Consequências

- Trocar ou reiniciar a API não desconecta ninguém, e várias cópias podem dividir o mesmo banco.
- Cada pedido de quem está conectado faz uma leitura e uma gravação a mais no banco, até para abrir uma página pública. Se o banco cair, essa pessoa recebe `503` em tudo; um visitante ainda abre as telas. Se ele cair depois de a compra ser gravada e antes de o acesso ser, a resposta também é `503`, e a tela descobre a compra pelo código.
- Visitante sem conta não ocupa espaço no banco.
- O objeto `UsuarioLogado` fica gravado em formato binário do Java. Se uma versão nova da API não conseguir lê-lo, a pessoa precisa entrar de novo. No padrão do Spring Session, ela receberia erro `500` em todas as páginas, até nas públicas; por isso existe o `springSessionConversionService`.
- **Ler um objeto Java gravado pode executar código das classes que estão nele.** Quem invadisse a API poderia deixar um objeto preparado em `spring_session_attributes`, para ser executado mesmo depois da correção da falha. `Seguranca` só aceita as classes que fazem parte de um login (`ObjectInputFilter`) e, no fim, só um login completo; o resto vale como nenhum acesso. Isso impede executar código, não impede forjar um login ([decisão 8](008-papel-da-api-e-migracao-separada.md#o-que-uma-api-invadida-ainda-consegue)). Se uma versão nova do Spring Security usar uma classe a mais, ninguém consegue ficar conectado até ela entrar na lista; `LoginTest` pega isso antes.
- Não há prazo máximo: quem usa o site sem parar continua conectado, e um cookie roubado também. O mapa de lugares se atualiza a cada 10 segundos, então uma aba aberta nele conta como uso.
- Quem lê o banco vê os códigos dos acessos em aberto e consegue usá-los.
- O cookie vai sem base64, ao contrário do padrão do Spring Session. Em base64, dava para esconder um caractere nulo, que o PostgreSQL recusa, e o pedido virava erro `500`.

## Alternativas

- **JWT:** dispensa a consulta ao banco, mas não dá para cancelar um token antes do prazo sem criar uma lista de cancelados, que é uma consulta ao banco. Também obriga a decidir onde o navegador guarda o token. Faz sentido quando há vários serviços ou um aplicativo; aqui há um site só.
- **Acesso na memória da API, que é o padrão:** menos tabelas, mas toda atualização desconectaria todo mundo, e duas cópias da API não se entenderiam.
- **Guardar só o número da conta e buscar o resto a cada pedido:** o conteúdo seria mais simples, mas ele passaria pela mesma leitura de objetos Java, então o filtro continuaria necessário, com mais uma peça própria no lugar da do Spring.
- **Guardar o acesso em JSON:** evita objetos Java, mas pede configuração do Jackson para cada classe do Spring Security e SQL próprio para gravar.
- **Redis:** um container a mais para manter. A etapa 7 mediu e não o adotou: veja a [decisão 19](019-redis.md).
- **Login com Google ou parecido:** dispensa guardar senha, mas depende de cadastro em um serviço externo e não funciona em uma instalação só local.
- **`SameSite=Lax`, que é o padrão:** não envia o cookie em um `POST` vindo de outro site, mas envia ao seguir um link. As telas buscam os dados depois de abrir, então o `Strict` não atrapalha nada.
