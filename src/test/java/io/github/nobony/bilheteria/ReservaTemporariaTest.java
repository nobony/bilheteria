package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

/** As regras dos lugares guardados (decisão 14). Para um prazo vencer sem esperar, o dono do banco o envelhece. */
@SpringBootTest
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
class ReservaTemporariaTest {

    private static final int PESSOAS = 20;

    @Autowired
    DadosDeTeste dados;

    @Autowired
    ReservaTemporariaService temporarias;

    @Autowired
    ReservaService compras;

    @Autowired
    ReservaRepository reservas;

    @Autowired
    CatalogoRepository catalogo;

    long ana;
    long bruno;
    long sala;
    long sessao;
    List<Long> assentos;

    @BeforeEach
    void preparar() {
        ana = dados.novoUsuario().id();
        bruno = dados.novoUsuario().id();
        sala = dados.novaSala();
        assentos = dados.novosAssentos(sala, 8);
        sessao = dados.novaSessao(sala, "1 day");
    }

    @Test
    void guardaPorDezMinutosESoADonaVeOLugarLivre() {
        var guardada = temporarias.guardar(ana, sessao, lugares(0, 1));

        assertThat(guardada.sessaoId()).isEqualTo(sessao);
        assertThat(guardada.assentoIds()).containsExactly(assentos.get(0), assentos.get(1));
        assertThat(guardada.segundos()).isEqualTo(600);
        assertThat(ocupados(ana)).isZero();
        assertThat(ocupados(bruno)).isEqualTo(2);
        assertThat(ocupados(null)).isEqualTo(2);
        assertThat(livresNoCatalogo()).isEqualTo(6);
    }

    @Test
    void lugarDeOutraPessoaNaoEGuardadoEOQueEuTinhaContinua() {
        temporarias.guardar(ana, sessao, lugares(0));
        temporarias.guardar(bruno, sessao, lugares(1, 2));

        // O primeiro lugar do pedido está livre: ele não pode ficar guardado sozinho.
        assertThatThrownBy(() -> temporarias.guardar(bruno, sessao, lugares(3, 0)))
                .isInstanceOf(DuplicateKeyException.class);

        assertThat(temporarias.buscar(bruno).orElseThrow().assentoIds()).isEqualTo(List.copyOf(lugares(1, 2)));
        assertThat(guardados()).isEqualTo(3);
    }

    @Test
    void lugarVendidoNaoEGuardado() {
        compras.reservar(UUID.randomUUID(), ana, sessao, lugares(0), "Ana", null, false);

        assertThatThrownBy(() -> temporarias.guardar(bruno, sessao, lugares(1, 0)))
                .isInstanceOf(DuplicateKeyException.class);

        assertThat(guardados()).isZero();
    }

    @Test
    void cadaPessoaTemUmaReservaTemporariaSo() {
        long outraSessao = dados.novaSessao(sala, "2 days");
        temporarias.guardar(ana, sessao, lugares(0, 1));
        temporarias.guardar(ana, sessao, lugares(1, 2));
        assertThat(temporarias.buscar(ana).orElseThrow().assentoIds()).isEqualTo(List.copyOf(lugares(1, 2)));
        assertThat(guardados()).isEqualTo(2);

        temporarias.guardar(ana, outraSessao, lugares(5));

        assertThat(temporarias.buscar(ana).orElseThrow().sessaoId()).isEqualTo(outraSessao);
        assertThat(guardados()).isZero();
    }

    @Test
    void trocarDeLugarNaoGanhaTempoMasTrocarDeSessaoSim() {
        long outraSessao = dados.novaSessao(sala, "2 days");
        temporarias.guardar(ana, sessao, lugares(0));
        dados.alterar("update reserva_temporaria set expira_em = now() + interval '100 seconds' where usuario_id = ?", ana);

        assertThat(temporarias.guardar(ana, sessao, lugares(1)).segundos()).isBetween(1, 100);
        assertThat(temporarias.guardar(ana, sessao, lugares(1, 2)).segundos()).isBetween(1, 100);
        assertThat(temporarias.guardar(ana, outraSessao, lugares(1)).segundos()).isEqualTo(600);
    }

