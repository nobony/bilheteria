# 26. O endereço do visitante atrás do roteador do OpenShift

## Contexto

O [limite de pedidos](017-limite-de-pedidos.md) conta visitantes pelo endereço. No OpenShift, quem abre a conexão com a API é o roteador: todos teriam o mesmo endereço, e um só abusador bloquearia o cadastro e o login de todo mundo.

## Decisão

Três coisas, que só funcionam juntas:

1. **A API lê o `X-Forwarded-For`,** só no OpenShift, por uma variável em `openshift/api.yaml` (`SERVER_FORWARD_HEADERS_STRATEGY=native`). O Tomcat [só acredita no cabeçalho vindo de um endereço interno](https://docs.spring.io/spring-boot/how-to/webserver.html#howto.webserver.use-behind-a-proxy-server). No Podman nada muda: o cabeçalho continua ignorado.
2. **O roteador apaga o que veio de fora e escreve o endereço que ele viu** (`haproxy.router.openshift.io/set-forwarded-headers: replace`, na `Route`). O padrão é só acrescentar ao que o visitante escreveu.
3. **Uma `NetworkPolicy` deixa só o roteador falar com a API.**

## Consequências

- Forjar o cabeçalho pela `Route` não muda o endereço contado. Sem a anotação, muda: foi [provado](../etapas/11-openshift.md#provas).
- **No Developer Sandbox a terceira parte não vale dentro do projeto:** a configuração publicada pela plataforma libera [tudo entre os pods do mesmo projeto](https://github.com/codeready-toolchain/host-operator/blob/master/deploy/templates/nstemplatetiers/base1ns/ns_dev.yaml), e [as regras só somam](https://kubernetes.io/docs/concepts/services-networking/network-policies/). Um pod seu consegue forjar o endereço. Quem vem de fora passa pelo roteador.
- Se houver, antes do roteador, um balanceador que esconda o endereço de quem conectou, todos voltam a contar juntos. **Isso não foi conferido no Sandbox.**
- O `Host` e o protocolo passam a vir dos cabeçalhos do roteador.
- **O roteador também limita cada endereço a 60 conexões em atendimento** (`rate-limit-connections.concurrent-tcp`, na `Route`; na prática passam 59). Não é o limite de pedidos: serve para pedidos enviados bem devagar, que sem isto prendiam as 200 linhas de atendimento da API e derrubavam o site. Conexões paradas entre um pedido e outro não contam. Quatro ou mais endereços juntos ainda derrubam, e, se um balanceador esconder os endereços, todos os visitantes dividem as 60.
- A API tem saída livre para a internet: não há regra de `Egress`.

## Alternativas

- **Deixar como está:** simples, e um visitante trava o cadastro de todos.
- **Confiar no cabeçalho sem a anotação:** cada pedido escolheria o próprio endereço.
- **Limitar só no roteador** (anotações `rate-limit-connections`): conta conexões, não sabe o que é um login. Elas entraram só para as conexões lentas.
- **Ler o cabeçalho no código Java:** repetiria, pior, o que o Tomcat já faz.
