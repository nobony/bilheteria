package io.github.nobony.bilheteria;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class CatalogoRepository {

    record Evento(long id, String nome, String tipo, String cartaz, String cartazCor, String cartazComposicao,
            String sinopse, String credito, int duracaoMin, String classificacao) {}

    record Sessao(long id, long eventoId, String sala, String salaTipo, OffsetDateTime horario,
            int precoCentavos, long livres) {}

    private final JdbcClient jdbc;

    CatalogoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Evento> listarEventos() {
        return jdbc.sql("""
                select e.id, e.nome, e.tipo, e.cartaz, e.cartaz_cor, e.cartaz_composicao, e.sinopse, e.credito,
                       e.duracao_min, e.classificacao
                from evento e
                where e.publicado
                  and exists (select 1 from sessao s where s.evento_id = e.id and s.horario > now() and not s.cancelada)
                order by e.id
                """)
                .query(Evento.class)
                .list();
    }

    List<Sessao> listarSessoes() {
        return jdbc.sql("""
                select s.id, s.evento_id, sa.nome as sala, sa.tipo as sala_tipo, s.horario, s.preco_centavos,
                       -- Descontam o vendido e o guardado. O "greatest" evita número negativo se um lugar
                       -- aparecer nas duas contas.
                       greatest(0, (select count(*) from assento a where a.sala_id = s.sala_id)
                     - (select count(*) from reserva r where r.sessao_id = s.id and r.cancelada_em is null)
                     - (select count(*) from reserva_temporaria t
                        where t.sessao_id = s.id and t.expira_em > now())) as livres
                from sessao s
                join sala sa on sa.id = s.sala_id
                join evento e on e.id = s.evento_id
                where e.publicado and s.horario > now() and not s.cancelada
                order by s.horario, s.id
                """)
                .query(Sessao.class)
                .list();
    }
}
