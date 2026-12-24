-- Planos das consultas do catálogo e do acesso. Uso, depois do preparar.sh:
--   podman exec -i tmpclaude-redis-db psql -U bilheteria -At < medicoes/redis/explain.sql
select (select count(*) from evento) eventos,(select count(*) from sessao) sessoes,(select count(*) from sessao where horario>now() and not cancelada) futuras,(select count(*) from assento) assentos,(select count(*) from reserva) reservas,(select count(*) from usuario) contas,(select count(*) from spring_session) acessos;
\echo ### eventos
explain (analyze, buffers) select e.id, e.nome, e.tipo, e.cartaz, e.cartaz_cor, e.cartaz_composicao, e.sinopse, e.credito, e.duracao_min, e.classificacao from evento e where e.publicado and exists (select 1 from sessao s where s.evento_id = e.id and s.horario > now() and not s.cancelada) order by e.id;
\echo ### sessoes
explain (analyze, buffers) select s.id, s.evento_id, sa.nome, sa.tipo, s.horario, s.preco_centavos, greatest(0, (select count(*) from assento a where a.sala_id = s.sala_id) - (select count(*) from reserva r where r.sessao_id = s.id and r.cancelada_em is null) - (select count(*) from reserva_temporaria t where t.sessao_id = s.id and t.expira_em > now())) from sessao s join sala sa on sa.id = s.sala_id join evento e on e.id = s.evento_id where e.publicado and s.horario > now() and not s.cancelada order by s.horario, s.id;
\echo ### acesso
select session_id as sid, primary_id as pid from spring_session limit 1 \gset
explain (analyze, buffers) SELECT S.PRIMARY_ID, S.SESSION_ID, S.CREATION_TIME, S.LAST_ACCESS_TIME, S.MAX_INACTIVE_INTERVAL, SA.ATTRIBUTE_NAME, SA.ATTRIBUTE_BYTES FROM spring_session S LEFT JOIN spring_session_attributes SA ON S.PRIMARY_ID = SA.SESSION_PRIMARY_ID WHERE S.SESSION_ID = :'sid';
\echo ### gravar ultimo uso
begin;
explain (analyze, buffers, wal) UPDATE spring_session SET SESSION_ID = SESSION_ID, LAST_ACCESS_TIME = LAST_ACCESS_TIME + 1, EXPIRY_TIME = EXPIRY_TIME + 1 WHERE PRIMARY_ID = :'pid';
rollback;
select n_tup_upd, n_tup_hot_upd from pg_stat_user_tables where relname='spring_session';
