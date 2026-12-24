package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

/** As regras do pagamento simulado (decisão 15) e do cancelamento (decisão 16). */
@SpringBootTest
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
class PagamentoTest {

    @Autowired
    DadosDeTeste dados;

    @Autowired
    ReservaService compras;

    @Autowired
    ReservaTemporariaService temporarias;

    @Autowired
    ReservaRepository reservas;

    @Autowired
    AdministracaoService administracao;

    @Autowired
    CatalogoRepository catalogo;

    @Autowired
    AdministracaoRepository cabine;

    long ana;
    long bruno;
    long sessao;
    long a1;
    long a2;

    @BeforeEach
    void preparar() {
        ana = dados.novoUsuario().id();
        bruno = dados.novoUsuario().id();
        long sala = dados.novaSala();
        List<Long> lugares = dados.novosAssentos(sala, 2);
        a1 = lugares.getFirst();
        a2 = lugares.getLast();
        sessao = dados.novaSessao(sala, "1 day");
        dados.alterar("update sessao set preco_centavos = 2800 where id = ?", sessao);
    }

    @Test
    void cadaCompraTemUmPagamentoComASomaDosLugares() {
        UUID codigo = comprar(ana, a1, a2);

        assertThat(dados.contar("select valor_centavos from pagamento where codigo = ?", codigo)).isEqualTo(5600);
    }

    @Test
    void cartaoRecusadoNaoVendeEMantemOsLugaresGuardadosComOMesmoPrazo() {
        temporarias.guardar(ana, sessao, Set.of(a1, a2));
        dados.alterar("update reserva_temporaria set expira_em = now() + interval '3 minutes' where usuario_id = ?", ana);
        UUID codigo = UUID.randomUUID();

        assertThatThrownBy(() -> compras.reservar(codigo, ana, sessao, Set.of(a1, a2), "Ana", null, true))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("402");

        assertThat(reservas.buscarPorCodigo(codigo, ana)).isEmpty();
        assertThat(dados.contar("select count(*) from pagamento where codigo = ?", codigo)).isZero();
        assertThat(temporarias.buscar(ana).orElseThrow().segundos()).isBetween(120, 180);
        assertThat(temporarias.buscar(ana).orElseThrow().assentoIds()).hasSize(2);

        // O mesmo código, agora com o cartão que aprova.
        compras.reservar(codigo, ana, sessao, Set.of(a1, a2), "Ana", null, false);
        assertThat(reservas.buscarPorCodigo(codigo, ana)).hasSize(2);
    }

    @Test
    void repetirOCodigoNaoCobraDeNovoMesmoComCartaoRecusado() {
        UUID codigo = comprar(ana, a1);

        compras.reservar(codigo, ana, sessao, Set.of(a1), "Ana", null, true);

        assertThat(dados.contar("select count(*) from pagamento where codigo = ?", codigo)).isEqualTo(1);
    }

    @Test
    void cancelarEstornaLiberaOLugarENaoApagaOIngresso() {
        UUID codigo = comprar(ana, a1);

        compras.cancelar(codigo, ana);

        var linha = reservas.buscarPorCodigo(codigo, ana).getFirst();
        assertThat(linha.canceladoEm()).isNotNull();
        assertThat(linha.estornadoEm()).isNotNull();
        assertThat(reservas.listarAssentos(sessao, null)).noneMatch(ReservaRepository.AssentoDaSessao::ocupado);
        assertThat(catalogo.listarSessoes()).filteredOn(s -> s.id() == sessao).extracting(CatalogoRepository.Sessao::livres)
                .containsExactly(2L);
        UUID doBruno = comprar(bruno, a1);
        assertThat(reservas.buscarPorCodigo(doBruno, bruno)).hasSize(1);
        // Repetir o código cancelado devolve a compra cancelada, sem vender de novo.
        compras.reservar(codigo, ana, sessao, Set.of(a2), "Ana", null, false);
        assertThat(reservas.buscarPorCodigo(codigo, ana)).hasSize(1).allMatch(l -> l.canceladoEm() != null);
    }

    @Test
    void soADonaCancelaESoAntesDaSessaoComecar() {
        UUID codigo = comprar(ana, a1);
        UUID cancelado = comprar(ana, a2);
        compras.cancelar(cancelado, ana);
        assertThatThrownBy(() -> compras.cancelar(codigo, bruno)).hasMessageContaining("404");

        dados.alterar("update sessao set horario = now() - interval '1 minute' where id = ?", sessao);

        assertThatThrownBy(() -> compras.cancelar(codigo, ana)).hasMessageContaining("409");
        compras.cancelar(cancelado, ana); // repetir continua sem efeito e sem erro
        assertThat(reservas.buscarPorCodigo(codigo, ana).getFirst().canceladoEm()).isNull();
    }

