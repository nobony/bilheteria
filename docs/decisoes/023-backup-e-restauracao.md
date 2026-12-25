# 23. Backup com pg_dump e restauração em um banco separado

## Contexto

Não havia cópia do banco. Um comando errado ou um volume perdido levava as vendas e as contas.

## Decisão

- **`pg_dump` no formato próprio (`-Fc`),** por um temporizador do usuário, uma vez por dia, e antes de qualquer execução do playbook que vá aplicar migrações. Se essa cópia falhar, o playbook não migra.
- **Nada espera para sempre:** o `pg_dump` desiste de uma tabela travada em 60 segundos, um backup espera o outro por 5 minutos, e o serviço tem prazo de 15.
- **Os acessos não vão na cópia** (`--exclude-table-data` nas tabelas `spring_session`). Vão os e-mails, as senhas embaralhadas e os códigos das compras.
- **Só ganha o nome final um arquivo que foi lido de volta por inteiro** (`pg_restore -f /dev/null`). Antes disso ele se chama `.parcial` e é apagado se algo falhar.
- **Guardam-se 7 de cada tipo** (diário, antes de migração, antes de restauração). Os mais velhos só saem depois de um novo dar certo, e só os que têm o nome que o programa dá.
- **A pasta é do usuário,** `0700`, com arquivos `0600`, fora do repositório e do volume: há e-mails e hashes de senha.
- **Restaurar não escreve por cima.** O arquivo vai para um banco separado, onde a API não entra; o programa mostra quantos lugares há em cada um e pede o nome da instalação; para a API; só então guarda o banco atual, para nenhuma venda ficar de fora; troca os nomes dos dois bancos e a permissão da API em uma transação; e liga a API. Se algo falhar antes da troca, a API volta no banco de sempre.
- Os programas são copiados para `~/.local/share/bilheteria/`, com um arquivo que diz sobre qual instalação agem. Não há nome padrão escrito neles.

## Consequências

- Perde-se até um dia de vendas.
- O backup fica na mesma máquina e sem cifra: não protege contra perder o disco, nem contra quem entra com o mesmo usuário.
- **Restaurar um arquivo é executar o que há dentro dele.** O `pg_restore` roda o SQL do arquivo como dono do banco, que é superusuário do PostgreSQL, antes da confirmação. Só se restaura um arquivo próprio, guardado onde só o dono altera.
- O site fica fora do ar entre a confirmação e a API ligar de novo.
- Quem estava conectado precisa entrar de novo depois de uma restauração.
- Voltam as senhas antigas, as contas apagadas e os administradores rebaixados.
- O banco antigo fica sem acesso para a API. Para voltar a ele, restaura-se o arquivo `antes-de-restaurar`.
- Se o programa for morto no meio, a API pode ficar parada: o playbook a liga.
- Papéis e senhas não vão no arquivo. A restauração pressupõe uma instalação feita pelo playbook, que já os criou. As permissões do próprio banco, que também não vão, o programa repete da migração `V3`.
- Cada restauração deixa um banco antigo ocupando disco.
- Um banco esvaziado por engano continua gerando backups "bons", que em uma semana empurram os antigos para fora. Depois de um acidente, copie o backup certo para outro lugar antes de qualquer coisa.

## Alternativas

- **Restaurar com um papel sem poderes:** limitaria o estrago de um arquivo malicioso, mas pede outro papel e acertar o dono de cada objeto depois.
- **Assinar o backup e conferir a assinatura:** recusaria um arquivo trocado, mas a chave precisa morar fora do alcance de quem troca o arquivo, e hoje tudo fica com o mesmo usuário.
- **Copiar o volume:** com o banco ligado, a cópia pode sair inconsistente; desligar para copiar tira o site do ar.
- **Cópia contínua do WAL:** perderia minutos, e não um dia, mas são mais peças para operar do que este projeto pede.
- **`pg_restore --clean` por cima do banco atual:** uma falha no meio deixa o banco pela metade, e um arquivo errado destrói os dados novos.
