-- Depois da programação da demonstração: 500 contas e cerca de 3.000 compras delas, com pagamento.
create extension pgcrypto;
-- O custo 10 é o mesmo do Spring Security. As 500 contas dividem um hash só, para o preparo ser rápido.
insert into usuario (email, nome, senha_hash)
select 'carga' || i || '@exemplo.invalid', 'Pessoa de carga', h.hash
from (select '{bcrypt}' || crypt(:'senha', gen_salt('bf', 10)) as hash) h, generate_series(1, 500) i;
drop extension pgcrypto;

with livres as (
    select s.id as sessao_id, a.id as assento_id, s.preco_centavos,
           row_number() over (order by md5(s.id || '/' || a.id)) as n
    from sessao s
    join assento a on a.sala_id = s.sala_id
    where not exists (select 1 from reserva r where r.sessao_id = s.id and r.assento_id = a.id)
), compras as (
    select gen_random_uuid() as codigo, l.*,
           (select id from usuario order by id offset (l.n % 500) limit 1) as usuario_id
    from livres l where l.n <= 3000
), pagas as (
    insert into pagamento (codigo, usuario_id, valor_centavos)
    select codigo, usuario_id, preco_centavos from compras
)
insert into reserva (codigo, usuario_id, sessao_id, assento_id, nome_cliente, preco_centavos)
select codigo, usuario_id, sessao_id, assento_id, 'Pessoa de carga', preco_centavos from compras;
vacuum analyze;
