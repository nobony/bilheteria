# Glossário

Um significado para cada termo. Se o código usar outro nome, o código está errado ou falta uma linha aqui.

## Do cinema e do teatro

| Termo | Significado aqui |
|---|---|
| **Evento** | O filme ou a peça. Só aparece no site quando está publicado |
| **Sala** | O lugar físico, do tipo cinema ou teatro |
| **Assento** ou **lugar** | Uma cadeira de uma sala, como A10. "Assento" no código, "lugar" na tela |
| **Sessão** | Um evento, em uma sala, em um horário, com um preço |
| **Reserva** | Um assento ocupado em uma sessão. É uma linha da tabela `reserva` |
| **Compra** | As reservas feitas juntas, com o mesmo código: de 1 a 6 lugares |
| **Código** | O UUID que identifica a compra. Abre o ingresso só para a conta que comprou |
| **Ingresso** | A compra mostrada na tela, com lugares, horário e total |
| **Programação fictícia** | Os eventos inventados do perfil `demo` |

"Sessão" aqui é sempre a do filme ou da peça, nunca a de um usuário conectado. Para isso, o termo é "acesso".

## Das contas

| Termo | Significado aqui |
|---|---|
| **Conta** | E-mail, nome e senha de uma pessoa. É uma linha da tabela `usuario` |
| **Cliente** | Quem tem conta. Compra e vê os próprios ingressos |
| **Administrador** | Conta promovida pelo dono do banco. Entra em `/admin/**` |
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
| **Transação** | Conjunto de comandos que vale por inteiro ou não vale |
| **Deadlock** | Duas transações esperam uma pela outra. O banco cancela uma delas |
| **Idempotência** | Repetir a mesma ação dá o mesmo resultado. Vale para o playbook e para a compra com código |
| **Fuzzing** | Enviar entradas aleatórias e absurdas para ver o que quebra |
| **Engenharia do caos** | Provocar falhas de propósito para ver se o sistema se recupera |
