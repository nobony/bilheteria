package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** Pagamentos e cancelamentos no mesmo instante, com pedidos HTTP de verdade. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
class CancelamentoConcorrenteTest {

    private static final int RODADAS = 20;
    private static final int PEDIDOS = 10;

    @Autowired
    DadosDeTeste dados;

    @Value("${local.server.port}")
    int porta;

    Navegador ana;
    Navegador bruno;
    long sala;
    List<Long> lugares;
    long sessao;

    @BeforeEach
    void preparar() {
        ana = Navegador.conectado(porta);
        bruno = Navegador.conectado(porta);
        sala = dados.novaSala();
        lugares = dados.novosAssentos(sala, RODADAS);
        sessao = dados.novaSessao(sala, "1 day");
        dados.alterar("update sessao set preco_centavos = 2800 where id = ?", sessao);
    }

    @Test
    void oMesmoCodigoPagoVariasVezesAoMesmoTempoViraUmaVendaEUmPagamento() throws Exception {
        UUID codigo = UUID.randomUUID();

        var respostas = juntos(Collections.nCopies(PEDIDOS, () -> comprar(ana, codigo, lugares.getFirst())));

        assertThat(respostas).containsOnly(201);
        assertThat(dados.contar("select count(*) from reserva where codigo = ?", codigo)).isEqualTo(1);
        assertThat(dados.contar("select count(*) from pagamento where codigo = ?", codigo)).isEqualTo(1);
    }

    @Test
    void cancelarEmParaleloEstornaUmaVez() throws Exception {
        UUID codigo = UUID.randomUUID();
        assertThat(comprar(ana, codigo, lugares.getFirst())).isEqualTo(201);

        // Um segundo estorno seria recusado pelo gatilho, e a resposta não seria 204.
        var respostas = juntos(Collections.nCopies(PEDIDOS, () -> cancelar(ana, codigo)));

        assertThat(respostas).containsOnly(204);
        conferirInvariantes();
    }

    @Test
    void cancelamentosAoMesmoTempoNaoPassamDoLimiteDoDia() throws Exception {
        List<UUID> compradas = new ArrayList<>();
        for (long lugar : lugares.subList(0, 15)) {
            UUID codigo = UUID.randomUUID();
            assertThat(comprar(ana, codigo, lugar)).isEqualTo(201);
            compradas.add(codigo);
        }
        // Nove, um de cada vez. A disputa é pela última vaga.
        for (UUID codigo : compradas.subList(0, 9)) {
            assertThat(cancelar(ana, codigo)).isEqualTo(204);
        }
        List<Callable<Integer>> pedidos = new ArrayList<>();
        compradas.subList(9, 15).forEach(codigo -> pedidos.add(() -> cancelar(ana, codigo)));

        // Com o estorno parado, todos os pedidos chegam a esperar ao mesmo tempo: a disputa não depende da sorte.
        var respostas = comPagamentosParados(pedidos);

        assertThat(respostas).containsOnly(204, 429).filteredOn(r -> r == 204).hasSize(1);
        assertThat(dados.contar("select count(*) from reserva where sessao_id = ? and cancelada_em is not null", sessao))
                .isEqualTo(10);
        conferirInvariantes();
    }

    @Test
    void cancelarDisputandoComQuemQuerOLugarNuncaDeixaDuasReservasValidas() throws Exception {
        for (int i = 0; i < RODADAS; i++) {
            long lugar = lugares.get(i);
            // Os papéis se invertem na metade: cada conta cancela só 10 compras por dia.
            Navegador dono = i < RODADAS / 2 ? ana : bruno;
            Navegador rival = dono == ana ? bruno : ana;
            UUID codigo = UUID.randomUUID();
            assertThat(comprar(dono, codigo, lugar)).isEqualTo(201);

            var respostas = juntos(List.of(
                    () -> cancelar(dono, codigo),
                    () -> comprar(rival, UUID.randomUUID(), lugar)));

            assertThat(respostas.getFirst()).isEqualTo(204);
            assertThat(respostas.getLast()).isIn(201, 409);
            assertThat(dados.contar("""
                    select count(*) from reserva where sessao_id = ? and assento_id = ? and cancelada_em is null""",
                    sessao, lugar)).isEqualTo(respostas.getLast() == 201 ? 1 : 0);
        }
        conferirInvariantes();
    }

