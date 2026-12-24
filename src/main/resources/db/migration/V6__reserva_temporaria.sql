-- Lugares guardados por alguns minutos enquanto a pessoa decide (decisão 14). Não é venda: a tabela reserva continua
-- só com o que foi vendido, e quem impede a venda dupla continua sendo reserva_assento_unico.
create table reserva_temporaria (
    sessao_id  bigint      not null references sessao (id),
    assento_id bigint      not null references assento (id),
    usuario_id bigint      not null references usuario (id),
    -- Depois desta hora o lugar vale como livre. Ninguém precisa apagar a linha.
    expira_em  timestamptz not null,
    -- Um lugar de uma sessão só tem uma linha: duas pessoas não o guardam ao mesmo tempo.
    primary key (sessao_id, assento_id),
    -- Nem uma API invadida prende um lugar para sempre. now() em um check é seguro aqui: com o passar do tempo a
    -- condição só fica mais verdadeira, então restaurar um backup não falha.
    constraint reserva_temporaria_prazo_maximo check (expira_em <= now() + interval '1 hour')
);
-- A API procura as linhas de uma pessoa: para mostrar o que ela guardou e para soltar.
create index reserva_temporaria_usuario_idx on reserva_temporaria (usuario_id);

-- No update, só o que muda quando um lugar vencido passa para outra pessoa.
grant select, delete on reserva_temporaria to bilheteria_api;
grant insert (sessao_id, assento_id, usuario_id, expira_em), update (usuario_id, expira_em)
    on reserva_temporaria to bilheteria_api;
