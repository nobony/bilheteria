package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** Dois administradores, ou um administrador e um cliente, agindo no mesmo instante. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
class AdministracaoConcorrenteTest {

    private static final int RODADAS = 20;

    @Autowired
    DadosDeTeste dados;

    @Value("${local.server.port}")
    int porta;

    Navegador chefe;
    Navegador ana;
    long sala;
    List<Long> lugares;

    @BeforeEach
    void preparar() {
        chefe = Navegador.conectado(porta);
        dados.alterar("update usuario set papel = 'administrador' where email = ?", chefe.email);
        ana = Navegador.conectado(porta);
        sala = dados.novaSala();
        lugares = dados.novosAssentos(sala, RODADAS);
    }

    @Test
    void sessoesSobrepostasCriadasJuntasFicamComUmaSo() throws Exception {
        long evento = dados.contar("select evento_id from sessao where id = ?", dados.novaSessao(dados.novaSala(), "1 day"));
        // Doze sessões de 90 minutos, uma a cada minuto: todas se sobrepõem.
        List<Callable<Integer>> pedidos = IntStream.range(0, 12).<Callable<Integer>>mapToObj(minuto -> () ->
                chefe.enviar("/admin/sessoes", AdministracaoTest.sessao(evento, sala,
                        LocalDate.now().plusDays(7) + "T20:%02d".formatted(minuto), 2800)).statusCode()).toList();

        assertThat(juntos(pedidos)).containsOnly(201, 409).containsOnlyOnce(201);
        assertThat(dados.contar("select count(*) from sessao where sala_id = ?", sala)).isEqualTo(1);
    }

    /** Ou a venda acontece e a sessão não é cancelada, ou o contrário. Nunca as duas coisas. */
    @Test
    void venderECancelarJuntosNuncaAcontecemOsDois() throws Exception {
        for (int i = 0; i < RODADAS; i++) {
            long sessao = dados.novaSessao(sala, (i + 1) + " days");
            long lugar = lugares.get(i);

            List<Integer> respostas = juntos(List.of(
                    () -> ana.enviar("/reservas", compra(sessao, lugar)).statusCode(),
                    () -> chefe.enviar("/admin/sessoes/" + sessao + "/cancelar", "").statusCode()));

            assertThat(respostas).isIn(List.of(201, 409), List.of(404, 204));
            assertThat(dados.contar("select count(*) from reserva where sessao_id = ?", sessao))
                    .isEqualTo(respostas.getFirst() == 201 ? 1 : 0);
        }
    }

    /** Depois que a resposta de "tirar de cartaz" chega, ninguém mais compra, e o que foi vendido antes continua valendo. */
    @Test
    void venderETirarDeCartazJuntos() throws Exception {
        long sessao = dados.novaSessao(sala, "1 day");
        long evento = dados.contar("select evento_id from sessao where id = ?", sessao);
        List<Callable<Integer>> pedidos = new ArrayList<>();
        for (long lugar : lugares) {
            pedidos.add(() -> ana.enviar("/reservas", compra(sessao, lugar)).statusCode());
        }
        pedidos.add(() -> chefe.mudar("/admin/eventos/" + evento + "/publicado",
                "{\"versao\": 1, \"publicado\": false}").statusCode());

        List<Integer> respostas = juntos(pedidos);

        assertThat(respostas.getLast()).isEqualTo(204);
        List<Integer> compras = respostas.subList(0, RODADAS);
        assertThat(compras).containsAnyOf(201, 404).doesNotContain(409, 500, 503);
        long vendidas = compras.stream().filter(status -> status == 201).count();
        assertThat(dados.contar("select count(*) from reserva where sessao_id = ?", sessao)).isEqualTo(vendidas);
        assertThat(ana.abrir("/reservas").body().split("\"codigo\"")).hasSize((int) vendidas + 1);
        assertThat(ana.enviar("/reservas", compra(sessao, lugares.getFirst())).statusCode()).isEqualTo(404);
    }

    private static String compra(long sessao, long lugar) {
        return """
                {"codigo": "%s", "sessaoId": %d, "assentoIds": [%d], "nomeCliente": "Ana"}"""
                .formatted(UUID.randomUUID(), sessao, lugar);
    }

    /** Todos esperam na barreira e são soltos juntos. As respostas voltam na ordem dos pedidos. */
    private static List<Integer> juntos(List<Callable<Integer>> pedidos) throws Exception {
        var largada = new CyclicBarrier(pedidos.size());
        List<Integer> respostas = new ArrayList<>();
        try (var threads = Executors.newFixedThreadPool(pedidos.size())) {
            List<Future<Integer>> emAndamento = pedidos.stream().map(pedido -> threads.submit(() -> {
                largada.await();
                return pedido.call();
            })).toList();
            for (var pedido : emAndamento) {
                respostas.add(pedido.get());
            }
        }
        return respostas;
    }
}
