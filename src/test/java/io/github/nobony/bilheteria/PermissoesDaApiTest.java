package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.util.Set;
import java.util.UUID;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/** O que o papel da API pode e não pode fazer no banco. O JdbcClient daqui é o mesmo que a API usa. */
@SpringBootTest
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
class PermissoesDaApiTest {

    private static final String SEM_PERMISSAO = "42501";

    @Autowired
    JdbcClient jdbc;

    @Autowired
    DadosDeTeste dados;

    @Autowired
    CatalogoRepository catalogo;

    @Autowired
    ReservaService service;

    @Autowired
    ReservaRepository reservas;

    @Test
    void consegueLerOCatalogoEReservar() {
        long sala = dados.novaSala();
        long lugar = dados.novosAssentos(sala, 1).getFirst();
        long sessao = dados.novaSessao(sala, "1 day");
        long ana = dados.novoUsuario().id();
        UUID codigo = UUID.randomUUID();

        service.reservar(codigo, ana, sessao, Set.of(lugar), "Ana");

        assertThat(reservas.buscarPorCodigo(codigo, ana)).hasSize(1);
        assertThat(catalogo.listarEventos()).isNotEmpty();
        assertThat(catalogo.listarSessoes()).isNotEmpty();
    }

    // O "where false" protege os dados se uma permissão for dada por engano: a recusa não depende das linhas.
    @ParameterizedTest
    @ValueSource(strings = {
            "delete from reserva where false",
            "update reserva set nome_cliente = 'Outra pessoa' where false",
            "update sessao set preco_centavos = 1 where false",
            "insert into usuario (email, nome, senha_hash, papel) values ('x@x', 'x', 'x', 'administrador')",
            "update usuario set papel = 'administrador' where false",
            "update usuario set senha_hash = 'x' where false",
            "delete from usuario where false",
            "update reserva set usuario_id = 1 where false",
            "insert into evento (nome) values ('Invasor')",
            "create table invasora (id int)",
            "create temporary table invasora (id int)",
            "alter table reserva drop constraint reserva_assento_unico",
            "select * from flyway_schema_history",
            "set role bilheteria",
            "alter role bilheteria_api superuser",
            "select lo_create(0)",
            "select lo_creat(-1)",
            "select lo_from_bytea(0, 'x')",
            "select pg_read_file('/etc/passwd')",
            "copy (select 1) to program 'true'"})
    void naoConsegue(String comando) {
        assertThatThrownBy(() -> jdbc.sql(comando).update())
                .rootCause()
                .asInstanceOf(InstanceOfAssertFactories.type(SQLException.class))
                .extracting(SQLException::getSQLState)
                .isEqualTo(SEM_PERMISSAO);
    }

    @Test
    void naoTemPoderesEspeciaisNemParticipaDeOutroPapel() {
        assertThat(jdbc.sql("""
                select rolname from pg_roles
                where rolname = current_user
                  and not (rolsuper or rolcreatedb or rolcreaterole or rolreplication or rolbypassrls)
                  and not exists (select 1 from pg_auth_members where member = pg_roles.oid)
                """).query(String.class).list())
                .containsExactly("bilheteria_api");
    }

    @Test
    void naoEntraNosBancosQueOPostgresqlCriaSozinho() {
        assertThat(jdbc.sql("""
                select datname from pg_database
                where datname in ('postgres', 'template1') and has_database_privilege(oid, 'CONNECT, TEMPORARY')
                """).query(String.class).list())
                .isEmpty();
    }

    /** Se uma migração der uma permissão nova, este teste quebra até que ela seja escrita aqui de propósito. */
    @Test
    void asPermissoesSaoExatamenteEstas() {
        assertThat(jdbc.sql("""
                select c.relname || ': ' || p.nome
                from pg_class c
                join pg_namespace n on n.oid = c.relnamespace
                cross join unnest(array['SELECT', 'INSERT', 'UPDATE', 'DELETE', 'TRUNCATE',
                                        'REFERENCES', 'TRIGGER', 'MAINTAIN']) as p (nome)
                where n.nspname !~ '^pg_' and n.nspname <> 'information_schema'
                  and c.relkind in ('r', 'p', 'v', 'm', 'f')
                  and (has_table_privilege(c.oid, p.nome)
                       or p.nome in ('SELECT', 'INSERT', 'UPDATE', 'REFERENCES')
                          and has_any_column_privilege(c.oid, p.nome))
                """).query(String.class).list())
                .containsExactlyInAnyOrder(
                        "evento: SELECT",
                        "sala: SELECT",
                        "assento: SELECT",
                        "sessao: SELECT",
                        "reserva: SELECT",
                        "reserva: INSERT",
                        "usuario: SELECT",
                        "usuario: INSERT",
                        "spring_session: SELECT",
                        "spring_session: INSERT",
                        "spring_session: UPDATE",
                        "spring_session: DELETE",
                        "spring_session_attributes: SELECT",
                        "spring_session_attributes: INSERT",
                        "spring_session_attributes: UPDATE",
                        "spring_session_attributes: DELETE");
    }

    /** Sem a coluna "papel" nesta lista, a API não tem como criar um administrador. */
    @Test
    void aoCriarContaSoPreencheEstasColunas() {
        assertThat(jdbc.sql("""
                select column_name::text from information_schema.columns
                where table_name = 'usuario' and has_column_privilege('usuario', column_name, 'INSERT')
                """).query(String.class).list())
                .containsExactlyInAnyOrder("email", "nome", "senha_hash");
    }
}