    @Test
    void administradorDevolvendoASessaoEnquantoOutrosCompramECancelam() throws Exception {
        var chefe = Navegador.conectado(porta);
        dados.alterar("update usuario set papel = 'administrador' where email = ?", chefe.email);
        List<UUID> jaComprados = new ArrayList<>();
        for (long lugar : lugares.subList(0, PEDIDOS)) {
            UUID codigo = UUID.randomUUID();
            assertThat(comprar(ana, codigo, lugar)).isEqualTo(201);
            jaComprados.add(codigo);
        }
        List<Callable<Integer>> pedidos = new ArrayList<>();
        jaComprados.forEach(codigo -> pedidos.add(() -> cancelar(ana, codigo)));
        lugares.subList(PEDIDOS, RODADAS).forEach(lugar -> pedidos.add(() -> comprar(bruno, UUID.randomUUID(), lugar)));
        pedidos.add(() -> chefe.enviar("/admin/sessoes/" + sessao + "/cancelar?devolver=true", "").statusCode());

        var respostas = juntos(pedidos);

        assertThat(respostas.getLast()).isEqualTo(204);
        assertThat(respostas.subList(0, PEDIDOS)).containsOnly(204);
        // 201 para quem chegou antes (e foi devolvido), 404 para quem chegou depois. Nada de 500 ou 503.
        assertThat(respostas.subList(PEDIDOS, RODADAS)).isSubsetOf(201, 404);
        assertThat(dados.contar("select count(*) from reserva where sessao_id = ? and cancelada_em is null", sessao))
                .isZero();
        conferirInvariantes();
    }

    /** Segura a tabela pagamento até todos os pedidos estarem esperando no banco, e só então a solta. */
    private List<Integer> comPagamentosParados(List<Callable<Integer>> pedidos) throws Exception {
        try (var threads = Executors.newSingleThreadExecutor()) {
            Future<List<Integer>> respostas;
            var trava = dados.travarPagamentos();
            try (trava) {
                respostas = threads.submit(() -> juntos(pedidos));
                long limite = System.nanoTime() + 10_000_000_000L;
                while (dados.contar("select count(*) from pg_stat_activity where datname = current_database() "
                        + "and wait_event_type = 'Lock'") < pedidos.size()) {
                    assertThat(System.nanoTime()).as("os pedidos deveriam estar esperando").isLessThan(limite);
                    Thread.sleep(20);
                }
            }
            return respostas.get();
        }
    }

    /** Toda compra tem um pagamento com a soma dos lugares, estornado se e somente se a compra está cancelada. */
    private void conferirInvariantes() {
        assertThat(dados.contar("""
                select count(*) from (
                    select codigo, sum(preco_centavos) as total, bool_and(cancelada_em is not null) as cancelada,
                           bool_or(cancelada_em is not null) as alguma
                    from reserva where sessao_id = ? group by codigo) as c
                left join pagamento p using (codigo)
                where p.valor_centavos is distinct from c.total
                   or c.cancelada <> c.alguma
                   or c.cancelada <> (p.estornado_em is not null)""", sessao)).isZero();
    }

    private int comprar(Navegador quem, UUID codigo, long lugar) {
        return quem.enviar("/reservas", """
                {"codigo": "%s", "sessaoId": %d, "assentoIds": [%d], "nomeCliente": "Ana"}"""
                .formatted(codigo, sessao, lugar)).statusCode();
    }

    private static int cancelar(Navegador quem, UUID codigo) {
        return quem.enviar("/reservas/" + codigo + "/cancelamento", "").statusCode();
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
