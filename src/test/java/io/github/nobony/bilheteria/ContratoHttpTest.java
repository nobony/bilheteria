package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** O que a API responde a pedidos fora da regra. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ContratoHttpTest {

    @Autowired
    MockMvcTester http;

    @Autowired
    JdbcClient jdbc;

    DadosDeTeste dados;
    List<Long> assentos;
    long sessao;

    @BeforeEach
    void preparar() {
        dados = new DadosDeTeste(jdbc);
        long sala = dados.novaSala();
        assentos = dados.novosAssentos(sala, 7);
        sessao = dados.novaSessao(sala, "1 day");
    }

    @Test
    void repetirOPedidoDevolveOMesmoCodigo() {
        UUID codigo = UUID.randomUUID();
        String pedido = corpo(codigo, assentos.subList(0, 2), "Ana");

        for (int vez = 1; vez <= 2; vez++) {
            assertThat(comprar(pedido)).hasStatus(201)
                    .bodyJson().extractingPath("$.codigo").isEqualTo(codigo.toString());
        }
        assertThat(gravadas()).isEqualTo(2);
    }

    @Test
    void semCodigoOServidorGeraUm() {
        String pedido = """
                {"sessaoId": %d, "assentoIds": [%d], "nomeCliente": "Ana"}""".formatted(sessao, assentos.getFirst());

        assertThat(comprar(pedido)).hasStatus(201).bodyJson().extractingPath("$.codigo").asString().hasSize(36);
    }

    @Test
    void seteLugaresSaoRecusados() {
        assertThat(comprar(corpo(UUID.randomUUID(), assentos, "Ana"))).hasStatus(400);
        assertThat(gravadas()).isZero();
    }

    // As barras duplas mandam o código \u0000 dentro do JSON, e não o caractere.
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "123", "Ana\\u0000", "Ana\\nSouza", "Ana\\u200B", "\\u202EanA", "Ana\\ud800"})
    void nomeVazioOuComCaractereInvisivelERecusado(String nome) {
        assertThat(comprar(corpo(UUID.randomUUID(), assentos.subList(0, 1), nome))).hasStatus(400);
        assertThat(gravadas()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"José D'Ávila-Conceição", "Zoe\\u0308 O’Neil", "Ana 2ª", "李小龍"})
    void nomeRealEAceito(String nome) {
        assertThat(comprar(corpo(UUID.randomUUID(), assentos.subList(0, 1), nome))).hasStatus(201);
    }

    @Test
    void sessaoInexistenteResponde404() {
        assertThat(http.get().uri("/sessoes/0/assentos")).hasStatus(404);
    }

    @Test
    void quemNaoAceitaJsonNaoCompra() {
        assertThat(http.post().uri("/reservas").contentType(MediaType.APPLICATION_JSON).accept(MediaType.TEXT_HTML)
                .content(corpo(UUID.randomUUID(), assentos.subList(0, 1), "Ana"))).hasStatus(406);
        assertThat(gravadas()).isZero();
    }

    @Test
    void corpoAcimaDe16KbERecusado() {
        assertThat(comprar(corpo(UUID.randomUUID(), assentos.subList(0, 1), "a".repeat(16 * 1024)))).hasStatus(413);
    }

    @Test
    void ingressoNaoFicaGuardadoNoNavegador() {
        assertThat(http.get().uri("/reservas/" + UUID.randomUUID())).hasStatus(404)
                .hasHeader("Cache-Control", "no-store");
    }

    private MockMvcTester.MockMvcRequestBuilder comprar(String corpo) {
        return http.post().uri("/reservas").contentType(MediaType.APPLICATION_JSON).content(corpo);
    }

    private String corpo(UUID codigo, List<Long> lugares, String nome) {
        return """
                {"codigo": "%s", "sessaoId": %d, "assentoIds": %s, "nomeCliente": "%s"}
                """.formatted(codigo, sessao, lugares, nome);
    }

    private long gravadas() {
        return dados.contar("select count(*) from reserva where sessao_id = ?", sessao);
    }
}
