package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
class ReservaConcorrenteTest {

    private static final int PEDIDOS = 50;
    private static final int PESSOAS = 5;

    @Autowired
    DadosDeTeste dados;

    @Value("${local.server.port}")
    int porta;

    List<Navegador> pessoas;
    List<Long> assentos;
    long sessao;

    @BeforeEach
    void preparar() {
        pessoas = Stream.generate(() -> Navegador.conectado(porta)).limit(PESSOAS).toList();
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

        pessoas = pessoas.subList(0, 1);
        assertThat(enviarJuntos(corpos)).containsOnly(201);
        assertThat(lugaresVendidos()).isEqualTo(1);
    }

    @Test
    void mesmoCodigoDePessoasDiferentesFicaComUmaSo() throws Exception {
        UUID codigo = UUID.randomUUID();
        List<String> corpos = assentos.subList(0, PESSOAS).stream()
                .map(assento -> corpo(codigo, List.of(assento))).toList();

        List<Integer> respostas = enviarJuntos(corpos);

        assertThat(respostas).containsOnly(201, 409).containsOnlyOnce(201);
        assertThat(lugaresVendidos()).isEqualTo(1);
    }

    /** As threads esperam na largada e são soltas juntas. Os pedidos são divididos entre as pessoas. */
    private List<Integer> enviarJuntos(List<String> corpos) throws Exception {
        CountDownLatch largada = new CountDownLatch(1);
        List<Integer> respostas = new ArrayList<>();
        try (var threads = Executors.newFixedThreadPool(corpos.size())) {
            List<Future<Integer>> pedidos = new ArrayList<>();
            for (int i = 0; i < corpos.size(); i++) {
                Navegador pessoa = pessoas.get(i % pessoas.size());
                String corpo = corpos.get(i);
                pedidos.add(threads.submit(() -> {
                    largada.await();
                    return pessoa.enviar("/reservas", corpo).statusCode();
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
