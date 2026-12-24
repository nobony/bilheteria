package io.github.nobony.bilheteria;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** A tabela reserva_temporaria. A hora é sempre a do banco, e uma linha vencida vale como lugar livre. */
@Repository
class ReservaTemporariaRepository {

    record LugarGuardado(long sessaoId, long assentoId, int segundos) {}

    /** Até quando vale uma guarda, e quantos segundos isso dá. */
    record Prazo(OffsetDateTime venceEm, int segundos) {}

    private final JdbcClient jdbc;

    ReservaTemporariaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Põe em fila os pedidos da mesma pessoa. A vez passa ao próximo quando a transação termina.
     * A trava com dois números nunca se confunde com a do código da compra, que usa um só.
     */
    void esperarAVez(long usuarioId) {
        jdbc.sql("select pg_advisory_xact_lock(1, mod(:usuarioId, 2147483647)::integer)")
                .param("usuarioId", usuarioId)
                .query()
                .singleRow();
    }

    /** Na mesma sessão vale o prazo que a pessoa já tinha: trocar de lugar não dá mais tempo. */
    Prazo prazoPara(long usuarioId, long sessaoId, Duration duracao) {
        return jdbc.sql("""
                select vence_em, ceil(extract(epoch from vence_em - now()))::integer as segundos
                from (
                    select coalesce(max(expira_em), now() + :milissegundos * interval '1 millisecond') as vence_em
                    from reserva_temporaria
                    where usuario_id = :usuarioId and sessao_id = :sessaoId and expira_em > now()
                ) as atual
                """)
                .param("milissegundos", duracao.toMillis())
                .param("usuarioId", usuarioId)
                .param("sessaoId", sessaoId)
                .query(Prazo.class)
                .single();
    }

    /**
     * Guarda um lugar. Devolve false se a sessão não está à venda, se o lugar não é da sala ou se outra pessoa
     * o guardou e o prazo dela não venceu.
     */
    boolean guardar(long usuarioId, long sessaoId, long assentoId, OffsetDateTime venceEm) {
        return jdbc.sql("""
                insert into reserva_temporaria (sessao_id, assento_id, usuario_id, expira_em)
                select s.id, a.id, :usuarioId, :venceEm
                from sessao s
                join evento e on e.id = s.evento_id
                join assento a on a.sala_id = s.sala_id
                where s.id = :sessaoId and a.id = :assentoId
                  and e.publicado and not s.cancelada and s.horario > now()
                for key share of s
                on conflict (sessao_id, assento_id) do update
                    set usuario_id = excluded.usuario_id, expira_em = excluded.expira_em
                    where reserva_temporaria.expira_em <= now()
                       or reserva_temporaria.usuario_id = excluded.usuario_id
                """)
                .param("usuarioId", usuarioId)
                .param("venceEm", venceEm)
                .param("sessaoId", sessaoId)
                .param("assentoId", assentoId)
                .update() == 1;
    }

    boolean lugarAVenda(long sessaoId, long assentoId) {
        return jdbc.sql("""
                select exists (
                    select 1 from sessao s
                    join evento e on e.id = s.evento_id
                    join assento a on a.sala_id = s.sala_id
                    where s.id = :sessaoId and a.id = :assentoId
                      and e.publicado and not s.cancelada and s.horario > now())
                """)
                .param("sessaoId", sessaoId)
                .param("assentoId", assentoId)
                .query(Boolean.class)
                .single();
    }

    boolean algumVendido(long sessaoId, Collection<Long> assentoIds) {
        return jdbc.sql("""
                select exists (select 1 from reserva
                               where sessao_id = :sessaoId and assento_id in (:assentoIds) and cancelada_em is null)
                """)
                .param("sessaoId", sessaoId)
                .param("assentoIds", assentoIds)
                .query(Boolean.class)
                .single();
    }

    /**
     * Solta o que a pessoa tinha além destes lugares. As linhas vencidas ficam: já valem como livres, e mexer
     * nelas poderia travar com quem as está tomando.
     */
    void soltarOsOutros(long usuarioId, long sessaoId, Collection<Long> assentoIds) {
        jdbc.sql("""
                delete from reserva_temporaria
                where usuario_id = :usuarioId and expira_em > now()
                  and not (sessao_id = :sessaoId and assento_id in (:assentoIds))
                """)
                .param("usuarioId", usuarioId)
                .param("sessaoId", sessaoId)
                .param("assentoIds", assentoIds)
                .update();
    }

    void soltarTudo(long usuarioId) {
        jdbc.sql("delete from reserva_temporaria where usuario_id = :usuarioId and expira_em > now()")
                .param("usuarioId", usuarioId)
                .update();
    }

    /** O que a pessoa tem guardado em sessão que ainda está à venda, com os segundos que restam. */
    List<LugarGuardado> buscar(long usuarioId) {
        return jdbc.sql("""
                select t.sessao_id, t.assento_id, ceil(extract(epoch from t.expira_em - now()))::integer as segundos
                from reserva_temporaria t
                join sessao s on s.id = t.sessao_id
                join evento e on e.id = s.evento_id
                where t.usuario_id = :usuarioId and t.expira_em > now()
                  and e.publicado and not s.cancelada and s.horario > now()
                order by t.assento_id
                """)
                .param("usuarioId", usuarioId)
                .query(LugarGuardado.class)
                .list();
    }
}
