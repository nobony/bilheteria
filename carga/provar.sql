-- Prova de que o conferir.sql acusa. Roda no banco descartável, depois de uma rodada, dentro de uma transação que
-- é desfeita no fim: tira o índice único e estraga o banco de dez jeitos.
begin;
drop index reserva_assento_unico;

create temp table alvo as
    select codigo, row_number() over (order by codigo) as n from reserva
    where codigo not in (select codigo from carga_base) and cancelada_em is null
    group by codigo having count(*) > 1 order by codigo limit 5;

-- 1. Venda dupla: outra compra, paga, do mesmo lugar.
create temp table copia as
    select gen_random_uuid() as codigo, usuario_id, sessao_id, assento_id, preco_centavos
    from reserva where codigo = (select codigo from alvo where n = 1) limit 1;
insert into reserva (codigo, usuario_id, sessao_id, assento_id, nome_cliente, preco_centavos)
    select codigo, usuario_id, sessao_id, assento_id, 'Venda dupla de propósito', preco_centavos from copia;
insert into pagamento (codigo, usuario_id, valor_centavos) select codigo, usuario_id, preco_centavos from copia;
-- 2. Compra pela metade: some um lugar de uma compra de vários.
delete from reserva where id = (select max(id) from reserva where codigo = (select codigo from alvo where n = 2));
-- 3. Ingresso sem pagamento.
delete from pagamento where codigo = (select codigo from alvo where n = 3);
-- 4. Pagamento sem ingresso.
insert into pagamento (codigo, usuario_id, valor_centavos) select gen_random_uuid(), min(id), 100 from usuario;
-- 5. Um 201 que o banco não tem.
insert into resposta values (gen_random_uuid(), 201);
-- 6. Uma compra gravada que, pelo registro, só tinha sido recusada.
delete from resposta where codigo = (select codigo from alvo where n = 4);
insert into resposta select codigo, 409 from alvo where n = 4;
-- 7. Um cancelamento que ninguém pediu.
update reserva set cancelada_em = now() where codigo = (select codigo from alvo where n = 5)
    and codigo not in (select codigo from cancelamento);
-- 8. Um ingresso com preço diferente do da sessão.
update reserva set preco_centavos = preco_centavos + 1
    where id = (select min(id) from reserva where codigo = (select codigo from alvo where n = 1));
-- 9. Um pagamento em nome de outra conta.
update pagamento p set usuario_id = (select min(id) from usuario u where u.id <> p.usuario_id)
    where codigo = (select codigo from alvo where n = 2);
-- 10. Um lugar de uma sala que não é a da sessão.
update reserva r set assento_id = (select min(a.id) from assento a
        where a.sala_id <> (select sala_id from sessao s where s.id = r.sessao_id))
    where id = (select min(id) from reserva where codigo = (select codigo from alvo where n = 5));
