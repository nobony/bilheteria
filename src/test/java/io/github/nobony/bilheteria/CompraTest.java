package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@ActiveProfiles("test")
class CompraTest {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ReservaService service;

    @Autowired
    ReservaRepository reservas;

    DadosDeTeste dados;
    long sala;
    long a1;
    long a2;
    long sessao;

    @BeforeEach
    void preparar() {
        dados = new DadosDeTeste(jdbc);
        sala = dados.novaSala();
        var assentos = dados.novosAssentos(sala, 2);
        a1 = assentos.get(0);
        a2 = assentos.get(1);
        sessao = dados.novaSessao(sala, "1 day");
    }

    @Test
    void compraDeDoisLugaresViraUmIngresso() {
        UUID codigo = comprar(sessao, Set.of(a1, a2));

        assertThat(reservas.buscarPorCodigo(codigo))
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

        service.reservar(codigo, sessao, Set.of(a1), "Ana");
        service.reservar(codigo, sessao, Set.of(a1), "Ana");

        assertThat(reservas.buscarPorCodigo(codigo)).hasSize(1);
        assertThat(ocupados()).isEqualTo(1);
    }

    @Test
    void ingressoGuardaOPrecoDoDiaDaCompra() {
        jdbc.sql("update sessao set preco_centavos = 2800 where id = ?").param(sessao).update();
        UUID codigo = comprar(sessao, Set.of(a1));
        jdbc.sql("update sessao set preco_centavos = 9900 where id = ?").param(sessao).update();

        assertThat(reservas.buscarPorCodigo(codigo).getFirst().precoCentavos()).isEqualTo(2800);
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
        jdbc.sql("update evento set publicado = false where id = (select evento_id from sessao where id = ?)")
                .param(sessao).update();

        assertThatThrownBy(() -> comprar(sessao, Set.of(a1))).isInstanceOf(ResponseStatusException.class);

        assertThat(reservas.listarAssentos(sessao)).isEmpty();
    }

    private UUID comprar(long sessaoId, Set<Long> assentos) {
        UUID codigo = UUID.randomUUID();
        service.reservar(codigo, sessaoId, assentos, "Ana");
        return codigo;
    }

    private long ocupados() {
        return reservas.listarAssentos(sessao).stream()
                .filter(ReservaRepository.AssentoDaSessao::ocupado).count();
    }
}
