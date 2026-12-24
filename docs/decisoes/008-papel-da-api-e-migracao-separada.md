# 8. Papel de menor privilégio e migração separada

## Contexto

A API entrava no banco como `bilheteria`, o dono, que é superusuário. Uma falha na API daria a quem a explorasse tudo o que o dono pode: apagar reservas, mudar preços, ler arquivos do servidor e até rodar programas dentro do container do banco.

O dono era necessário porque a própria API criava as tabelas ao iniciar.

## Decisão

- **Dois papéis.** A API entra como `bilheteria_api`, só com as permissões de que precisa, coluna por coluna. O dono fica para migrações e manutenção.
- **Migração em um passo separado.** O playbook roda a mesma imagem da API com o perfil `migracao`, que entra como dono, aplica as migrações, cria a programação fictícia se o perfil `demo` estiver ligado e termina. Só depois a API nova sobe, sem Flyway e sem a senha do dono.
- **A migração `V3` cria o papel sem login e sem senha**, porque o arquivo é público. O login e a senha vêm do cofre, pelo playbook. Se o papel já existia, ela retira os poderes especiais dele e o tira de qualquer grupo.
- **O que o PostgreSQL dá a todos também é retirado:** conectar aos outros bancos do servidor, criar tabelas temporárias e criar *large objects*, que são arquivos dentro do banco.
- **O banco exige senha em `localhost`.** Sem isso a separação não valeria nada: a API entraria como dono sem senha.

## Consequências

- Uma API invadida não apaga reservas nem pagamentos, não muda o que está escrito em um ingresso, não cria tabelas, não cria nem promove administradores e não vira dono. Mas pode se passar por um administrador que já exista. O que ela ainda consegue está logo abaixo.
- Se a migração falha, a API anterior continua no ar. Em troca, toda migração precisa ser compatível com a versão anterior da API.
- Uma tabela nova nasce fechada para a API. A migração precisa dar a permissão, e um teste compara a lista completa.
- A programação fictícia não se renova mais sozinha todo dia. Ela cobre 30 dias e é renovada a cada execução do playbook.
- Cada execução do playbook demora alguns segundos a mais, mesmo sem mudança, para o Flyway conferir o banco.
- Papéis são do servidor inteiro, então o banco de testes e o real dividem o `bilheteria_api`. A `V3` aceita que ele já exista.

## O que uma API invadida ainda consegue

Revisto na etapa 2, que deu à API as tabelas de contas e de acessos, e na etapa 3, que deu o cadastro. A lista atual de permissões está na [arquitetura](../arquitetura.md#quem-pode-o-quê-no-banco).

**Porque a API precisa da permissão para funcionar:**

- ler os nomes e os códigos de todas as compras;
- ler os e-mails, os nomes e os hashes das senhas de todas as contas. O bcrypt atrasa quem tenta descobrir a senha, mas uma senha fraca cai;
- ler, criar, alterar e apagar acessos. Com isso, passa por **qualquer conta que exista, até a de um administrador e mesmo que ele nunca tenha entrado**: basta gravar um acesso com o número da conta dele. `/admin/**` confere o papel no banco, mas confere o da conta que está escrita no acesso. O teste `quemInvadeAApiConsegueSePassarPorUmAdministradorQueJaExiste` mostra isso. Dura até alguém esvaziar `spring_session`, o que precisa ser feito depois de uma invasão;
- criar contas, sempre de cliente;
- gravar reservas que o Java recusaria: com preço zero, em assento de outra sala, com o código de outra compra, em nome de outra pessoa, em sessão que já começou ou de evento fora de cartaz. Essas regras estão no Java. O banco garante que o assento não se repete na sessão, que o preço não é negativo, que sessão e assento existem e que a sessão não foi cancelada.

**A mais desde a etapa 5:** cancelar o ingresso de qualquer pessoa, e com isso cancelar também uma sessão que estava vendida; marcar um estorno sem cancelar, ou cancelar sem estornar; e gravar o pagamento com o valor que quiser. Nada disso ela desfaz, e o dono do banco consegue desfazer só desligando o gatilho.

**A mais desde a etapa 3**, sem precisar passar por nenhum administrador:

- mudar nome, tipo, sinopse, crédito, duração, classificação e cartaz tipográfico de qualquer evento, publicar e tirar de cartaz;
- mudar o preço de qualquer sessão, até para zero, cancelar as que não têm venda e reativar as canceladas, se a sala continuar livre;
- mudar a `versao` de eventos e sessões, o que faz a tela de quem está editando receber `412`;
- criar eventos, salas, lugares e sessões à vontade, inclusive lugares a mais em salas que já existem, e arquivar salas;
- escrever linhas falsas em `registro_admin`;
- fazer tudo isso por SQL sem deixar linha em `registro_admin`, porque quem grava o registro é o Java.

Ou seja: estraga a vitrine e as vendas **seguintes**. Tirar um evento de cartaz ou cancelar uma sessão, o dono do banco desfaz.

**Continua sem conseguir**, porque não tem a permissão ou porque uma restrição recusa: mudar o preço, o lugar, a sala, o horário ou o nome do evento de um ingresso vendido; escolher o `id`, a data da compra ou o nome do evento de uma reserva; cancelar uma sessão sem antes cancelar os ingressos dela; desfazer um cancelamento ou um estorno; pôr duas sessões ao mesmo tempo em uma sala; apagar qualquer coisa do catálogo; e apagar ou ler `registro_admin`. O tipo, a classificação e o cartaz mostrados no ingresso são os atuais do evento, e esses ela muda. O motivo de cada proteção está nas decisões [11](011-cadastro-sem-apagar.md) e [12](012-sala-sem-sobreposicao.md).

O [pagamento](015-pagamento-simulado.md) não levou para o banco as regras de reserva que só o Java confere.

**Porque o PostgreSQL permite a qualquer papel conectado:**

- trocar a própria senha e a própria configuração. Um "só leitura" gravado ali faria toda compra falhar. O PostgreSQL não tem como proibir; o playbook desfaz os dois na execução seguinte;
- abrir muitas conexões, segurar travas e gastar processador, até o banco parar de atender. O [limite de pedidos](017-limite-de-pedidos.md) não resolve isso sozinho, porque quem invadiu a API não passa por ele.

**O que nem a migração nem o playbook conferem de novo:** permissões em tabelas, esquemas ou bancos dadas à mão ao papel, antes ou depois da `V3`; poderes e grupos dados depois dela; e bancos criados depois dela, que nascem abertos a todos. O banco de testes é fechado quando os testes rodam a `V3` nele.

## Alternativas

- **Flyway dentro da API, com a senha do dono só para ele:** é o que o Spring faz com `spring.flyway.user`, e os testes usam. Mais simples, mas a senha do dono ficaria no container da API, e quem invadisse a API a encontraria.
- **Imagem oficial do Flyway para migrar:** mais uma imagem para baixar e atualizar, e os arquivos SQL teriam de ser levados até ela. Com a mesma imagem, código e migrações são sempre da mesma versão.
- **Criar o papel em um script do Ansible:** as permissões ficariam longe das tabelas a que se referem, e os testes não as conheceriam.
- **Dar acesso a todas as tabelas (`grant ... on all tables`):** uma linha só, mas a API leria também o histórico do Flyway e o que mais fosse criado antes.
