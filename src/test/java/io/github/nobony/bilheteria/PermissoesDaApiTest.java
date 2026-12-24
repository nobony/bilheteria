package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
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

        service.reservar(codigo, ana, sessao, Set.of(lugar), "Ana", null, false);

        assertThat(reservas.buscarPorCodigo(codigo, ana)).hasSize(1);
        assertThat(catalogo.listarEventos()).isNotEmpty();
        assertThat(catalogo.listarSessoes()).isNotEmpty();
    }

    // O "where false" protege os dados se uma permissão for dada por engano: a recusa não depende das linhas.
    @ParameterizedTest
    @ValueSource(strings = {
            "delete from reserva where false",
            "delete from pagamento where false",
            "truncate pagamento",
            "update pagamento set valor_centavos = 0 where false",
            "update pagamento set codigo = gen_random_uuid() where false",
            "update pagamento set usuario_id = 1 where false",
            "update pagamento set pago_em = now() where false",
            "insert into pagamento (codigo, usuario_id, valor_centavos, pago_em) values (gen_random_uuid(), 0, 0, now())",
            "insert into pagamento (codigo, usuario_id, valor_centavos, estornado_em) values (gen_random_uuid(), 0, 0, now())",
            "update reserva set codigo = gen_random_uuid() where false",
            "update reserva set sessao_id = 1 where false",
            "update reserva set assento_id = 1 where false",
            "update reserva set criada_em = now() where false",
            "update reserva_temporaria set sessao_id = 1 where false",
            "update reserva_temporaria set assento_id = 1 where false",
            "truncate reserva_temporaria",
            "insert into reserva (id, sessao_id, assento_id, nome_cliente) overriding system value values (1, 0, 0, 'x')",
            "update reserva set nome_cliente = 'Outra pessoa' where false",
            "insert into usuario (email, nome, senha_hash, papel) values ('x@x', 'x', 'x', 'administrador')",
            "update usuario set papel = 'administrador' where false",
            "update usuario set senha_hash = 'x' where false",
            "delete from usuario where false",
            "update reserva set usuario_id = 1 where false",
            "update reserva set preco_centavos = 0 where false",
            "update sessao set horario = now() where false",
            "update sessao set sala_id = 1 where false",
            "update sessao set evento_id = 1 where false",
            "update sessao set duracao_min = null where false",
            "insert into sessao (evento_id, sala_id, horario, duracao_min) values (0, 0, now(), 1)",
            "delete from sessao where false",
            "delete from evento where false",
            "insert into evento (nome, publicado) values ('Invasor', true)",
            "update evento set cartaz = 'onibus' where false",
            "update sala set nome = 'x' where false",
            "delete from sala where false",
            "update assento set nome = 'A1' where false",
            "update assento set sala_id = 1 where false",
            "delete from assento where false",
            "select * from registro_admin",
            "update registro_admin set acao = '' where false",
            "delete from registro_admin where false",
            "insert into registro_admin (usuario_id, acao, quando) values (0, '', now())",
            "alter table sessao disable trigger all",
            "alter table sessao drop constraint sessao_sem_sobreposicao",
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
                        "evento: INSERT",
                        "evento: UPDATE",
                        "sala: SELECT",
                        "sala: INSERT",
                        "sala: UPDATE",
                        "assento: SELECT",
                        "assento: INSERT",
                        "sessao: SELECT",
                        "sessao: INSERT",
                        "sessao: UPDATE",
                        "registro_admin: INSERT",
                        "reserva: SELECT",
                        "reserva: INSERT",
                        "reserva: UPDATE",
                        "pagamento: SELECT",
                        "pagamento: INSERT",
                        "pagamento: UPDATE",
                        "reserva_temporaria: SELECT",
                        "reserva_temporaria: INSERT",
                        "reserva_temporaria: UPDATE",
                        "reserva_temporaria: DELETE",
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

    /**
     * Sem usuario.papel, a API não cria administrador. Sem o horário, a sala e o evento da sessão no UPDATE,
     * ela não muda o que está escrito em um ingresso. As tabelas com permissão em todas as colunas ficam de fora.
     */
    @Test
    void soEscreveNestasColunas() {
        assertThat(jdbc.sql("""
                select c.relname || ' ' || lower(p.nome) || ': ' || string_agg(a.attname, ', ' order by a.attname)
                from pg_class c
                join pg_attribute a on a.attrelid = c.oid and a.attnum > 0 and not a.attisdropped
                cross join unnest(array['INSERT', 'UPDATE']) as p (nome)
                where c.relnamespace = 'public'::regnamespace and c.relkind = 'r'
                  and not has_table_privilege(c.oid, p.nome) and has_column_privilege(c.oid, a.attnum, p.nome)
                group by c.relname, p.nome
                """).query(String.class).list())
                .containsExactlyInAnyOrder(
                        "assento insert: nome, sala_id",
                        "evento insert: cartaz_composicao, cartaz_cor, classificacao, credito, duracao_min, nome, sinopse, tipo",
                        "evento update: cartaz_composicao, cartaz_cor, classificacao, credito, duracao_min, nome, publicado, "
                                + "sinopse, tipo, versao",
                        "pagamento insert: codigo, usuario_id, valor_centavos",
                        "pagamento update: estornado_em",
                        "registro_admin insert: acao, usuario_id",
                        "reserva insert: assento_id, codigo, nome_cliente, preco_centavos, sessao_id, usuario_id",
                        "reserva update: cancelada_em",
                        "reserva_temporaria insert: assento_id, expira_em, sessao_id, usuario_id",
                        "reserva_temporaria update: expira_em, usuario_id",
                        "sala insert: nome, tipo",
                        "sala update: arquivada",
                        "sessao insert: evento_id, horario, preco_centavos, sala_id",
                        "sessao update: cancelada, preco_centavos, versao",
                        "usuario insert: email, nome, senha_hash");
    }

    /** Nem uma API invadida consegue: quem recusa é o banco, e não o Java. */
    @Test
    void naoCancelaSessaoVendidaNemVendeSessaoCancelada() {
        long sala = dados.novaSala();
        List<Long> lugares = dados.novosAssentos(sala, 2);
        long vendida = dados.novaSessao(sala, "1 day");
        long cancelada = dados.novaSessao(sala, "2 days");
        long ana = dados.novoUsuario().id();
        service.reservar(UUID.randomUUID(), ana, vendida, Set.of(lugares.getFirst()), "Ana", null, false);
        jdbc.sql("update sessao set cancelada = true where id = ?").param(cancelada).update();

        recusadoPor("reserva_sessao_nao_cancelada", "update sessao set cancelada = true where id = ?", vendida);
        recusadoPor("reserva_sessao_nao_cancelada",
                "insert into reserva (sessao_id, assento_id, nome_cliente) values (?, ?, 'Ana')", cancelada, lugares.getLast());
    }

    @Test
    void naoDesfazNemMudaCancelamentoOuEstornoENaoEscolheAHora() {
        long sala = dados.novaSala();
        long lugar = dados.novosAssentos(sala, 1).getFirst();
        long sessao = dados.novaSessao(sala, "1 day");
        long ana = dados.novoUsuario().id();
        UUID codigo = UUID.randomUUID();
        service.reservar(codigo, ana, sessao, Set.of(lugar), "Ana", null, false);

        // A API manda uma data antiga, e o banco grava a hora dele.
        jdbc.sql("update reserva set cancelada_em = '2000-01-01' where codigo = ?").param(codigo).update();
        jdbc.sql("update pagamento set estornado_em = '2000-01-01' where codigo = ?").param(codigo).update();

        assertThat(dados.contar("""
                select count(*) from reserva r join pagamento p using (codigo)
                where codigo = ? and r.cancelada_em > now() - interval '1 minute'
                  and p.estornado_em > now() - interval '1 minute'""", codigo)).isEqualTo(1);
        for (String valor : List.of("null", "now() + interval '1 day'")) {
            recusadoPor("um cancelamento não muda", "update reserva set cancelada_em = " + valor + " where codigo = ?", codigo);
            recusadoPor("um estorno não muda", "update pagamento set estornado_em = " + valor + " where codigo = ?", codigo);
        }
        recusadoPor("pagamento_pkey",
                "insert into pagamento (codigo, usuario_id, valor_centavos) values (?, ?, 0)", codigo, ana);
    }

    @Test
    void naoCancelaReservaDeSessaoQueJaComecou() {
        long sala = dados.novaSala();
        long lugar = dados.novosAssentos(sala, 1).getFirst();
        long sessao = dados.novaSessao(sala, "1 day");
        UUID codigo = UUID.randomUUID();
        service.reservar(codigo, dados.novoUsuario().id(), sessao, Set.of(lugar), "Ana", null, false);
        dados.alterar("update sessao set horario = now() - interval '1 minute' where id = ?", sessao);

        recusadoPor("a sessão já começou", "update reserva set cancelada_em = now() where codigo = ?", codigo);
    }

    @Test
    void naoPoeDuasSessoesNaMesmaSalaNemMentindoADuracao() {
        long sala = dados.novaSala();
        long sessao = dados.novaSessao(sala, "1 day");
        long evento = dados.contar("select evento_id from sessao where id = ?", sessao);
        String outra = "insert into sessao (evento_id, sala_id, horario) values (?, ?, now() + interval '1 day 100 minutes')";
        recusadoPor("sessao_sem_sobreposicao", outra, evento, sala);

        // Encurta o evento, encaixa a sessão e tenta devolver a duração.
        jdbc.sql("update evento set duracao_min = 1 where id = ?").param(evento).update();
        jdbc.sql(outra).params(evento, sala).update();
        recusadoPor("sessao_sem_sobreposicao", "update evento set duracao_min = 90 where id = ?", evento);
    }

    @Test
    void naoCriaSessaoDeEventoQueAindaNaoExisteNoMesmoComando() {
        long sala = dados.novaSala();
        long proximo = dados.contar("select max(id) + 1000 from evento");

        assertThatThrownBy(() -> jdbc.sql("""
                with s as (insert into sessao (evento_id, sala_id, horario)
                           values (?, ?, now() + interval '1 day') returning id)
                select id from s""").params(proximo, sala).query(Long.class).single())
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("evento inexistente");
    }

    /** O insert é o da API anterior sem o nome do evento: ela continua vendendo, e quem copia o nome é o banco. */
    @Test
    void oBancoCopiaONomeDoEventoNaReserva() {
        long sala = dados.novaSala();
        long lugar = dados.novosAssentos(sala, 1).getFirst();
        long sessao = dados.novaSessao(sala, "1 day");
        UUID codigo = UUID.randomUUID();
        long ana = dados.novoUsuario().id();
        jdbc.sql("""
                insert into reserva (codigo, usuario_id, sessao_id, assento_id, nome_cliente, preco_centavos)
                values (?, ?, ?, ?, 'Ana', 100)""").params(codigo, ana, sessao, lugar).update();

        dados.alterar("update evento set nome = 'Outro nome' where id = (select evento_id from sessao where id = ?)",
                sessao);

        assertThat(reservas.buscarPorCodigo(codigo, ana)).extracting(ReservaRepository.LinhaDoIngresso::evento)
                .containsExactly("Show");
    }

    @Test
    void naoGuardaLugarPorMaisDeUmaHora() {
        long sala = dados.novaSala();
        long lugar = dados.novosAssentos(sala, 1).getFirst();
        long sessao = dados.novaSessao(sala, "1 day");
        long ana = dados.novoUsuario().id();

        for (String prazo : List.of("'infinity'", "now() + interval '61 minutes'")) {
            recusadoPor("reserva_temporaria_prazo_maximo",
                    "insert into reserva_temporaria (sessao_id, assento_id, usuario_id, expira_em) values (?, ?, ?, "
                            + prazo + ")", sessao, lugar, ana);
        }
    }

    private void recusadoPor(String restricao, String comando, Object... valores) {
        assertThatThrownBy(() -> jdbc.sql(comando).params(valores).update())
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining(restricao);
    }
}
