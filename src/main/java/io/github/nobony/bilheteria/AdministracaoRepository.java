package io.github.nobony.bilheteria;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** O SQL da administração. As consultas contam só as sessões que ainda vão acontecer. */
@Repository
class AdministracaoRepository {

    record Evento(long id, String nome, String tipo, String cartaz, String cartazCor, String cartazComposicao,
            String sinopse, String credito, int duracaoMin, String classificacao, boolean publicado, int versao) {}

    record Sala(long id, String nome, String tipo, boolean arquivada, int fileiras, int lugares, int sessoes) {}

    record Sessao(long id, long eventoId, String evento, long salaId, String sala, OffsetDateTime horario,
            OffsetDateTime fim, int precoCentavos, int versao, int vendidos, int lugares) {}

    private final JdbcClient jdbc;

    AdministracaoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Evento> listarEventos() {
        return jdbc.sql("""
                select id, nome, tipo, cartaz, cartaz_cor, cartaz_composicao, sinopse, credito, duracao_min,
                       classificacao, publicado, versao
                from evento
                order by publicado desc, nome, id
                """)
                .query(Evento.class)
                .list();
    }

    long criarEvento(AdministracaoController.DadosDoEvento dados) {
        return comDados(dados, """
                insert into evento (nome, tipo, sinopse, credito, duracao_min, classificacao, cartaz_cor,
                                    cartaz_composicao)
                values (:nome, :tipo, :sinopse, :credito, :duracaoMin, :classificacao, :cartazCor, :cartazComposicao)
                returning id
                """)
                .query(Long.class)
                .single();
    }

    /** Se a versão já é outra, não muda nada e devolve 0. */
    int mudarEvento(long id, int versao, AdministracaoController.DadosDoEvento dados) {
        return comDados(dados, """
                update evento
                set nome = :nome, tipo = :tipo, sinopse = :sinopse, credito = :credito, duracao_min = :duracaoMin,
                    classificacao = :classificacao, cartaz_cor = :cartazCor, cartaz_composicao = :cartazComposicao,
                    versao = versao + 1
                where id = :id and versao = :versao
                """)
                .param("id", id)
                .param("versao", versao)
                .update();
    }

    int publicar(long id, int versao, boolean publicado) {
        return jdbc.sql("""
                update evento set publicado = :publicado, versao = versao + 1 where id = :id and versao = :versao
                """)
                .param("id", id)
                .param("versao", versao)
                .param("publicado", publicado)
                .update();
    }

    boolean existeEvento(long id) {
        return existe("select exists (select 1 from evento where id = :id)", id);
    }

    List<Sala> listarSalas() {
        return jdbc.sql("""
                select s.id, s.nome, s.tipo, s.arquivada,
                       (select count(distinct regexp_replace(a.nome, '[0-9]+$', '')) from assento a
                        where a.sala_id = s.id) as fileiras,
                       (select count(*) from assento a where a.sala_id = s.id) as lugares,
                       (select count(*) from sessao se
                        where se.sala_id = s.id and se.horario > now() and not se.cancelada) as sessoes
                from sala s
                order by s.arquivada, s.nome
                """)
                .query(Sala.class)
                .list();
    }

    long criarSala(String nome, String tipo) {
        return jdbc.sql("insert into sala (nome, tipo) values (:nome, :tipo) returning id")
                .param("nome", nome)
                .param("tipo", tipo)
                .query(Long.class)
                .single();
    }

    /** A1, A2, A3... O 65 é o código da letra A. O mapa desenha os lugares na ordem do id, por isso o "order by". */
    void criarAssentos(long salaId, int fileiras, int lugaresPorFileira) {
        jdbc.sql("""
                insert into assento (sala_id, nome)
                select :salaId, chr(64 + fileira) || lugar
                from generate_series(1, :fileiras) as fileira, generate_series(1, :lugares) as lugar
                order by fileira, lugar
                """)
                .param("salaId", salaId)
                .param("fileiras", fileiras)
                .param("lugares", lugaresPorFileira)
                .update();
    }

