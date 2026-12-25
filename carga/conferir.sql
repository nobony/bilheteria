-- Confere o banco depois de uma rodada. Antes dele entram duas tabelas temporárias, montadas pelo resumir.py a partir
-- do registro do k6: envio (código, pessoa, sessão, lugares pedidos) e resposta (código, status), e cancelamento
-- (código, status, nulo se a resposta não chegou).
-- Cada linha do resultado é "conferencia|quantidade". As que começam com "falha_" precisam ser zero.
-- Nenhuma consulta usa índice: a venda dupla é procurada agrupando a tabela inteira, e não perguntando ao índice
-- único, que é justamente a regra que está sendo conferida.
set enable_indexscan = off;
set enable_indexonlyscan = off;
set enable_bitmapscan = off;

-- As reservas que esta rodada criou, uma linha por código. carga_base são as compras que já existiam.
create temp view novas as
    select codigo, min(usuario_id) as usuario_id, min(sessao_id) as sessao_id,
           array_agg(assento_id order by assento_id) as lugares, sum(preco_centavos) as total,
           count(distinct sessao_id) as sessoes, count(distinct usuario_id) as donos,
           count(*) as linhas, count(cancelada_em) as canceladas
    from reserva where codigo not in (select codigo from carga_base) group by codigo;
create temp view pedido as
    select distinct codigo, usuario, sessao, (select array_agg(l order by l) from unnest(lugares) l) as lugares
    from envio;
create temp view com_201 as select distinct codigo from resposta where status = 201;
-- "Em dúvida": algum envio ficou sem resposta ou recebeu 5xx. Só esses podem estar no banco sem um 201.
create temp view em_duvida as
    select codigo from envio group by codigo
    having count(*) > (select count(*) from resposta r where r.codigo = envio.codigo and r.status between 200 and 499);

select 'falha_lugar_vendido_duas_vezes', count(*) from (
    select sessao_id, assento_id from reserva where cancelada_em is null
    group by sessao_id, assento_id having count(*) > 1) x
union all
-- Os lugares gravados precisam ser exatamente os pedidos, em uma sessão, de um dono, e cancelados todos ou nenhum.
select 'falha_compra_pela_metade', count(*) from novas n
    left join pedido p on p.codigo = n.codigo
    where p.codigo is null or n.lugares <> p.lugares or n.sessao_id <> p.sessao or n.sessoes <> 1 or n.donos <> 1
       or n.canceladas not in (0, n.linhas)
union all
select 'falha_pagamento_sem_ingresso', count(*) from pagamento p
    where not exists (select 1 from reserva r where r.codigo = p.codigo)
union all
-- Compra sem dono é a da demonstração, que nunca teve pagamento.
select 'falha_ingresso_sem_pagamento', count(distinct r.codigo) from reserva r
    where r.usuario_id is not null and not exists (select 1 from pagamento p where p.codigo = r.codigo)
union all
select 'falha_valor_ou_estorno_errado', count(*) from pagamento p
    join (select codigo, sum(preco_centavos) as total, bool_and(cancelada_em is not null) as cancelada
          from reserva group by codigo) r on r.codigo = p.codigo
    where p.valor_centavos <> r.total or (p.estornado_em is not null) <> r.cancelada
union all
-- O preço da sessão não muda durante a carga, então o do ingresso tem de ser igual.
select 'falha_preco_diferente_da_sessao', count(*) from reserva r join sessao s on s.id = r.sessao_id
    where r.codigo not in (select codigo from carga_base) and r.preco_centavos <> s.preco_centavos
union all
select 'falha_pagamento_de_outra_conta', count(distinct p.codigo) from pagamento p
    join reserva r on r.codigo = p.codigo where p.usuario_id is distinct from r.usuario_id
union all
select 'falha_lugar_de_outra_sala', count(*) from reserva r
    join sessao s on s.id = r.sessao_id join assento a on a.id = r.assento_id
    where r.codigo not in (select codigo from carga_base) and a.sala_id <> s.sala_id
union all
select 'falha_201_que_nao_esta_no_banco', count(*) from com_201 c
    where not exists (select 1 from novas n join usuario u on u.id = n.usuario_id
                      join pedido p on p.codigo = n.codigo
                      where n.codigo = c.codigo and u.email = 'carga' || p.usuario || '@exemplo.invalid')
union all
select 'falha_no_banco_sem_201_e_sem_explicacao', count(*) from novas
    where codigo not in (select codigo from com_201) and codigo not in (select codigo from em_duvida)
union all
select 'falha_recusado_mas_gravado', count(*) from novas n
    where not exists (select 1 from resposta r where r.codigo = n.codigo and (r.status in (0, 201) or r.status >= 500))
      and exists (select 1 from resposta r where r.codigo = n.codigo)
union all
select 'falha_cancelamento', count(*) from novas n
    where (n.canceladas > 0 and n.codigo not in (select codigo from cancelamento))
       or (n.canceladas = 0 and n.codigo in (select codigo from cancelamento where status = 204))
union all
select 'no_banco_sem_201_mas_em_duvida', count(*) from novas
    where codigo not in (select codigo from com_201) and codigo in (select codigo from em_duvida)
union all select 'codigos_com_201', count(*) from com_201
union all select 'compras_no_banco', count(*) from novas
union all select 'lugares_vendidos_na_rodada', coalesce(sum(linhas - canceladas), 0) from novas
union all select 'compras_canceladas', count(*) from novas where canceladas > 0
union all select 'envios_em_duvida', count(*) from em_duvida
union all select 'lugares_guardados', count(*) from reserva_temporaria where expira_em > now()
union all select 'contas_com_lugar_guardado', count(distinct usuario_id) from reserva_temporaria where expira_em > now();
