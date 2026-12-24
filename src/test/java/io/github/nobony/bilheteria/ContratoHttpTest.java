package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.Filter;
import jakarta.servlet.ServletException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.session.web.http.SessionRepositoryFilter;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.CannotCreateTransactionException;

/** O que a API responde a pedidos fora da regra. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
class ContratoHttpTest {

    @Autowired
    MockMvcTester http;

    @Autowired
    DadosDeTeste dados;

    @Autowired
    FalhasNosFiltros filtro;

    UsuarioLogado ana;
    List<Long> assentos;
    long sessao;

    @BeforeEach
    void preparar() {
        ana = dados.novoUsuario();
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
        assertThat(http.post().uri("/reservas").with(user(ana)).with(csrf()).contentType(MediaType.APPLICATION_JSON).accept(MediaType.TEXT_HTML)
                .content(corpo(UUID.randomUUID(), assentos.subList(0, 1), "Ana"))).hasStatus(406);
        assertThat(gravadas()).isZero();
    }

    @Test
    void comprarEVerIngressosExigemLogin() {
        String pedido = corpo(UUID.randomUUID(), assentos.subList(0, 1), "Ana");

        assertThat(http.post().uri("/reservas").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(pedido))
                .hasStatus(401).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(http.get().uri("/reservas")).hasStatus(401);
        assertThat(http.get().uri("/reservas/" + UUID.randomUUID())).hasStatus(401);
        assertThat(gravadas()).isZero();
    }

    @Test
    void navegarNaoExigeLogin() {
        for (String rota : List.of("/eventos", "/sessoes", "/sessoes/" + sessao + "/assentos", "/actuator/health")) {
            assertThat(http.get().uri(rota)).as(rota).hasStatus(200);
        }
        for (String tela : List.of("/evento/1", "/sessao/1", "/ingresso/x", "/ingressos", "/entrar", "/criar-conta",
                "/cabine", "/cabine/salas", "/cabine/evento/1")) {
            assertThat(http.get().uri(tela)).as(tela).hasForwardedUrl("/index.html");
        }
    }

    /** O login é lido do banco antes do controller. Sem o filtro, esta falha viraria um erro 500. */
    @Test
    void bancoForaDoArAntesDoControllerResponde503() throws Exception {
        var resposta = new MockHttpServletResponse();

        filtro.doFilter(new MockHttpServletRequest(), resposta, (pedido, saida) -> {
            throw new CannotCreateTransactionException("banco fora do ar");
        });

        assertThat(resposta.getStatus()).isEqualTo(503);
    }

    /** O acesso é lido e gravado em SessionRepositoryFilter. As falhas dele só são tratadas por quem vem antes. */
    @Test
    void oFiltroDeFalhasFicaPorForaDoQueLeOAcesso(@Autowired ObjectProvider<Filter> filtros) {
        assertThat(filtros.orderedStream()
                .filter(f -> f instanceof FalhasNosFiltros || f instanceof SessionRepositoryFilter))
                .hasSize(2).first().isInstanceOf(FalhasNosFiltros.class);
    }

    /** Acontece quando a compra é gravada e o banco cai antes de o acesso ser gravado. */
    @Test
    void falhaAoEnviarARespostaNaoDeixaPedacoDela() throws Exception {
        var resposta = new MockHttpServletResponse();

        filtro.doFilter(new MockHttpServletRequest(), resposta, (pedido, saida) -> {
            saida.getOutputStream().print("{\"codigo\":");
            throw new ServletException(new CannotCreateTransactionException("banco fora do ar"));
        });

        assertThat(resposta.getStatus()).isEqualTo(503);
        assertThat(resposta.getContentAsString()).startsWith("{\"detail\"").doesNotContain("codigo");
    }

    @Test
    void rotaQueNinguemLiberouExigeLogin() {
        assertThat(http.get().uri("/rota-esquecida")).hasStatus(401);
    }

    /** Se a resposta mudasse, daria para descobrir quais códigos existem. */
    @Test
    void ingressoDeOutraPessoaRespondeComoInexistente() throws Exception {
        UUID codigo = UUID.randomUUID();
        comprar(corpo(codigo, assentos.subList(0, 2), "Ana")).exchange();
        assertThat(http.get().uri("/reservas/" + codigo).with(user(ana))).hasStatus(200)
                .bodyJson().extractingPath("$.assentos").asArray().containsExactly("A1", "A2");
        UsuarioLogado bruno = dados.novoUsuario();

        var deOutro = http.get().uri("/reservas/" + codigo).with(user(bruno)).exchange();
        UUID inventado = UUID.randomUUID();
        var inexistente = http.get().uri("/reservas/" + inventado).with(user(bruno)).exchange();

        assertThat(deOutro).hasStatus(404);
        assertThat(inexistente).hasStatus(404);
        assertThat(deOutro.getResponse().getContentAsString().replace(codigo.toString(), "")).isEqualTo(
                inexistente.getResponse().getContentAsString().replace(inventado.toString(), ""));
    }

    @Test
    void meusIngressosTrazSoOsMeusDoMaisNovoParaOMaisAntigo() {
        UUID primeira = UUID.randomUUID();
        UUID segunda = UUID.randomUUID();
        comprar(corpo(primeira, assentos.subList(0, 2), "Ana")).exchange();
        comprar(corpo(segunda, assentos.subList(2, 3), "Ana")).exchange();

        assertThat(http.get().uri("/reservas").with(user(ana))).hasStatus(200)
                .bodyJson().extractingPath("$[*].codigo").asArray()
                .containsExactly(segunda.toString(), primeira.toString());
        assertThat(http.get().uri("/reservas").with(user(dados.novoUsuario()))).bodyJson().isStrictlyEqualTo("[]");
    }

    @Test
    void codigoDeOutraPessoaRespondeComoLugarOcupado() throws Exception {
        UUID codigo = UUID.randomUUID();
        comprar(corpo(codigo, assentos.subList(0, 1), "Ana")).exchange();
        ana = dados.novoUsuario(); // daqui em diante, quem compra é outra pessoa

        var codigoAlheio = comprar(corpo(codigo, assentos.subList(1, 2), "Bruno")).exchange();
        var lugarOcupado = comprar(corpo(UUID.randomUUID(), assentos.subList(0, 1), "Bruno")).exchange();

        assertThat(codigoAlheio).hasStatus(409);
        assertThat(lugarOcupado).hasStatus(409);
        assertThat(codigoAlheio.getResponse().getContentAsString())
                .isEqualTo(lugarOcupado.getResponse().getContentAsString());
        assertThat(gravadas()).isEqualTo(1);
    }

    @Test
    void todasAsRespostasLevamOsCabecalhosDeSeguranca() {
        for (String rota : List.of("/eventos", "/reservas", "/entrar")) {
            assertThat(http.get().uri(rota)).as(rota)
                    .hasHeader("X-Content-Type-Options", "nosniff")
                    .hasHeader("Referrer-Policy", "same-origin")
                    .headers().hasHeaderSatisfying("Content-Security-Policy",
                            valor -> assertThat(valor.getFirst()).startsWith("default-src 'self';"));
        }
    }

    @Test
    void corpoAcimaDe16KbERecusado() {
        assertThat(comprar(corpo(UUID.randomUUID(), assentos.subList(0, 1), "a".repeat(16 * 1024)))).hasStatus(413);
    }

    @Test
    void ingressoNaoFicaGuardadoNoNavegador() {
        assertThat(http.get().uri("/reservas").with(user(ana))).hasStatus(200)
                .headers().hasHeaderSatisfying("Cache-Control", valor -> assertThat(valor.getFirst()).contains("no-store"));
    }

    /** A tela mostrava um preço, e um administrador o mudou antes do clique. */
    @Test
    void compraComPrecoVistoDiferenteERecusada() {
        dados.alterar("update sessao set preco_centavos = 4000 where id = ?", sessao);
        String pedido = """
                {"sessaoId": %d, "assentoIds": [%d], "nomeCliente": "Ana", "precoCentavos": %d}""";

        assertThat(comprar(pedido.formatted(sessao, assentos.getFirst(), 2800))).hasStatus(412);
        assertThat(gravadas()).isZero();
        assertThat(comprar(pedido.formatted(sessao, assentos.getFirst(), 4000))).hasStatus(201);
    }

    @Test
    void precoDeEventoEmRascunhoNaoVaza() {
        dados.alterar("update evento set publicado = false where id = (select evento_id from sessao where id = ?)", sessao);
        dados.alterar("update sessao set preco_centavos = 4000 where id = ?", sessao);
        String pedido = """
                {"sessaoId": %d, "assentoIds": [%d], "nomeCliente": "Ana", "precoCentavos": %d}""";

        assertThat(comprar(pedido.formatted(sessao, assentos.getFirst(), 2800))).hasStatus(404);
        assertThat(comprar(pedido.formatted(sessao, assentos.getFirst(), 4000))).hasStatus(404);
    }

    @Test
    void guardarLugaresExigeLoginECsrf() {
        String pedido = guarda(assentos.subList(0, 1));

        assertThat(http.put().uri("/reserva-temporaria").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(pedido)).hasStatus(401);
        assertThat(http.put().uri("/reserva-temporaria").with(user(ana)).contentType(MediaType.APPLICATION_JSON)
                .content(pedido)).hasStatus(403);
        assertThat(http.get().uri("/reserva-temporaria")).hasStatus(401);
        assertThat(http.delete().uri("/reserva-temporaria").with(csrf())).hasStatus(401);
        assertThat(http.delete().uri("/reserva-temporaria").with(user(ana))).hasStatus(403);
    }

    @Test
    void guardaConsultaESoltaOsLugares() {
        assertThat(http.get().uri("/reserva-temporaria").with(user(ana))).hasStatus(204);

        assertThat(guardar(ana, guarda(assentos.subList(0, 2)))).hasStatus(200).bodyJson()
                .isLenientlyEqualTo("""
                        {"sessaoId": %d, "assentoIds": %s, "segundos": 600}"""
                        .formatted(sessao, assentos.subList(0, 2)));
        assertThat(http.get().uri("/reserva-temporaria").with(user(ana))).hasStatus(200)
                .bodyJson().extractingPath("$.assentoIds").asArray().hasSize(2);

        assertThat(http.delete().uri("/reserva-temporaria").with(user(ana)).with(csrf())).hasStatus(204);
        assertThat(http.delete().uri("/reserva-temporaria").with(user(ana)).with(csrf())).hasStatus(204);
        assertThat(http.get().uri("/reserva-temporaria").with(user(ana))).hasStatus(204);
    }

    /** O mapa é público, mostra ocupado a quem não guardou e não diz quem foi. */
    @Test
    void mapaMostraOGuardadoComoOcupadoSoAOsOutros() {
        guardar(ana, guarda(assentos.subList(0, 1))).exchange();
        String mapa = "/sessoes/" + sessao + "/assentos";

        assertThat(http.get().uri(mapa)).bodyJson().extractingPath("$[0]").asMap()
                .containsOnlyKeys("id", "nome", "ocupado").containsEntry("ocupado", true);
        assertThat(http.get().uri(mapa).with(user(dados.novoUsuario())))
                .bodyJson().extractingPath("$[0].ocupado").isEqualTo(true);
        assertThat(http.get().uri(mapa).with(user(ana))).bodyJson().extractingPath("$[0].ocupado").isEqualTo(false);
    }

    @Test
    void lugarGuardadoPorOutraPessoaResponde409NaGuardaENaCompra() {
        guardar(dados.novoUsuario(), guarda(assentos.subList(0, 1))).exchange();

        assertThat(guardar(ana, guarda(assentos.subList(0, 2)))).hasStatus(409);
        assertThat(comprar(corpo(UUID.randomUUID(), assentos.subList(0, 1), "Ana"))).hasStatus(409);
        assertThat(gravadas()).isZero();
    }

    @Test
    void guardaForaDaRegraERecusada() {
        assertThat(guardar(ana, guarda(assentos))).as("sete lugares").hasStatus(400);
        assertThat(guardar(ana, guarda(List.of()))).as("nenhum lugar").hasStatus(400);
        assertThat(guardar(ana, "{\"assentoIds\": [1]}")).as("sem sessão").hasStatus(400);
        assertThat(guardar(ana, "{\"sessaoId\": 0, \"assentoIds\": [1]}")).as("sessão que não existe").hasStatus(404);
        assertThat(guardar(ana, guarda(assentos.subList(0, 1))).accept(MediaType.TEXT_HTML)).hasStatus(406);
        assertThat(http.get().uri("/reserva-temporaria").with(user(ana))).hasStatus(204);
    }

    private MockMvcTester.MockMvcRequestBuilder cancelar(UsuarioLogado quem, UUID codigo) {
        return http.post().uri("/reservas/" + codigo + "/cancelamento").with(user(quem)).with(csrf());
    }

    private String corpoCom(UUID codigo, String pagamento) {
        return """
                {"codigo": "%s", "sessaoId": %d, "assentoIds": [%d], "nomeCliente": "Ana", "pagamento": "%s"}
                """.formatted(codigo, sessao, assentos.getFirst(), pagamento);
    }

    @Test
    void cartaoRecusadoResponde402ENadaEVendido() {
        assertThat(comprar(corpoCom(UUID.randomUUID(), "recusa"))).hasStatus(402)
                .bodyJson().extractingPath("$.detail").asString().contains("recusado");
        assertThat(comprar(corpoCom(UUID.randomUUID(), "fiado"))).hasStatus(400);
        assertThat(gravadas()).isZero();
        assertThat(comprar(corpoCom(UUID.randomUUID(), "aprova"))).hasStatus(201);
    }

    @Test
    void cancelarExigeLoginECsrfESoADonaConsegue() {
        UUID codigo = UUID.randomUUID();
        assertThat(comprar(corpoCom(codigo, "aprova"))).hasStatus(201);
        String rota = "/reservas/" + codigo + "/cancelamento";

        assertThat(http.post().uri(rota).with(csrf())).hasStatus(401);
        assertThat(http.post().uri(rota).with(user(ana))).hasStatus(403);
        assertThat(cancelar(dados.novoUsuario(), codigo)).hasStatus(404);
        assertThat(cancelar(ana, UUID.randomUUID())).hasStatus(404);
        assertThat(cancelar(ana, codigo)).hasStatus(204);
        assertThat(cancelar(ana, codigo)).hasStatus(204);
    }

    @Test
    void ingressoContaOPagamentoEOCancelamento() {
        UUID codigo = UUID.randomUUID();
        assertThat(comprar(corpoCom(codigo, "aprova"))).hasStatus(201);
        var antes = assertThat(http.get().uri("/reservas/" + codigo).with(user(ana))).hasStatus(200).bodyJson();
        antes.extractingPath("$.pago.valorCentavos").isEqualTo(0);
        antes.extractingPath("$.pago.quando").isNotNull();
        antes.extractingPath("$.compradoEm").isNotNull();
        antes.extractingPath("$.canceladoEm").isNull();
        antes.extractingPath("$.estornadoEm").isNull();
        antes.extractingPath("$.sessaoCancelada").isEqualTo(false);

        assertThat(cancelar(ana, codigo)).hasStatus(204);

        var depois = assertThat(http.get().uri("/reservas").with(user(ana))).hasStatus(200).bodyJson();
        depois.extractingPath("$[0].canceladoEm").isNotNull();
        depois.extractingPath("$[0].estornadoEm").isNotNull();
        depois.extractingPath("$[0].assentos").asArray().containsExactly("A1");
        // O código continua em uso: repetir o pedido devolve a compra cancelada, sem comprar de novo.
        assertThat(comprar(corpoCom(codigo, "aprova"))).hasStatus(201);
        assertThat(gravadas()).isEqualTo(1);
    }

    private MockMvcTester.MockMvcRequestBuilder guardar(UsuarioLogado quem, String corpo) {
        return http.put().uri("/reserva-temporaria").with(user(quem)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(corpo);
    }

    private String guarda(List<Long> lugares) {
        return """
                {"sessaoId": %d, "assentoIds": %s}""".formatted(sessao, lugares);
    }

    private MockMvcTester.MockMvcRequestBuilder comprar(String corpo) {
        return http.post().uri("/reservas").with(user(ana)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(corpo);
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
