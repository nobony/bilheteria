package io.github.nobony.bilheteria;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ReservaRepository {

    record AssentoDaSessao(long id, String nome, boolean ocupado) {}

    private final JdbcClient jdbc;

    ReservaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<AssentoDaSessao> listarAssentos(long sessaoId) {
        return jdbc.sql("""
                select a.id, a.nome, r.id is not null as ocupado
                from sessao s
                join assento a on a.sala_id = s.sala_id
                left join reserva r on r.sessao_id = s.id and r.assento_id = a.id
                where s.id = :sessaoId
                order by a.nome
                """)
                .param("sessaoId", sessaoId)
                .query(AssentoDaSessao.class)
                .list();
    }

    Optional<Long> reservar(long sessaoId, long assentoId, String nomeCliente) {
        return jdbc.sql("""
                insert into reserva (sessao_id, assento_id, nome_cliente)
                select s.id, a.id, :nomeCliente
                from sessao s
                join assento a on a.sala_id = s.sala_id
                where s.id = :sessaoId and a.id = :assentoId
                returning id
                """)
                .param("sessaoId", sessaoId)
                .param("assentoId", assentoId)
                .param("nomeCliente", nomeCliente)
                .query(Long.class)
                .optional();
    }
}
