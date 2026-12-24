package io.github.nobony.bilheteria;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ReservaRepository {

    record AssentoDaSessao(long id, String nome, boolean ocupado) {}

    record LinhaDoIngresso(UUID codigo, String nomeCliente, String evento, String tipo, String cartaz,
            String cartazCor, String cartazComposicao, String classificacao, String sala, OffsetDateTime horario, int precoCentavos, String assento,
            OffsetDateTime compradoEm, Integer valorPagoCentavos, OffsetDateTime pagoEm, OffsetDateTime canceladoEm,
            OffsetDateTime estornadoEm, boolean sessaoCancelada) {}

    private static final String INGRESSO = """
                select r.codigo, r.nome_cliente, r.evento_nome as evento, e.tipo, e.cartaz,
                       e.cartaz_cor, e.cartaz_composicao, e.classificacao,
                       sa.nome as sala, s.horario, r.preco_centavos, a.nome as assento,
                       r.criada_em as comprado_em, p.valor_centavos as valor_pago_centavos, p.pago_em,
                       r.cancelada_em as cancelado_em, p.estornado_em, s.cancelada as sessao_cancelada
                from reserva r
                left join pagamento p on p.codigo = r.codigo
                join sessao s on s.id = r.sessao_id
                join evento e on e.id = s.evento_id
                join sala sa on sa.id = s.sala_id
                join assento a on a.id = r.assento_id
                """;

    private final JdbcClient jdbc;

    ReservaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Ocupado é o lugar vendido ou guardado por outra pessoa. usuarioId é nulo para quem não entrou.
     * A resposta não diz quem guardou.
     */
    List<AssentoDaSessao> listarAssentos(long sessaoId, Long usuarioId) {
        return jdbc.sql("""
                select a.id, a.nome, r.id is not null or t.assento_id is not null as ocupado
                from sessao s
                join evento e on e.id = s.evento_id
                join assento a on a.sala_id = s.sala_id
                left join reserva r on r.sessao_id = s.id and r.assento_id = a.id and r.cancelada_em is null
                left join reserva_temporaria t on t.sessao_id = s.id and t.assento_id = a.id
                     and t.expira_em > now() and t.usuario_id is distinct from :usuarioId::bigint
                where s.id = :sessaoId and e.publicado and not s.cancelada
                order by a.id
                """)
                .param("sessaoId", sessaoId)
                .param("usuarioId", usuarioId)
                .query(AssentoDaSessao.class)
                .list();
    }

    /** Põe em fila os pedidos com o mesmo código. A vez passa ao próximo quando a transação termina. */
    void esperarAVez(UUID codigo) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:codigo, 0))")
                .param("codigo", codigo.toString())
                .query()
                .singleRow();
    }

    /**
     * Grava todos os assentos em um só comando. Se um já estiver vendido, o banco recusa todos.
     * O "for key share" espera um cancelamento da sessão que esteja no meio e confere a sessão de novo depois dele.
     */
    int reservar(UUID codigo, long usuarioId, long sessaoId, Collection<Long> assentoIds, String nomeCliente,
            Integer precoVisto) {
        return jdbc.sql("""
                insert into reserva (codigo, usuario_id, sessao_id, assento_id, nome_cliente, preco_centavos)
                select :codigo, :usuarioId, s.id, a.id, :nomeCliente, s.preco_centavos
                from sessao s
                join evento e on e.id = s.evento_id
                join assento a on a.sala_id = s.sala_id
                where s.id = :sessaoId and e.publicado and not s.cancelada and s.horario > now()
                  and a.id in (:assentoIds)
                  and s.preco_centavos = coalesce(:precoVisto::integer, s.preco_centavos)
                order by a.id
                for key share of s
                """)
                .param("codigo", codigo)
                .param("usuarioId", usuarioId)
                .param("sessaoId", sessaoId)
                .param("assentoIds", assentoIds)
                .param("nomeCliente", nomeCliente)
                .param("precoVisto", precoVisto)
                .update();
    }

    /** Só vale para sessão à venda: de um rascunho, a resposta não pode revelar o preço. */
    boolean precoMudou(long sessaoId, int precoVisto) {
        return jdbc.sql("""
                select exists (
                    select 1 from sessao s join evento e on e.id = s.evento_id
                    where s.id = :sessaoId and e.publicado and not s.cancelada and s.horario > now()
                      and s.preco_centavos <> :precoVisto)
                """)
                .param("sessaoId", sessaoId)
                .param("precoVisto", precoVisto)
                .query(Boolean.class)
                .single();
    }

    /** Devolve só o que é do usuário. O código de outra pessoa responde como se não existisse. */
    List<LinhaDoIngresso> buscarPorCodigo(UUID codigo, long usuarioId) {
        return jdbc.sql(INGRESSO + "where r.codigo = :codigo and r.usuario_id = :usuarioId order by a.id")
                .param("codigo", codigo)
                .param("usuarioId", usuarioId)
                .query(LinhaDoIngresso.class)
                .list();
    }

    /** Todas as compras do usuário, da mais nova para a mais antiga. As linhas de uma compra vêm juntas. */
    List<LinhaDoIngresso> buscarDoUsuario(long usuarioId) {
        return jdbc.sql(INGRESSO + "where r.usuario_id = :usuarioId order by r.criada_em desc, r.codigo, a.id")
                .param("usuarioId", usuarioId)
                .query(LinhaDoIngresso.class)
                .list();
    }

    /** Vazio se o código não existe ou é de outra pessoa. */
    Optional<Long> sessaoDaCompra(UUID codigo, long usuarioId) {
        return jdbc.sql("select sessao_id from reserva where codigo = :codigo and usuario_id = :usuarioId limit 1")
                .param("codigo", codigo)
                .param("usuarioId", usuarioId)
                .query(Long.class)
                .optional();
    }

    /**
     * Trava a sessão como a compra faz: compras e cancelamentos andam juntos, mas esperam o administrador que
     * a está cancelando. Devolve false se ela já começou.
     */
    boolean travarSessao(long sessaoId) {
        return jdbc.sql("select horario > now() from sessao where id = :sessaoId for key share")
                .param("sessaoId", sessaoId)
                .query(Boolean.class)
                .single();
    }

    boolean temReservaValida(UUID codigo) {
        return jdbc.sql("select exists (select 1 from reserva where codigo = :codigo and cancelada_em is null)")
                .param("codigo", codigo)
                .query(Boolean.class)
                .single();
    }

    /**
     * Quantas compras (códigos, não lugares) a pessoa cancelou no período. Ficam de fora as de sessões que a
     * bilheteria cancelou.
     */
    int comprasCanceladas(long usuarioId, Duration periodo) {
        return jdbc.sql("""
                select count(distinct r.codigo)
                from reserva r
                join sessao s on s.id = r.sessao_id
                where r.usuario_id = :usuarioId and not s.cancelada
                  and r.cancelada_em > now() - :segundos * interval '1 second'
                """)
                .param("usuarioId", usuarioId)
                .param("segundos", periodo.toSeconds())
                .query(Integer.class)
                .single();
    }

    /** O banco põe a hora e não deixa desfazer. */
    void cancelarCompra(UUID codigo) {
        jdbc.sql("update reserva set cancelada_em = now() where codigo = :codigo and cancelada_em is null")
                .param("codigo", codigo)
                .update();
    }

    /** Cancela o que ainda vale na sessão e devolve os códigos, um por lugar. */
    List<UUID> cancelarDaSessao(long sessaoId) {
        return jdbc.sql("""
                update reserva set cancelada_em = now()
                where sessao_id = :sessaoId and cancelada_em is null
                returning codigo
                """)
                .param("sessaoId", sessaoId)
                .query(UUID.class)
                .list();
    }

    boolean codigoEmUso(UUID codigo) {
        return jdbc.sql("select exists (select 1 from reserva where codigo = :codigo)")
                .param("codigo", codigo)
                .query(Boolean.class)
                .single();
    }
}
