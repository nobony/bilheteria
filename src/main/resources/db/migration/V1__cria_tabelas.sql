create table evento (
    id   bigint generated always as identity primary key,
    nome text not null
);

create table sala (
    id   bigint generated always as identity primary key,
    nome text not null unique
);

create table assento (
    id      bigint generated always as identity primary key,
    sala_id bigint not null references sala (id),
    nome    text not null,
    unique (sala_id, nome)
);

create table sessao (
    id        bigint generated always as identity primary key,
    evento_id bigint not null references evento (id),
    sala_id   bigint not null references sala (id),
    horario   timestamptz not null
);

create table reserva (
    id           bigint generated always as identity primary key,
    sessao_id    bigint not null references sessao (id),
    assento_id   bigint not null references assento (id),
    nome_cliente text not null,
    criada_em    timestamptz not null default now(),
    constraint reserva_assento_unico unique (sessao_id, assento_id)
);
