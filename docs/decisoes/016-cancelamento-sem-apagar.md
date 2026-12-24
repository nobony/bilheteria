# 16. Cancelar não apaga: a reserva fica marcada

## Contexto

O comprador precisa poder desistir, e o administrador, cancelar uma sessão vendida devolvendo o dinheiro. A API não apaga ingressos, e o histórico precisa continuar.

## Decisão

- **`reserva.cancelada_em`,** nula enquanto o ingresso vale. No pagamento, `estornado_em`.
- **A restrição `reserva_assento_unico` virou um índice único parcial,** com o mesmo nome: `(sessao_id, assento_id) where cancelada_em is null`. O lugar volta a ser vendido, e a venda dupla continua impossível no banco. Toda consulta que quer dizer "vendido" precisa de `cancelada_em is null`.
- **`sessao_cancelada` passou a ser nula na reserva cancelada** (`ALTER COLUMN ... SET EXPRESSION`, [do PostgreSQL 17 em diante](https://www.postgresql.org/docs/18/sql-altertable.html)). Uma chave estrangeira com valor nulo não é conferida: a sessão só com reservas canceladas pode ser cancelada, e a com reserva válida continua não podendo.
- **Sem volta.** A API só tem `UPDATE` nessas duas colunas, e um gatilho recusa desfazer ou mudar a data, recusa cancelar reserva de sessão que já começou e põe a hora do banco. Ela continua sem `DELETE`.
- **O comprador cancela a compra inteira,** só a própria e só antes do horário da sessão. Repetir responde `204` sem efeito novo.
- **Cada conta cancela até 10 compras em 24 horas** (contam compras, não lugares; as de sessões canceladas pela bilheteria ficam de fora). A 11ª recebe `429` e continua valendo. Como cancelar não apaga, comprar e cancelar em laço encheria o banco: antes do limite, uma conta fez 606 ciclos em 25 s (medido uma vez em 24/12/2026, com um roteiro que não está no repositório).
- **O administrador pede a devolução de propósito** (`?devolver=true`). Sem isso, a sessão vendida continua respondendo `409`.

**Duas pessoas ao mesmo tempo**

- Comprar e cancelar travam a sessão com `for key share`: andam juntos.
- O administrador trava com `for update` **antes** de olhar as reservas: espera o que está em andamento e faz o resto esperar. Nenhuma compra entra entre a devolução e o cancelamento.
- A ordem das travas do comprador é sempre código, pessoa, sessão, reservas, pagamento, a mesma da compra, para não formar um círculo de espera (*deadlock*).
- A fila por pessoa é o que impede pedidos simultâneos de furarem o limite de 10.

**O que os testes não provam.** Na revisão, as travas `for key share` da compra e do cancelamento e a fila por código do cancelamento foram tiradas, uma por vez, e nenhum teste falhou. A proteção dos dados parece vir também da chave estrangeira e das travas de linha que o `UPDATE` já pega. As três continuam no código, mas não se afirma aqui que sejam indispensáveis.

## Consequências

- O ingresso cancelado continua abrindo, com um carimbo, e o código dele continua em uso: repetir a compra devolve a cancelada.
- Se a pessoa viu "3 lugares serão devolvidos" e venderam mais antes de ela confirmar, todos são devolvidos. O número real fica em `registro_admin`.
- O banco não liga o cancelamento ao estorno: quem faz os dois juntos é a transação do Java.
- Uma API invadida consegue cancelar ingressos, porque a função precisa da permissão. O que ela não faz é apagar nem desfazer. Veja a [decisão 8](008-papel-da-api-e-migracao-separada.md#o-que-uma-api-invadida-ainda-consegue).
- Voltar à versão anterior da API depois de um cancelamento mostraria o ingresso cancelado como válido, e o lugar como ocupado. Precisa entrar na etapa 10.

## Alternativas

- **Apagar a reserva:** perde o histórico, e a API precisaria de `DELETE` nos ingressos.
- **Mover para uma tabela de canceladas:** duas tabelas com a mesma forma, e também precisa de `DELETE`.
- **Coluna de situação:** com mais de dois estados valeria a pena. Aqui a data já diz se vale e desde quando.
- **Cancelar um lugar só:** pediria estorno parcial e um ingresso que muda. Cancela-se a compra e compra-se de novo.
