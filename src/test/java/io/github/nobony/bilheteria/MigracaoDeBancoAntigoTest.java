package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;

/** Aplica as migrações em um banco com dados antigos e tortos. Usa um banco próprio, criado e apagado aqui. */
@SpringBootTest
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
class MigracaoDeBancoAntigoTest {

    private static final String BANCO = "bilheteria_teste_migracao";

    @Autowired
    DadosDeTeste dados;

    DriverManagerDataSource antigo;
    JdbcClient jdbc;

    @BeforeEach
    void criarOBanco(@Value("${spring.datasource.url}") String url, @Value("${spring.flyway.user}") String dono,
            @Value("${spring.flyway.password}") String senha) {
        dados.alterar("drop database if exists " + BANCO + " with (force)");
        dados.alterar("create database " + BANCO);
        antigo = new DriverManagerDataSource(url.replaceFirst("[^/]+$", BANCO), dono, senha);
        jdbc = JdbcClient.create(antigo);
    }

    @AfterEach
    void apagarOBanco() {
        dados.alterar("drop database " + BANCO + " with (force)");
    }

    @Test
    void aV5AceitaSessoesQueJaSeSobrepunhamEPreservaAsReservas() {
        migrarAte("4");
        // Na V1, um evento só tinha nome, e nada impedia duas sessões na mesma sala com minutos de diferença.
        jdbc.sql("insert into evento (nome) values ('Filme teste')").update();
        jdbc.sql("insert into sala (nome) values ('Sala 1')").update();
        jdbc.sql("insert into assento (sala_id, nome) values (1, 'A1')").update();
        jdbc.sql("""
                insert into sessao (evento_id, sala_id, horario)
                select 1, 1, now() + minutos * interval '1 minute' from unnest(array[1000, 1010, 1200]) as minutos
                """).update();
        jdbc.sql("insert into reserva (sessao_id, assento_id, nome_cliente) values (1, 1, 'Ana'), (2, 1, 'Bruno')").update();

        migrarAte("5");

        assertThat(jdbc.sql("select coalesce(duracao_min, 0) from sessao order by id").query(Integer.class).list())
                .as("só a que se sobrepunha a uma anterior fica fora da regra").isEqualTo(List.of(90, 0, 90));
        assertThat(jdbc.sql("select nome_cliente || ', ' || evento_nome from reserva order by id").query(String.class).list())
                .containsExactly("Ana, Filme teste", "Bruno, Filme teste");
    }

    @Test
    void aV7NaoAlteraNenhumaVendaEPassaARecusarSoAVendaDupla() {
        migrarAte("6");
        jdbc.sql("insert into evento (nome, publicado) values ('Filme teste', true)").update();
        jdbc.sql("insert into sala (nome) values ('Sala 1')").update();
        jdbc.sql("insert into assento (sala_id, nome) values (1, 'A1'), (1, 'A2')").update();
        jdbc.sql("insert into sessao (evento_id, sala_id, horario, preco_centavos) values (1, 1, now() + interval '1 day', 2800)")
                .update();
        jdbc.sql("""
                insert into reserva (sessao_id, assento_id, nome_cliente, preco_centavos)
                values (1, 1, 'Ana', 2800), (1, 2, 'Bruno', 2800)""").update();
        String vendas = """
                select concat_ws(' ', id, sessao_id, assento_id, nome_cliente, preco_centavos, codigo, usuario_id,
                                 criada_em, evento_nome, sessao_cancelada) from reserva order by id""";
        var antes = jdbc.sql(vendas).query(String.class).list();

        migrarAte("7");

        assertThat(antes).hasSize(2);
        assertThat(jdbc.sql(vendas).query(String.class).list()).isEqualTo(antes);
        assertThat(jdbc.sql("select count(*) from reserva where cancelada_em is null").query(Long.class).single())
                .isEqualTo(2);
        assertThat(jdbc.sql("select count(*) from pagamento").query(Long.class).single()).isZero();
        var outraVenda = jdbc.sql("insert into reserva (sessao_id, assento_id, nome_cliente) values (1, 1, 'Caio')");
        assertThatThrownBy(outraVenda::update).hasMessageContaining("reserva_assento_unico");
        jdbc.sql("update reserva set cancelada_em = now() where id = 1").update();
        outraVenda.update();
    }

    private void migrarAte(String versao) {
        Flyway.configure().dataSource(antigo).target(versao).load().migrate();
    }
}
