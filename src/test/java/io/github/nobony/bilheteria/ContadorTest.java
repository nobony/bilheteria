package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Collections;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

/** O contador do limite, com um relógio que o teste adianta. */
class ContadorTest {

    private final AtomicLong nanos = new AtomicLong(Long.MAX_VALUE - 1); // nanoTime pode "dar a volta"

    private Contador contador(int maximo, int teto) {
        return new Contador(new Limites.Regra(maximo, Duration.ofMinutes(1)), teto, nanos::get);
    }

    private void passam(Duration tempo) {
        nanos.addAndGet(tempo.toNanos());
    }

    @Test
    void passamExatamenteNEntrePedidosSimultaneos() throws Exception {
        int linhas = 8;
        int pedidosPorLinha = 2_000;
        int maximo = linhas * pedidosPorLinha / 2;
        try (var executor = Executors.newFixedThreadPool(linhas)) {
            // Uma corrida não acontece em toda tentativa: várias rodadas, com as linhas largando juntas.
            for (int rodada = 0; rodada < 200; rodada++) {
                var contador = contador(maximo, 10);
                var largada = new CyclicBarrier(linhas);
                Callable<Integer> pedidos = () -> {
                    largada.await();
                    int passaram = 0;
                    for (int i = 0; i < pedidosPorLinha; i++) {
                        passaram += contador.contar("a") == 0 ? 1 : 0;
                    }
                    return passaram;
                };
                var passaram = 0;
                for (var resposta : executor.invokeAll(Collections.nCopies(linhas, pedidos))) {
                    passaram += resposta.get();
                }
                assertThat(passaram).isEqualTo(maximo);
            }
        }
    }

    @Test
    void aJanelaViraEAEsperaDiminui() {
        var contador = contador(2, 10);
        assertThat(contador.contar("a")).isZero();
        assertThat(contador.contar("a")).isZero();
        assertThat(contador.contar("a")).isEqualTo(60);
        assertThat(contador.contar("b")).as("outra chave não é afetada").isZero();

        passam(Duration.ofMillis(59_500));
        assertThat(contador.contar("a")).as("arredonda para cima").isEqualTo(1);

        passam(Duration.ofMillis(500));
        assertThat(contador.contar("a")).isZero();
        assertThat(contador.contar("a")).isZero();
        assertThat(contador.contar("a")).isEqualTo(60);
    }

    @Test
    void asChavesTemTetoEAsVencidasSaem() {
        var contador = contador(1, 3);
        for (int i = 0; i < 100; i++) {
            assertThat(contador.contar("chave " + i)).as("quem é novo não fica de fora").isZero();
        }
        assertThat(contador.chaves()).isEqualTo(3);
        assertThat(contador.contar("chave 99")).as("as mais novas continuam contadas").isPositive();

        passam(Duration.ofMinutes(1));
        contador.contar("outra");
        assertThat(contador.chaves()).isEqualTo(1);
    }

    @Test
    void oEmailViraAChaveComoOLoginOLe() {
        assertThat(LimiteDePedidos.chaveDoEmail("  Ana@Exemplo.COM \t")).isEqualTo("ana@exemplo.com");
        assertThat(LimiteDePedidos.chaveDoEmail(null)).isEmpty();
        assertThat(LimiteDePedidos.chaveDoEmail("a".repeat(5_000))).hasSize(100);
    }
}
