package io.github.nobony.bilheteria;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Cria salas, lugares e sessões para os testes. Os nomes são sorteados porque o banco não é limpo entre eles.
 * Entra no banco como dono, porque o papel da API não pode criar nada disso.
 */
class DadosDeTeste {

    final DataSource bancoDoDono;
    private final JdbcClient jdbc;

    DadosDeTeste(@Value("${spring.datasource.url}") String url,
            @Value("${spring.flyway.user}") String dono,
            @Value("${spring.flyway.password}") String senha) {
        bancoDoDono = new DriverManagerDataSource(url, dono, senha);
        jdbc = JdbcClient.create(bancoDoDono);
    }

    long novaSala() {
        return inserir("insert into sala (nome) values (?) returning id", "Sala " + UUID.randomUUID());
    }

    /** Cria os lugares A1, A2, A3... */
    List<Long> novosAssentos(long sala, int quantos) {
        return IntStream.rangeClosed(1, quantos)
                .mapToObj(n -> inserir("insert into assento (sala_id, nome) values (?, ?) returning id", sala, "A" + n))
                .toList();
    }

    /** Sessão de um evento publicado. "daquiA" é um intervalo do PostgreSQL, como "1 day" ou "-1 hour". */
    long novaSessao(long sala, String daquiA) {
        long evento = inserir("insert into evento (nome, publicado) values (?, true) returning id", "Show");
        return inserir("insert into sessao (evento_id, sala_id, horario) values (?, ?, now() + ?::interval) returning id",
                evento, sala, daquiA);
    }

    void alterar(String sql, Object... valores) {
        jdbc.sql(sql).params(valores).update();
    }

    long contar(String sql, Object... valores) {
        return jdbc.sql(sql).params(valores).query(Long.class).single();
    }

    private long inserir(String sql, Object... valores) {
        return jdbc.sql(sql).params(valores).query(Long.class).single();
    }
}
