-- A API anterior continua atendendo durante a migração. Se as duas travarem uma à outra, o PostgreSQL cancela
-- quem percebe primeiro. Com uma espera maior aqui, quem percebe é um pedido, que pode ser repetido.
set local deadlock_timeout = '5s';

-- Eventos: o cartaz tipográfico, e a versão, que cresce a cada mudança (veja a decisão 11).
alter table evento
    add column cartaz_cor        text    not null default 'branco' check (cartaz_cor in ('branco', 'vermelho', 'preto')),
    add column cartaz_composicao text    not null default 'pilha' check (cartaz_composicao in ('pilha', 'disco', 'queda')),
    add column versao            integer not null default 1;

-- Uma sala arquivada não recebe sessões novas. As que ela já tem continuam.
alter table sala add column arquivada boolean not null default false;

alter table sessao
    add column cancelada   boolean not null default false,
    add column versao      integer not null default 1,
    -- Cópia da duração do evento, para o banco saber até quando a sala fica ocupada.
    -- Vazia em uma sessão antiga que já se sobrepunha a outra: ela fica fora da regra lá de baixo.
    add column duracao_min integer;

update sessao s set duracao_min = e.duracao_min
from evento e
where e.id = s.evento_id
  and not exists (
      select 1 from sessao antes join evento ea on ea.id = antes.evento_id
      where antes.sala_id = s.sala_id
        and (antes.horario, antes.id) < (s.horario, s.id)
        and antes.horario + ea.duracao_min * interval '1 minute' + interval '15 minutes' > s.horario);

-- Quem preenche a cópia é o banco. A API não tem permissão para escrever nesta coluna.
create function copiar_duracao() returns trigger language plpgsql as $$
begin
    -- "for share" faz uma mudança de duração esperar esta sessão ser gravada, e vice-versa.
    select duracao_min into new.duracao_min from evento where id = new.evento_id for share;
    -- Sem isto, um comando que criasse a sessão antes do evento deixaria a duração vazia, fora da regra.
    if not found then
        raise exception 'evento inexistente' using errcode = 'foreign_key_violation';
    end if;
    return new;
end
$$;
create trigger sessao_copia_duracao before insert on sessao
    for each row execute function copiar_duracao();

-- "security definer" roda como o dono, porque a API não pode mudar a coluna. O que já passou fica como estava.
create function atualizar_duracao() returns trigger language plpgsql
    security definer set search_path = pg_catalog, public, pg_temp as $$
begin
    update sessao set duracao_min = new.duracao_min
    where evento_id = new.id and horario > now() and duracao_min is not null;
    return null;
end
$$;
create trigger evento_muda_duracao after update of duracao_min on evento
    for each row when (old.duracao_min <> new.duracao_min) execute function atualizar_duracao();

-- Duas sessões não ocupam a mesma sala ao mesmo tempo, contando 15 minutos para esvaziar e limpar.
-- A extensão faz o índice gist aceitar "=" junto com "&&", que quer dizer "se sobrepõe a".
-- O "at time zone" existe porque um índice só aceita contas que não dependem do fuso de quem pergunta.
create extension if not exists btree_gist;
alter table sessao
    drop constraint sessao_sala_horario_unico,
    add constraint sessao_sem_sobreposicao exclude using gist (
        sala_id with =,
        tsrange(horario at time zone 'UTC',
                horario at time zone 'UTC' + duracao_min * interval '1 minute' + interval '15 minutes') with &&
    ) where (duracao_min is not null and not cancelada);

-- Sessão cancelada e ingresso vendido não podem existir juntos. Toda reserva leva um "false" fixo, e a chave
-- estrangeira exige uma sessão com cancelada = false. Cancelar uma sessão vendida quebraria essa ligação.
alter table sessao add constraint sessao_id_cancelada_unico unique (id, cancelada);
alter table reserva
    add column sessao_cancelada boolean generated always as (false) stored,
    -- O nome é copiado na compra, como o preço: se o evento mudar de nome, o ingresso continua dizendo o que foi comprado.
    -- Quem preenche é o gatilho logo abaixo, inclusive nas compras da API anterior durante a atualização.
    add column evento_nome text;

update reserva r set evento_nome = e.nome
from sessao s join evento e on e.id = s.evento_id
where s.id = r.sessao_id;

create function copiar_nome_do_evento() returns trigger language plpgsql as $$
begin
    select e.nome into new.evento_nome from sessao s join evento e on e.id = s.evento_id where s.id = new.sessao_id;
    return new;
end
$$;
create trigger reserva_copia_nome before insert on reserva
    for each row execute function copiar_nome_do_evento();

alter table reserva add constraint reserva_sessao_nao_cancelada
    foreign key (sessao_id, sessao_cancelada) references sessao (id, cancelada);

-- Quem mudou o quê. A API só acrescenta: não lê, não altera e não apaga.
create table registro_admin (
    id         bigint generated always as identity primary key,
    quando     timestamptz not null default now(),
    usuario_id bigint      not null references usuario (id),
    acao       text        not null
);

-- O que não está aqui a API não faz: apagar, mudar o evento, a sala ou o horário de uma sessão, mexer nos lugares
-- de uma sala, escolher um cartaz desenhado.
grant insert (nome, tipo, sinopse, credito, duracao_min, classificacao, cartaz_cor, cartaz_composicao),
      update (nome, tipo, sinopse, credito, duracao_min, classificacao, cartaz_cor, cartaz_composicao, publicado, versao)
    on evento to bilheteria_api;
grant insert (nome, tipo), update (arquivada) on sala to bilheteria_api;
grant insert (sala_id, nome) on assento to bilheteria_api;
grant insert (evento_id, sala_id, horario, preco_centavos), update (preco_centavos, cancelada, versao)
    on sessao to bilheteria_api;
grant insert (usuario_id, acao) on registro_admin to bilheteria_api;

-- Com o insert na tabela inteira, a API escolheria o "id" e travaria as vendas seguintes.
revoke insert on reserva from bilheteria_api;
grant insert (codigo, usuario_id, sessao_id, assento_id, nome_cliente, preco_centavos) on reserva to bilheteria_api;
