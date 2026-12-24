# 10. Contas, papéis e dono da compra

## Contexto

Quem tinha o código via o ingresso, e a lista de ingressos só existia no navegador. Era preciso saber de quem é cada compra e separar cliente de administrador, sem que uma API invadida pudesse criar administradores.

## Decisão

**Contas**

- `usuario` guarda e-mail, nome, hash da senha e papel (`cliente` ou `administrador`). Um índice único em `lower(email)` impede duas contas com o mesmo e-mail, mesmo com cadastros simultâneos.
- O e-mail só aceita letras sem acento, números e `. _ % + -`. O padrão da internet permite mais, como aspas e crase, mas o dono do banco copia esse texto para um comando no terminal. Pelo mesmo motivo, os comandos do README o passam como variável do `psql`.
- A senha tem de 12 caracteres a 72 bytes e vira um hash bcrypt, o padrão do Spring Security. O bcrypt só usa os primeiros 72 bytes; em vez de cortar em silêncio, a API recusa.
- O login responde o mesmo texto para senha errada e para conta que não existe, e calcula um hash nos dois casos, para o tempo não entregar a diferença.

**Administrador**

- Toda conta nasce cliente. A API só pode preencher `email`, `nome` e `senha_hash`, e não tem `UPDATE` na tabela. Quem promove é o dono do banco, com [um comando](../../README.md#virar-administrador). Não existe conta nem senha padrão.
- `/admin/**` pergunta o papel ao banco a cada pedido. Promover e rebaixar vale na hora, sem sair e entrar. Isso não protege de uma API invadida, que [pode se passar por um administrador que já exista](008-papel-da-api-e-migracao-separada.md#o-que-uma-api-invadida-ainda-consegue).
- O administrador também só vê os próprios ingressos.

**Dono da compra**

- `reserva.usuario_id` diz de quem é. As consultas de ingresso filtram por ele, e o código de outra pessoa responde `404`, igual a um que não existe.
- Comprar com um código que já é de outra pessoa responde `409`, o mesmo de um lugar ocupado.

**Compras de antes das contas**

- Ficam com `usuario_id` nulo. Os lugares continuam ocupados, nada é apagado, mas o ingresso não abre mais pelo site. A tela "Meus ingressos" mostra os códigos que o navegador guardou, e o dono do banco pode [passar a compra para uma conta](../../README.md#passar-uma-compra-antiga-para-uma-conta).

## Consequências

- **O cadastro revela se um e-mail tem conta**, com o `409`. Esconder isso exigiria confirmar o endereço por mensagem, e o projeto não envia e-mails. O login não revela.
- Pelo mesmo motivo, o e-mail não é conferido: dá para criar conta com o endereço de outra pessoa. E não há como trocar nem recuperar a senha.
- Quem já tem o código de uma compra alheia descobre que ele existe, se tentar usá-lo com um lugar que o mapa mostra livre. Não descobre de quem é nem o que foi comprado. São 122 bits sorteados, então não dá para adivinhar um.
- A coluna aceita nulo também por outro motivo: a API anterior continua vendendo durante a migração, e ela não conhece a coluna. Uma compra feita nesses segundos fica sem dono.
- **O banco não garante quem é o dono da compra.** Uma API invadida pode gravar reservas em nome de qualquer conta. Veja a [decisão 8](008-papel-da-api-e-migracao-separada.md#o-que-uma-api-invadida-ainda-consegue).

## Alternativas

- **Deixar as compras antigas abertas a quem tem o código:** manteria uma porta sem login para ingressos com nome de gente.
- **A pessoa resgatar a compra antiga com o código:** a API precisaria de permissão para alterar `reserva`. Uma API invadida poderia então trocar o dono de todos os ingressos.
- **Cada conta ter os próprios códigos**, aceitando o mesmo código em duas contas: não revelaria nada, mas o código deixaria de identificar uma compra só.
- **O banco recusar uma reserva no código de outra pessoa:** dá para fazer com uma restrição `EXCLUDE` e a extensão `btree_gist`, ou com uma tabela `compra`. Pega um erro no Java, mas não uma API invadida, que escolhe também o `usuario_id`. A etapa 5 não criou essa tabela: criou [`pagamento`](015-pagamento-simulado.md), com o código como chave, o que impede cobrar o mesmo código duas vezes, mas não obriga toda reserva a ter pagamento.
- **Argon2:** resiste melhor a quem ataca com placas de vídeo, mas pede uma biblioteca a mais. O nome do algoritmo fica no começo do hash, então dá para trocar depois sem invalidar as contas.
- **Papel de administrador guardado no login:** evitaria uma consulta, mas quem fosse rebaixado continuaria administrador até sair.
- **Administrador criado pelo playbook, com senha no cofre:** mais um segredo para guardar e trocar.
