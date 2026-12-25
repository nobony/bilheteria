# Glossário

Um significado para cada termo. Se o código usar outro nome, o código está errado ou falta uma linha aqui.

## Do cinema e do teatro

| Termo | Significado aqui |
|---|---|
| **Evento** | O filme ou a peça. Só aparece no site quando está publicado e tem sessão marcada |
| **Em cartaz** | O mesmo que publicado. "Publicado" no código, "em cartaz" na tela. Tirar de cartaz para a venda e não mexe em quem já comprou |
| **Sala** | O lugar físico, do tipo cinema ou teatro |
| **Sala arquivada** | Não recebe sessões novas. As marcadas continuam |
| **Assento** ou **lugar** | Uma cadeira de uma sala, como A10. "Assento" no código, "lugar" na tela |
| **Sessão** | Um evento, em uma sala, em um horário, com um preço |
| **Sessão cancelada** | Não vai mais acontecer. Libera a sala. Se tem ingresso válido, só se cancela com devolução |
| **Reserva** | Um assento comprado em uma sessão. É uma linha da tabela `reserva`. Ocupa o lugar enquanto não é cancelada |
| **Reserva temporária** | Lugares guardados por 10 minutos para quem está decidindo. "Guardados" na tela, tabela `reserva_temporaria`. Não é venda |
| **Compra** | As reservas feitas juntas, com o mesmo código: de 1 a 6 lugares |
| **Código** | O UUID que identifica a compra. Abre o ingresso só para a conta que comprou |
| **Ingresso** | A compra mostrada na tela, com lugares, horário e total |
| **Pagamento** | A cobrança simulada de uma compra. Uma linha da tabela `pagamento` |
| **Cancelamento** | A compra deixa de valer e os lugares voltam à venda. Nada é apagado |
| **Estorno** ou **devolução** | O pagamento marcado como devolvido. "Estorno" no código, "devolvido" na tela |
| **Programação fictícia** | Os eventos inventados do perfil `demo` |

"Sessão" aqui é sempre a do filme ou da peça, nunca a de um usuário conectado. Para isso, o termo é "acesso".

## Das contas

| Termo | Significado aqui |
|---|---|
| **Conta** | E-mail, nome e senha de uma pessoa. É uma linha da tabela `usuario` |
| **Cliente** | Quem tem conta. Compra e vê os próprios ingressos |
| **Administrador** | Conta promovida pelo dono do banco. Entra na cabine |
| **Cabine** | As telas do administrador, em `/cabine`. A API delas fica em `/admin` |
| **Acesso** | O período em que alguém está conectado, do login até sair ou vencer. Fica na tabela `spring_session`, nome que vem do Spring |
| **Cookie** | Um texto que o servidor manda e o navegador devolve a cada pedido. Aqui leva só o código do acesso |
| **Hash da senha** | Resultado de uma conta sem volta. Serve para conferir a senha sem guardá-la |
| **CSRF** | Ataque em que outro site faz o navegador da vítima enviar um pedido em nome dela |
| **Compra antiga** | Compra feita antes de existir conta. Ocupa os lugares, mas não tem dono |

## Da infraestrutura

| Termo | Significado |
|---|---|
| **Imagem** | A aplicação pronta e congelada, com tudo de que precisa para rodar |
| **Container** | Uma imagem em execução. Pode ser apagado e recriado |
| **Volume** | Armazenamento que fica fora do container e sobrevive a ele |
| **Pod** | Grupo de containers que dividem a mesma rede e se falam por `localhost` |
| **Containerfile** | A receita da imagem, igual a um Dockerfile |
| **Playbook** | O arquivo do Ansible que descreve como a máquina deve ficar |
| **Role** | Uma parte do playbook com um assunto só |
| **Cofre** | O arquivo criptografado pelo Ansible Vault, onde ficam as duas senhas do banco |
| **Papel** | No banco, um usuário do PostgreSQL, com uma lista do que pode fazer. A API usa o papel `bilheteria_api`. Na tabela `usuario`, é a coluna que diz se a conta é de cliente ou de administrador |
| **Dono** | O papel `bilheteria`, que criou as tabelas e pode tudo. Só as migrações e a manutenção o usam |
| **Migração** | Um arquivo SQL numerado que o Flyway aplica uma única vez |

## Das garantias

| Termo | Significado |
|---|---|
| **Condição de corrida** | Dois pedidos agem ao mesmo tempo, e o resultado depende de quem chega antes |
| **Restrição única** | Regra do banco que recusa um valor ou combinação repetida |
| **Restrição de exclusão** | Regra do banco que recusa duas linhas que se sobrepõem, como dois períodos na mesma sala |
| **Gatilho** | Código que o banco executa sozinho quando uma linha muda |
| **Versão** | Número que cresce a cada mudança de um evento ou sessão. Serve para perceber que outra pessoa mudou antes |
| **Transação** | Conjunto de comandos que vale por inteiro ou não vale |
| **Deadlock** | Duas transações esperam uma pela outra. O banco cancela uma delas |
| **Idempotência** | Repetir a mesma ação dá o mesmo resultado. Vale para o playbook e para a compra com código |
| **Fuzzing** | Enviar entradas aleatórias e absurdas para ver o que quebra |
| **Engenharia do caos** | Provocar falhas de propósito para ver se o sistema se recupera |
| **Limite de pedidos** | Quantos pedidos a API aceita de um endereço ou conta em um intervalo. Passou, responde `429` |
| **Janela fixa** | O intervalo em que os pedidos são somados. Quando acaba, a soma volta a zero |
| **OpenAPI** | Formato que descreve uma API para pessoas e ferramentas. O Swagger UI é a página que o mostra |

## Do OpenShift

| Termo | Significado |
|---|---|
| **Kubernetes** | Sistema que roda containers em várias máquinas e os mantém como foram descritos |
| **OpenShift** | O Kubernetes da Red Hat, com mais regras de segurança e com roteador e construção de imagens próprios |
| **Projeto** | Um espaço separado no OpenShift (no Kubernetes, *namespace*) |
| **Deployment** | Descreve quantas cópias de um programa rodar e como trocar de versão |
| **StatefulSet** | Como um Deployment, para quem guarda dados: cada cópia tem nome e volume próprios |
| **Job** | Um programa que roda uma vez e termina, como a migração |
| **Service** | Um nome fixo dentro do cluster para alcançar os pods |
| **Route** | O endereço público de um Service, com HTTPS no roteador |
| **Secret** | Onde o cluster guarda senhas. O texto é só codificado, não cifrado |
| **NetworkPolicy** | Regra de quem pode abrir conexão com quais pods |
| **SCC** | A regra do OpenShift sobre o que um pod pode pedir. A `restricted-v2` nega privilégios e sorteia o usuário |
| **BuildConfig e ImageStream** | Como o OpenShift constrói uma imagem e a guarda |
| **Probe** | Pergunta que o cluster faz ao container: já subiu, pode receber pedidos, precisa reiniciar |
| **kind** | Um Kubernetes pequeno dentro de um container, para testes |