    int arquivarSala(long id, boolean arquivada) {
        return jdbc.sql("update sala set arquivada = :arquivada where id = :id")
                .param("id", id)
                .param("arquivada", arquivada)
                .update();
    }

    List<Sessao> listarSessoes() {
        return jdbc.sql("""
                select s.id, s.evento_id, e.nome as evento, s.sala_id, sa.nome as sala, s.horario,
                       s.horario + coalesce(s.duracao_min, e.duracao_min) * interval '1 minute' as fim,
                       s.preco_centavos, s.versao,
                       (select count(*) from reserva r where r.sessao_id = s.id and r.cancelada_em is null) as vendidos,
                       (select count(*) from assento a where a.sala_id = s.sala_id) as lugares
                from sessao s
                join evento e on e.id = s.evento_id
                join sala sa on sa.id = s.sala_id
                where s.horario > now() and not s.cancelada
                order by s.horario, s.id
                """)
                .query(Sessao.class)
                .list();
    }

    /**
     * Vazio se o evento não existe ou se a sala não existe ou está arquivada. O "for no key update" põe em fila as
     * sessões novas da mesma sala. Sem a fila, duas que se sobrepõem esperariam uma pela outra (deadlock).
     */
    Optional<Long> criarSessao(long eventoId, long salaId, OffsetDateTime horario, int precoCentavos) {
        return jdbc.sql("""
                insert into sessao (evento_id, sala_id, horario, preco_centavos)
                select e.id, sa.id, :horario, :precoCentavos
                from evento e, sala sa
                where e.id = :eventoId and sa.id = :salaId and not sa.arquivada
                for no key update of sa
                returning id
                """)
                .param("eventoId", eventoId)
                .param("salaId", salaId)
                .param("horario", horario)
                .param("precoCentavos", precoCentavos)
                .query(Long.class)
                .optional();
    }

    int mudarPreco(long id, int versao, int precoCentavos) {
        return jdbc.sql("""
                update sessao set preco_centavos = :precoCentavos, versao = versao + 1
                where id = :id and versao = :versao and horario > now() and not cancelada
                """)
                .param("id", id)
                .param("versao", versao)
                .param("precoCentavos", precoCentavos)
                .update();
    }

    /**
     * "for update" espera as compras e os cancelamentos em andamento nesta sessão, e faz os novos esperarem.
     * Devolve false se ela não existe, já começou ou já foi cancelada.
     */
    boolean travarSessaoFutura(long id) {
        return jdbc.sql("select id from sessao where id = :id and horario > now() and not cancelada for update")
                .param("id", id)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    int cancelarSessao(long id) {
        return jdbc.sql("""
                update sessao set cancelada = true, versao = versao + 1
                where id = :id and horario > now() and not cancelada
                """)
                .param("id", id)
                .update();
    }

    boolean existeSessao(long id) {
        return existe("select exists (select 1 from sessao where id = :id and horario > now() and not cancelada)", id);
    }

    void registrar(long usuarioId, String acao) {
        jdbc.sql("insert into registro_admin (usuario_id, acao) values (:usuarioId, :acao)")
                .param("usuarioId", usuarioId)
                .param("acao", acao)
                .update();
    }

    private JdbcClient.StatementSpec comDados(AdministracaoController.DadosDoEvento dados, String sql) {
        return jdbc.sql(sql)
                .param("nome", dados.nome().strip())
                .param("tipo", dados.tipo())
                .param("sinopse", dados.sinopse().strip())
                .param("credito", dados.credito().strip())
                .param("duracaoMin", dados.duracaoMin())
                .param("classificacao", dados.classificacao())
                .param("cartazCor", dados.cartazCor())
                .param("cartazComposicao", dados.cartazComposicao());
    }

    private boolean existe(String sql, long id) {
        return jdbc.sql(sql).param("id", id).query(Boolean.class).single();
    }
}
