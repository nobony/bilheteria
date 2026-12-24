create table usuario (
    id         bigint generated always as identity primary key,
    -- 100 é o tamanho de principal_name, na tabela spring_session.
    email      text        not null check (length(email) <= 100),
    nome       text        not null,
    senha_hash text        not null,
    papel      text        not null default 'cliente' check (papel in ('cliente', 'administrador')),
    criado_em  timestamptz not null default now()
);

-- Ana@exemplo.com e ana@exemplo.com são a mesma conta.
create unique index usuario_email_unico on usuario (lower(email));

-- Aceita nulo: as compras de antes das contas e as da demonstração não têm dono.
alter table reserva add column usuario_id bigint references usuario (id);
create index reserva_usuario_idx on reserva (usuario_id);

-- Quem está conectado. As duas tabelas são cópia do esquema do Spring Session 4.2.0 (schema-postgresql.sql).
create table spring_session (
    primary_id            char(36) not null,
    session_id            char(36) not null,
    creation_time         bigint   not null,
    last_access_time      bigint   not null,
    max_inactive_interval int      not null,
    expiry_time           bigint   not null,
    principal_name        varchar(100),
    constraint spring_session_pk primary key (primary_id)
);

create unique index spring_session_ix1 on spring_session (session_id);
create index spring_session_ix2 on spring_session (expiry_time);
create index spring_session_ix3 on spring_session (principal_name);

create table spring_session_attributes (
    session_primary_id char(36)     not null,
    attribute_name     varchar(200) not null,
    attribute_bytes    bytea        not null,
    constraint spring_session_attributes_pk primary key (session_primary_id, attribute_name),
    constraint spring_session_attributes_fk foreign key (session_primary_id)
        references spring_session (primary_id) on delete cascade
);

-- A API cria contas, mas não escolhe o papel delas: a coluna "papel" fica fora da lista, e toda conta nasce cliente.
-- Sem UPDATE, ela também não promove ninguém nem troca a senha de outra pessoa.
grant select on usuario to bilheteria_api;
grant insert (email, nome, senha_hash) on usuario to bilheteria_api;
grant select, insert, update, delete on spring_session, spring_session_attributes to bilheteria_api;
