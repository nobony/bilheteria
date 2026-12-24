-- A versão anterior continua vendendo durante a migração. Em um deadlock, quem desiste deve ser o pedido dela,
-- que pode ser repetido, e não a migração (o mesmo motivo da V5).
set local deadlock_timeout = '5s';

-- Pagamento simulado (decisão 15). Nenhum dado de cartão. A chave é o código da compra: o banco garante uma
-- cobrança por compra. Compras de antes desta migração, e as da demonstração, não têm linha aqui.
create table pagamento (
    codigo         uuid        primary key,
    usuario_id     bigint      not null references usuario (id),
    valor_centavos integer     not null check (valor_centavos >= 0),
    pago_em        timestamptz not null default now(),
    estornado_em   timestamptz
);

-- Cancelar não apaga (decisão 16): a reserva fica, marcada. Nula quer dizer que vale.
alter table reserva add column cancelada_em timestamptz;

-- Só as reservas que valem disputam o lugar. O nome continua o mesmo: é a regra que impede a venda dupla.
alter table reserva drop constraint reserva_assento_unico;
create unique index reserva_assento_unico on reserva (sessao_id, assento_id) where cancelada_em is null;

-- Era sempre "false". Agora é nula na reserva cancelada, e uma chave estrangeira com valor nulo não é conferida:
-- uma sessão só com reservas canceladas pode ser cancelada. Exige PostgreSQL 17 ou mais novo.
alter table reserva
    alter column sessao_cancelada set expression as (case when cancelada_em is null then false end);

-- Cancelamento e estorno não têm volta, e a hora é a do banco, não a que a API mandar.
-- Reserva de sessão que já começou não se cancela: nem uma API invadida reescreve o passado.
create function carimbar_cancelamento() returns trigger language plpgsql as $$
begin
    if old.cancelada_em is not null then
        raise exception 'um cancelamento não muda' using errcode = 'restrict_violation';
    end if;
    if new.cancelada_em is not null then
        if exists (select 1 from sessao where id = old.sessao_id and horario <= now()) then
            raise exception 'a sessão já começou' using errcode = 'restrict_violation';
        end if;
        new.cancelada_em := now();
    end if;
    return new;
end
$$;
create trigger reserva_cancelamento_sem_volta before update of cancelada_em on reserva
    for each row execute function carimbar_cancelamento();

create function carimbar_estorno() returns trigger language plpgsql as $$
begin
    if old.estornado_em is not null then
        raise exception 'um estorno não muda' using errcode = 'restrict_violation';
    end if;
    if new.estornado_em is not null then
        new.estornado_em := now();
    end if;
    return new;
end
$$;
create trigger pagamento_estorno_sem_volta before update of estornado_em on pagamento
    for each row execute function carimbar_estorno();

-- A API não apaga, não muda valor e não escolhe as datas. Só marca o cancelamento e o estorno.
grant select on pagamento to bilheteria_api;
grant insert (codigo, usuario_id, valor_centavos), update (estornado_em) on pagamento to bilheteria_api;
grant update (cancelada_em) on reserva to bilheteria_api;
