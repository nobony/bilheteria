package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ReservaConcorrenteTest {

    private static final int PEDIDOS = 50;

    @Autowired
    JdbcClient jdbc;

    @Value("${local.server.port}")
    int porta;

    DadosDeTeste dados;
    List<Long> assentos;
    long sessao;

    @BeforeEach
    void preparar() {
        dados = new DadosDeTeste(jdbc);
        long sala = dados.novaSala();
        assentos = dados.novosAssentos(sala, 8);
        sessao = dados.novaSessao(sala, "1 day");
    }

    @Test
    void pedidosSimultaneosGeramUmaUnicaReserva() throws Exception {
        List<String> corpos = new ArrayList<>();
        for (int i = 0; i < PEDIDOS; i++) {
            corpos.add(corpo(UUID.randomUUID(), assentos.subList(0, 1)));
        }

        List<Integer> respostas = enviarJuntos(corpos);

        assertThat(respostas).filteredOn(status -> status == 201).hasSize(1);
        assertThat(respostas).filteredOn(status -> status == 409).hasSize(PEDIDOS - 1);
        assertThat(lugaresVendidos()).isEqualTo(1);
    }

    @Test
    void comprasComLugaresEmComumSaoInteirasOuRecusadas() throws Exception {
        // Cada pedido quer 3 dos 8 lugares, sorteados e fora de ordem.
        List<String> corpos = new ArrayList<>();
        for (int i = 0; i < PEDIDOS; i++) {
            List<Long> sorteados = new ArrayList<>(assentos);
            Collections.shuffle(sorteados);
            corpos.add(corpo(UUID.randomUUID(), sorteados.subList(0, 3)));
        }

        List<Integer> respostas = enviarJuntos(corpos);

        assertThat(respostas).containsOnly(201, 409);
        long aceitas = respostas.stream().filter(status -> status == 201).count();
        assertThat(lugaresVendidos()).isEqualTo(aceitas * 3);
        assertThat(dados.contar("select count(distinct assento_id) from reserva where sessao_id = ?", sessao))
                .isEqualTo(aceitas * 3);
        assertThat(dados.contar("select count(distinct codigo) from reserva where sessao_id = ?", sessao))
                .isEqualTo(aceitas);
    }

    @Test
    void mesmoCodigoEnviadoJuntoViraUmaCompraSo() throws Exception {
        UUID codigo = UUID.randomUUID();
        // Lugares diferentes: a restrição única não ajudaria, quem segura é a fila por código.
        List<String> corpos = assentos.stream().map(assento -> corpo(codigo, List.of(assento))).toList();

        assertThat(enviarJuntos(corpos)).containsOnly(201);
        assertThat(lugaresVendidos()).isEqualTo(1);
    }

    /** As threads esperam na largada e são soltas juntas. */
    private List<Integer> enviarJuntos(List<String> corpos) throws Exception {
        CountDownLatch largada = new CountDownLatch(1);
        List<Integer> respostas = new ArrayList<>();
        try (var http = HttpClient.newHttpClient();
                var threads = Executors.newFixedThreadPool(corpos.size())) {
            List<Future<Integer>> pedidos = new ArrayList<>();
            for (String corpo : corpos) {
                HttpRequest pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + porta + "/reservas"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(corpo))
                        .build();
                pedidos.add(threads.submit(() -> {
                    largada.await();
                    return http.send(pedido, HttpResponse.BodyHandlers.discarding()).statusCode();
                }));
            }
            largada.countDown();
            for (Future<Integer> pedido : pedidos) {
                respostas.add(pedido.get());
            }
        }
        return respostas;
    }

    private String corpo(UUID codigo, List<Long> lugares) {
        return """
                {"codigo": "%s", "sessaoId": %d, "assentoIds": %s, "nomeCliente": "Ana"}
                """.formatted(codigo, sessao, lugares);
    }

    private long lugaresVendidos() {
        return dados.contar("select count(*) from reserva where sessao_id = ?", sessao);
    }
}