    @Test
    void compraSemPagamentoTambemECancelada() {
        UUID codigo = comprar(ana, a1);
        dados.alterar("delete from pagamento where codigo = ?", codigo);

        compras.cancelar(codigo, ana);

        var linha = reservas.buscarPorCodigo(codigo, ana).getFirst();
        assertThat(linha.canceladoEm()).isNotNull();
        assertThat(linha.pagoEm()).isNull();
    }

    @Test
    void sessaoSoComCanceladasPodeSerCancelada() {
        long chefe = dados.novoAdministrador().id();
        UUID codigo = comprar(ana, a1);
        assertThatThrownBy(() -> administracao.cancelarSessao(chefe, sessao, false)).hasMessageContaining("409");
        compras.cancelar(codigo, ana);

        administracao.cancelarSessao(chefe, sessao, false);

        assertThat(reservas.buscarPorCodigo(codigo, ana).getFirst().sessaoCancelada()).isTrue();
    }

    @Test
    void cancelarASessaoComDevolucaoEstornaTodosEAnotaQuantos() {
        long chefe = dados.novoAdministrador().id();
        UUID daAna = comprar(ana, a1);
        UUID doBruno = comprar(bruno, a2);

        administracao.cancelarSessao(chefe, sessao, true);

        assertThat(dados.contar("select count(*) from pagamento where codigo in (?, ?) and estornado_em is not null",
                daAna, doBruno)).isEqualTo(2);
        assertThat(dados.contar("select count(*) from reserva where sessao_id = ? and cancelada_em is null", sessao)).isZero();
        assertThat(dados.contar("select count(*) from registro_admin where usuario_id = ? and acao = ?", chefe,
                "cancelou a sessão " + sessao + ", devolvendo 2 lugares de 2 compras")).isEqualTo(1);
    }

    @Test
    void naDecimaPrimeiraCompraCanceladaNoDiaRecusaEElaContinuaValendo() {
        UUID primeiro = comprar(ana, a1, a2); // dois lugares contam como uma compra
        compras.cancelar(primeiro, ana);
        for (int i = 0; i < 9; i++) {
            compras.cancelar(comprar(ana, a1), ana);
        }
        UUID codigo = comprar(ana, a1);

        assertThatThrownBy(() -> compras.cancelar(codigo, ana)).hasMessageContaining("429");

        assertThat(reservas.buscarPorCodigo(codigo, ana).getFirst().canceladoEm()).isNull();
        assertThat(dados.contar("select count(*) from pagamento where codigo = ? and estornado_em is null", codigo))
                .isEqualTo(1);
        compras.cancelar(primeiro, ana); // repetir continua sem efeito e sem erro
    }

    @Test
    void compraCanceladaJuntoComASessaoNaoContaNoLimite() {
        long chefe = dados.novoAdministrador().id();
        for (int i = 0; i < 9; i++) {
            compras.cancelar(comprar(ana, a1), ana);
        }
        long outraSala = dados.novaSala();
        long lugar = dados.novosAssentos(outraSala, 1).getFirst();
        long outra = dados.novaSessao(outraSala, "1 day");
        compras.reservar(UUID.randomUUID(), ana, outra, Set.of(lugar), "Ana", null, false);
        administracao.cancelarSessao(chefe, outra, true);
        UUID codigo = comprar(ana, a1);

        compras.cancelar(codigo, ana);

        assertThat(reservas.buscarPorCodigo(codigo, ana).getFirst().canceladoEm()).isNotNull();
    }

    @Test
    void seOEstornoFalhaOCancelamentoNaoFicaPelaMetade() {
        UUID codigo = comprar(ana, a1);
        // Um defeito de mentira, criado pelo dono do banco, só para o estorno desta compra.
        dados.alterar("create function falhar_no_teste() returns trigger language plpgsql as "
                + "'begin raise exception ''estorno fora do ar''; end'");
        try {
            dados.alterar("create trigger falhar_no_teste before update on pagamento for each row "
                    + "when (old.codigo = '" + codigo + "') execute function falhar_no_teste()");

            assertThatThrownBy(() -> compras.cancelar(codigo, ana)).hasMessageContaining("estorno fora do ar");
        } finally {
            dados.alterar("drop function falhar_no_teste() cascade");
        }

        assertThat(reservas.buscarPorCodigo(codigo, ana).getFirst().canceladoEm()).isNull();
    }

    @Test
    void aCabineNaoContaComoVendidoOQueFoiCancelado() {
        UUID codigo = comprar(ana, a1);
        comprar(bruno, a2);

        compras.cancelar(codigo, ana);

        assertThat(cabine.listarSessoes()).filteredOn(s -> s.id() == sessao)
                .extracting(AdministracaoRepository.Sessao::vendidos).map(Number::longValue).containsExactly(1L);
    }

    private UUID comprar(long quem, Long... lugares) {
        UUID codigo = UUID.randomUUID();
        compras.reservar(codigo, quem, sessao, Set.of(lugares), "Ana", null, false);
        return codigo;
    }
}
