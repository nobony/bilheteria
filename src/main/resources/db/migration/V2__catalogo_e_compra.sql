alter table evento
    add column tipo          text    not null default 'cinema' check (tipo in ('cinema', 'teatro')),
    add column cartaz        text    unique,
    add column sinopse       text    not null default '',
    add column credito       text    not null default '',
    add column duracao_min   integer not null default 90 check (duracao_min > 0),
    add column classificacao text    not null default 'L' check (classificacao in ('L', '10', '12', '14', '16', '18')),
    add column publicado     boolean not null default false;

alter table sala
    add column tipo text not null default 'cinema' check (tipo in ('cinema', 'teatro'));

alter table sessao
    add column preco_centavos integer not null default 0 check (preco_centavos >= 0),
    add constraint sessao_sala_horario_unico unique (sala_id, horario);

-- Uma compra pode ter vários assentos: as reservas dela dividem o mesmo código.
-- O preço é copiado na compra, para um ingresso antigo não mudar quando a sessão mudar de preço.
alter table reserva
    add column codigo         uuid    not null default gen_random_uuid(),
    add column preco_centavos integer not null default 0 check (preco_centavos >= 0);

create index reserva_codigo_idx on reserva (codigo);