    @Test
    void vencidoVoltaAFicarLivreEPodeSerTomado() {
        temporarias.guardar(ana, sessao, lugares(0, 1));
        envelhecer(ana);

        assertThat(temporarias.buscar(ana)).isEmpty();
        assertThat(ocupados(null)).isZero();
        assertThat(livresNoCatalogo()).isEqualTo(8);
        assertThat(temporarias.guardar(bruno, sessao, lugares(0)).segundos()).isEqualTo(600);
        // Quem deixou vencer começa um prazo novo.
        assertThat(temporarias.guardar(ana, sessao, lugares(1)).segundos()).isEqualTo(600);
    }

    @Test
    void soltarLiberaOsLugares() {
        temporarias.guardar(ana, sessao, lugares(0, 1));
        temporarias.guardar(bruno, sessao, lugares(2));

        temporarias.soltar(ana);
        temporarias.soltar(ana);

        assertThat(temporarias.buscar(ana)).isEmpty();
        assertThat(ocupados(null)).isEqualTo(1);
    }

    @Test
    void soGuardaEmSessaoAVenda() {
        long passada = dados.novaSessao(sala, "-1 day");
        long cancelada = dados.novaSessao(sala, "2 days");
        dados.alterar("update sessao set cancelada = true where id = ?", cancelada);
        long rascunho = dados.novaSessao(sala, "3 days");
        dados.alterar("update evento set publicado = false where id = (select evento_id from sessao where id = ?)", rascunho);
        long deOutraSala = dados.novosAssentos(dados.novaSala(), 1).getFirst();

        for (long fechada : List.of(passada, cancelada, rascunho)) {
            assertThatThrownBy(() -> temporarias.guardar(ana, fechada, lugares(0)))
                    .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
        }
        assertThatThrownBy(() -> temporarias.guardar(ana, sessao, Set.of(assentos.getFirst(), deOutraSala)))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
        assertThat(dados.contar("select count(*) from reserva_temporaria where usuario_id = ?", ana)).isZero();
    }

    @Test
    void comprarOQueGuardeiApagaAGuarda() {
        temporarias.guardar(ana, sessao, lugares(0, 1));

        compras.reservar(UUID.randomUUID(), ana, sessao, lugares(0, 1), "Ana", null, false);

        assertThat(temporarias.buscar(ana)).isEmpty();
        assertThat(guardados()).isZero();
        assertThat(vendidos()).isEqualTo(2);
        assertThat(livresNoCatalogo()).isEqualTo(6);
    }

    @Test
    void naoSeCompraOQueOutraPessoaGuardou() {
        temporarias.guardar(ana, sessao, lugares(0));

        assertThatThrownBy(() -> compras.reservar(UUID.randomUUID(), bruno, sessao, lugares(1, 0), "Bruno", null, false))
                .isInstanceOf(DuplicateKeyException.class);

        assertThat(vendidos()).isZero();
        assertThat(guardados()).isEqualTo(1);
    }

    @Test
    void comPrazoVencidoELugarLivreACompraAindaPassa() {
        temporarias.guardar(ana, sessao, lugares(0));
        envelhecer(ana);

        compras.reservar(UUID.randomUUID(), ana, sessao, lugares(0), "Ana", null, false);

        assertThat(vendidos()).isEqualTo(1);
    }

    /** O preço não é congelado. A compra recusada desfaz tudo, e o que estava guardado continua. */
    @Test
    void compraRecusadaPeloPrecoMantemAGuarda() {
        temporarias.guardar(ana, sessao, lugares(0));
        dados.alterar("update sessao set preco_centavos = 4000 where id = ?", sessao);

        assertThatThrownBy(() -> compras.reservar(UUID.randomUUID(), ana, sessao, lugares(1), "Ana", 2800, false))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("412");

        assertThat(temporarias.buscar(ana).orElseThrow().assentoIds()).containsExactly(assentos.getFirst());
        assertThat(guardados()).isEqualTo(1);
    }

