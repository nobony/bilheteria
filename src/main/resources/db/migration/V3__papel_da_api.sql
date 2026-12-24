-- Papel que a API usa para entrar no banco, só com o que ela precisa. O dono fica para as migrações.
-- Nasce sem login e sem senha: quem define a senha é o playbook, porque este arquivo é público.
-- Papéis são do servidor inteiro. Este pode já existir por causa de outro banco, como o de testes.
do $$
begin
    create role bilheteria_api nologin;
exception
    when duplicate_object or unique_violation then null;
end
$$;

-- Se já existia, pode ter poderes a mais: aqui ele os perde e sai de qualquer grupo.
alter role bilheteria_api nosuperuser nocreatedb nocreaterole noreplication nobypassrls;
do $$
declare
    grupo record;
begin
    for grupo in
        select roleid::regrole as papel, grantor::regrole as quem_deu
        from pg_auth_members where member = 'bilheteria_api'::regrole
    loop
        execute format('revoke %s from bilheteria_api granted by %s', grupo.papel, grupo.quem_deu);
    end loop;
end
$$;

-- Tira o que o PostgreSQL dá a qualquer papel (PUBLIC): conectar e criar tabelas temporárias.
-- Vale para todos os bancos do servidor, porque a API não tem o que fazer nos outros.
do $$
declare
    banco name;
begin
    for banco in select datname from pg_database loop
        execute format('revoke all on database %I from public', banco);
    end loop;
    execute format('grant connect on database %I to bilheteria_api', current_database());
end
$$;
revoke all on schema public from public;

-- Large objects são arquivos guardados dentro do banco. Qualquer papel pode criar, e isso encheria o disco.
revoke execute on function lo_create(oid), lo_creat(integer), lo_from_bytea(oid, bytea) from public;

grant usage on schema public to bilheteria_api;
grant select on evento, sala, assento, sessao, reserva to bilheteria_api;
grant insert on reserva to bilheteria_api;
