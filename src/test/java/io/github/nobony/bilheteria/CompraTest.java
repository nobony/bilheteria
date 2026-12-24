package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
class CompraTest {

    @Autowired
    DadosDeTeste dados;

    @Autowired
    ReservaService service;

    @Autowired
    ReservaRepository reservas;

    long ana;
    long sala;
    long a1;
    long a2;
    long sessao;

    @BeforeEach
    void preparar() {
        ana = dados.novoUsuario().id();
        sala = dados.novaSala();
        var assentos = dados.novosAssentos(sala, 2);
        a1 = assentos.get(0);
        a2 = assentos.get(1);
        sessao = dados.novaSessao(sala, "1 day");
    }

    @Test
    void compraDeDoisLugaresViraUmIngresso() {
        UUID codigo = comprar(sessao, Set.of(a1, a2));

        assertThat(reservas.buscarPorCodigo(codigo, ana))
                .extracting(ReservaRepository.LinhaDoIngresso::assento)
                .containsExactly("A1", "A2");
    }

    @Test
    void seUmLugarJaFoiVendidoNenhumEGravado() {
        comprar(sessao, Set.of(a1));

        assertThatThrownBy(() -> comprar(sessao, Set.of(a1, a2))).isInstanceOf(DuplicateKeyException.class);

        assertThat(ocupados()).isEqualTo(1);
    }

    @Test
    void repetirOMesmoPedidoNaoCompraDeNovo() {
        UUID codigo = UUID.randomUUID();

        service.reservar(codigo, ana, sessao, Set.of(a1), "Ana", null, false);
        service.reservar(codigo, ana, sessao, Set.of(a1), "Ana", null, false);

        assertThat(reservas.buscarPorCodigo(codigo, ana)).hasSize(1);
        assertThat(ocupados()).isEqualTo(1);
    }

    @Test
    void codigoDeOutraPessoaNaoCompraNemMostraACompraDela() {
        UUID codigo = comprar(sessao, Set.of(a1));
        long bruno = dados.novoUsuario().id();

        // A mesma exceção de um lugar ocupado, mesmo com o lugar livre.
        assertThatThrownBy(() -> service.reservar(codigo, bruno, sessao, Set.of(a2), "Bruno", null, false))
                .isInstanceOf(DuplicateKeyException.class);

        assertThat(reservas.buscarPorCodigo(codigo, bruno)).isEmpty();
        assertThat(reservas.buscarDoUsuario(bruno)).isEmpty();
        assertThat(ocupados()).isEqualTo(1);
    }

    @Test
    void compraDeAntesDasContasNaoAbreNemPodeSerTomada() {
        UUID codigo = comprar(sessao, Set.of(a1));
        dados.alterar("update reserva set usuario_id = null where codigo = ?", codigo);

        assertThatThrownBy(() -> service.reservar(codigo, ana, sessao, Set.of(a2), "Ana", null, false))
                .isInstanceOf(DuplicateKeyException.class);

        assertThat(reservas.buscarPorCodigo(codigo, ana)).isEmpty();
        assertThat(ocupados()).as("o lugar continua reservado").isEqualTo(1);
    }

    @Test
    void ingressoGuardaOPrecoDoDiaDaCompra() {
        dados.alterar("update sessao set preco_centavos = 2800 where id = ?", sessao);
        UUID codigo = comprar(sessao, Set.of(a1));
        dados.alterar("update sessao set preco_centavos = 9900 where id = ?", sessao);

        assertThat(reservas.buscarPorCodigo(codigo, ana).getFirst().precoCentavos()).isEqualTo(2800);
    }

    @Test
    void lugarDeOutraSalaDesfazACompraInteira() {
        long deOutraSala = dados.novosAssentos(dados.novaSala(), 1).getFirst();

        assertThatThrownBy(() -> comprar(sessao, Set.of(a1, deOutraSala))).isInstanceOf(ResponseStatusException.class);

        assertThat(ocupados()).isZero();
    }

    @Test
    void sessaoQueJaComecouNaoVende() {
        long passada = dados.novaSessao(sala, "-1 hour");

        assertThatThrownBy(() -> comprar(passada, Set.of(a1))).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void eventoNaoPublicadoNaoVendeNemMostraOMapa() {
        dados.alterar("update evento set publicado = false where id = (select evento_id from sessao where id = ?)", sessao);

        assertThatThrownBy(() -> comprar(sessao, Set.of(a1))).isInstanceOf(ResponseStatusException.class);

        assertThat(reservas.listarAssentos(sessao, null)).isEmpty();
    }

    private UUID comprar(long sessaoId, Set<Long> assentos) {
        UUID codigo = UUID.randomUUID();
        service.reservar(codigo, ana, sessaoId, assentos, "Ana", null, false);
        return codigo;
    }

    private long ocupados() {
        return reservas.listarAssentos(sessao, null).stream()
                .filter(ReservaRepository.AssentoDaSessao::ocupado).count();
    }
}