    @Test
    void repetirACompraNaoMexeNoQueFoiGuardadoDepois() {
        UUID codigo = UUID.randomUUID();
        compras.reservar(codigo, ana, sessao, lugares(0), "Ana", null, false);
        temporarias.guardar(ana, sessao, lugares(1));

        compras.reservar(codigo, ana, sessao, lugares(0), "Ana", null, false);

        assertThat(temporarias.buscar(ana).orElseThrow().assentoIds()).containsExactly(assentos.get(1));
        assertThat(vendidos()).isEqualTo(1);
    }

    @Test
    void muitasPessoasNoMesmoLugarSoUmaConsegue() throws Exception {
        var pessoas = pessoas(PESSOAS);

        List<Boolean> conseguiram = juntos(pessoas.stream()
                .map(pessoa -> tentativa(() -> temporarias.guardar(pessoa, sessao, lugares(0)))).toList());

        assertThat(conseguiram).containsOnlyOnce(true);
        assertThat(guardados()).isEqualTo(1);
    }

    @Test
    void lugarVencidoDisputadoFicaComUmaSo() throws Exception {
        temporarias.guardar(ana, sessao, lugares(0, 1));
        envelhecer(ana);
        var pessoas = pessoas(PESSOAS);

        List<Boolean> conseguiram = juntos(pessoas.stream()
                .map(pessoa -> tentativa(() -> temporarias.guardar(pessoa, sessao, lugares(1, 0)))).toList());

        assertThat(conseguiram).containsOnlyOnce(true);
        assertThat(guardados()).isEqualTo(2);
    }

    /** Qualquer erro que não seja "lugar ocupado", como um deadlock, faz o teste falhar. */
    @Test
    void conjuntosSobrepostosEmOrdensDiferentesNaoTravam() throws Exception {
        for (int rodada = 0; rodada < 10; rodada++) {
            var pessoas = pessoas(PESSOAS);
            List<Callable<Boolean>> pedidos = new ArrayList<>();
            for (int i = 0; i < pessoas.size(); i++) {
                long pessoa = pessoas.get(i);
                var escolha = new LinkedHashSet<Long>();
                for (int j = 0; j < 3; j++) {
                    escolha.add(assentos.get(Math.floorMod(i + (i % 2 == 0 ? j : -j), assentos.size())));
                }
                pedidos.add(tentativa(() -> temporarias.guardar(pessoa, sessao, escolha)));
            }

            long aceitas = juntos(pedidos).stream().filter(c -> c).count();

            assertThat(guardados()).isEqualTo(aceitas * 3);
            pessoas.forEach(temporarias::soltar);
        }
    }

    /** Uma pessoa troca de lugar enquanto outras pedem o antigo e o novo de uma vez. */
    @Test
    void quemTrocaDeLugarNaoTravaComQuemPedeOsDois() throws Exception {
        for (int rodada = 0; rodada < 100; rodada++) {
            temporarias.soltar(bruno);
            temporarias.guardar(ana, sessao, lugares(0));

            juntos(List.of(
                    tentativa(() -> temporarias.guardar(ana, sessao, lugares(1))),
                    tentativa(() -> temporarias.guardar(bruno, sessao, lugares(0, 1)))));

            temporarias.soltar(ana);
        }
    }

    /**
     * Duas pessoas pedem o lugar uma da outra ao mesmo tempo, e nenhuma consegue. Se a API soltasse o antigo antes de
     * ter o novo, cada uma esperaria o que a outra está soltando: deadlock.
     */
    @Test
    void duasPessoasTrocandoDeLugarEntreSiNaoTravam() throws Exception {
        temporarias.guardar(ana, sessao, lugares(0));
        temporarias.guardar(bruno, sessao, lugares(1));

        for (int rodada = 0; rodada < 100; rodada++) {
            assertThat(juntos(List.of(
                    tentativa(() -> temporarias.guardar(ana, sessao, lugares(1))),
                    tentativa(() -> temporarias.guardar(bruno, sessao, lugares(0)))))).containsOnly(false);
        }

        assertThat(temporarias.buscar(ana).orElseThrow().assentoIds()).containsExactly(assentos.get(0));
        assertThat(temporarias.buscar(bruno).orElseThrow().assentoIds()).containsExactly(assentos.get(1));
    }

