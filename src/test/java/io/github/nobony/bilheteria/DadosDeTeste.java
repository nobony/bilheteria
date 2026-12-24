package io.github.nobony.bilheteria;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.springframework.jdbc.core.simple.JdbcClient;

/** Cria salas, lugares e sessões para os testes. Os nomes são sorteados porque o banco não é limpo entre eles. */
class DadosDeTeste {

    private final JdbcClient jdbc;

    DadosDeTeste(JdbcClient jdbc) {
        this.jdbc = jdbc;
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

    long contar(String sql, Object... valores) {
        return jdbc.sql(sql).params(valores).query(Long.class).single();
    }

    private long inserir(String sql, Object... valores) {
        return jdbc.sql(sql).params(valores).query(Long.class).single();
    }
}
