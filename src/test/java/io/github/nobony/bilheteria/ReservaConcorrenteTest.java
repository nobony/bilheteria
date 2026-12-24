package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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

    @Test
    void pedidosSimultaneosGeramUmaUnicaReserva() throws Exception {
        long evento = inserir("insert into evento (nome) values (?) returning id", "Show");
        long sala = inserir("insert into sala (nome) values (?) returning id", "Sala " + UUID.randomUUID());
        long assento = inserir("insert into assento (sala_id, nome) values (?, ?) returning id", sala, "A10");
        long sessao = inserir(
                "insert into sessao (evento_id, sala_id, horario) values (?, ?, now()) returning id", evento, sala);

        // As threads esperam na largada e são soltas juntas.
        CountDownLatch largada = new CountDownLatch(1);
        List<Integer> respostas = new ArrayList<>();

        try (var http = HttpClient.newHttpClient();
                var threads = Executors.newFixedThreadPool(PEDIDOS)) {
            List<Future<Integer>> pedidos = new ArrayList<>();
            for (int i = 0; i < PEDIDOS; i++) {
                HttpRequest pedido = pedidoDeReserva(sessao, assento, "Cliente " + i);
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

        assertThat(respostas).filteredOn(status -> status == 201).hasSize(1);
        assertThat(respostas).filteredOn(status -> status == 409).hasSize(PEDIDOS - 1);

        long gravadas = jdbc.sql("select count(*) from reserva where sessao_id = ? and assento_id = ?")
                .params(sessao, assento)
                .query(Long.class)
                .single();
        assertThat(gravadas).isEqualTo(1);
    }

    private HttpRequest pedidoDeReserva(long sessao, long assento, String cliente) {
        String corpo = """
                {"sessaoId": %d, "assentoId": %d, "nomeCliente": "%s"}
                """.formatted(sessao, assento, cliente);
        return HttpRequest.newBuilder(URI.create("http://localhost:" + porta + "/reservas"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(corpo))
                .build();
    }

    private long inserir(String sql, Object... valores) {
        return jdbc.sql(sql).params(valores).query(Long.class).single();
    }
}