    @Test
    void pedidosSimultaneosDaMesmaPessoaDeixamUmaReservaTemporariaSo() throws Exception {
        long outraSessao = dados.novaSessao(sala, "2 days");
        for (int rodada = 0; rodada < 5; rodada++) {
            List<Callable<Boolean>> pedidos = IntStream.range(0, 16)
                    .mapToObj(i -> tentativa(() -> temporarias.guardar(ana, i % 2 == 0 ? sessao : outraSessao,
                            lugares(i % 8, (i + 1) % 8))))
                    .toList();

            assertThat(juntos(pedidos)).containsOnly(true);

            assertThat(dados.contar("select count(*) from reserva_temporaria where usuario_id = ?", ana)).isEqualTo(2);
            assertThat(dados.contar("select count(distinct sessao_id) from reserva_temporaria where usuario_id = ?", ana))
                    .isEqualTo(1);
        }
    }

    @Test
    void compraDisputandoComQuemGuardaNuncaVendeDuasVezesNemGuardaOVendido() throws Exception {
        for (int rodada = 0; rodada < 10; rodada++) {
            long sessaoNova = dados.novaSessao(sala, (10 + rodada) + " days");
            var pessoas = pessoas(12);
            List<Callable<Boolean>> pedidos = new ArrayList<>();
            for (int i = 0; i < pessoas.size(); i++) {
                long pessoa = pessoas.get(i);
                pedidos.add(i % 2 == 0
                        ? tentativa(() -> compras.reservar(UUID.randomUUID(), pessoa, sessaoNova, lugares(0, 1), "Ana", null, false))
                        : tentativa(() -> temporarias.guardar(pessoa, sessaoNova, lugares(1, 0))));
            }

            assertThat(juntos(pedidos)).containsOnlyOnce(true);
            assertThat(dados.contar("""
                    select count(*) from reserva_temporaria t join reserva r using (sessao_id, assento_id)
                    where t.sessao_id = ?""", sessaoNova)).isZero();
        }
    }

    private Set<Long> lugares(int... posicoes) {
        var escolha = new LinkedHashSet<Long>();
        for (int posicao : IntStream.of(posicoes).sorted().toArray()) {
            escolha.add(assentos.get(posicao));
        }
        return escolha;
    }

    private List<Long> pessoas(int quantas) {
        return IntStream.range(0, quantas).mapToObj(i -> dados.novoUsuario().id()).toList();
    }

    /** true se conseguiu, false se o lugar era de outra pessoa. */
    private static Callable<Boolean> tentativa(Runnable pedido) {
        return () -> {
            try {
                pedido.run();
                return true;
            } catch (DuplicateKeyException e) {
                return false;
            }
        };
    }

    /** As threads esperam na largada e são soltas juntas. */
    private static List<Boolean> juntos(List<Callable<Boolean>> pedidos) throws Exception {
        var largada = new CountDownLatch(1);
        var respostas = new ArrayList<Boolean>();
        try (var threads = Executors.newFixedThreadPool(pedidos.size())) {
            List<Future<Boolean>> futuros = pedidos.stream()
                    .map(pedido -> threads.submit(() -> {
                        largada.await();
                        return pedido.call();
                    }))
                    .toList();
            largada.countDown();
            for (var futuro : futuros) {
                respostas.add(futuro.get());
            }
        }
        return respostas;
    }

    private void envelhecer(long usuario) {
        dados.alterar("update reserva_temporaria set expira_em = now() - interval '1 second' where usuario_id = ?", usuario);
    }

    private long ocupados(Long usuario) {
        return reservas.listarAssentos(sessao, usuario).stream()
                .filter(ReservaRepository.AssentoDaSessao::ocupado).count();
    }

    private long livresNoCatalogo() {
        return catalogo.listarSessoes().stream().filter(s -> s.id() == sessao).findFirst().orElseThrow().livres();
    }

    private long guardados() {
        return dados.contar("select count(*) from reserva_temporaria where sessao_id = ?", sessao);
    }

    private long vendidos() {
        return dados.contar("select count(*) from reserva where sessao_id = ?", sessao);
    }
}
