package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** O cadastro pela API: quem entra, o que é recusado e o que acontece com quem já comprou. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
class AdministracaoTest {

    // Daqui a uma semana, para nenhum teste depender da hora em que roda.
    private static final LocalDate DIA = LocalDate.now().plusDays(7);

    @Autowired
    MockMvcTester http;

    @Autowired
    DadosDeTeste dados;

    @Autowired
    ReservaService service;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping rotas;

    UsuarioLogado chefe;
    UsuarioLogado ana;

    @BeforeEach
    void preparar() {
        chefe = dados.novoAdministrador();
        ana = dados.novoUsuario();
    }

    /** Pergunta ao Spring quais são as rotas, então uma rota nova entra aqui sozinha. */
    @Test
    void nenhumaRotaDeAdministracaoAbreParaVisitanteOuCliente() {
        int conferidas = 0;
        for (var rota : rotas.getHandlerMethods().keySet()) {
            for (String caminho : rota.getPatternValues()) {
                if (!caminho.startsWith("/admin")) {
                    continue;
                }
                for (var metodo : rota.getMethodsCondition().getMethods()) {
                    var pedido = metodo.asHttpMethod();
                    String uri = caminho.replace("{id}", "1");
                    assertThat(http.method(pedido).uri(uri).with(csrf())).as(metodo + uri).hasStatus(401);
                    assertThat(http.method(pedido).uri(uri).with(csrf()).with(user(ana))).as(metodo + uri).hasStatus(403);
                    conferidas++;
                }
            }
        }
        assertThat(conferidas).isEqualTo(11);
    }

    @Test
    void semCodigoAntiCsrfNemOAdministradorMuda() {
        assertThat(http.post().uri("/admin/eventos").with(user(chefe)).contentType(MediaType.APPLICATION_JSON)
                .content(evento("Sem CSRF", 90))).hasStatus(403);
    }

    @Test
    void doCadastroAVenda() {
        long sala = criar("/admin/salas", sala(nomeNovo(), 2, 3));
        assertThat(dados.contar("select count(*) from assento where sala_id = ?", sala)).isEqualTo(6);
        long evento = criar("/admin/eventos", evento("1917", 90));
        long sessao = criar("/admin/sessoes", sessao(evento, sala, DIA + "T20:00", 2800));

        // Nasce fora de cartaz: ninguém vê nem compra.
        assertThat(http.get().uri("/sessoes/" + sessao + "/assentos")).hasStatus(404);
        assertThat(publicar(evento, 1, true)).hasStatus(204);

        assertThat(http.get().uri("/sessoes/" + sessao + "/assentos")).hasStatus(200)
                .bodyJson().extractingPath("$[*].nome").asArray().containsExactly("A1", "A2", "A3", "B1", "B2", "B3");
        // 20h em Brasília são 23h em UTC.
        assertThat(http.get().uri("/sessoes")).bodyJson()
                .extractingPath("$[?(@.id == %d)].horario".formatted(sessao)).asArray()
                .containsExactly(DIA + "T23:00:00Z");
    }

    @Test
    void ingressoVendidoContinuaIgualDepoisDeTodasAsMudancas() {
        Venda venda = venderUmLugar("Nome comprado", 2800);

        assertThat(mudar("/admin/eventos/" + venda.evento, """
                {"versao": 2, "dados": %s}""".formatted(evento("Outro nome", 60)))).hasStatus(204);
        assertThat(mudar("/admin/sessoes/" + venda.sessao + "/preco", """
                {"versao": 1, "precoCentavos": 9900}""")).hasStatus(204);
        assertThat(mudar("/admin/salas/" + venda.sala + "/arquivada", """
                {"arquivada": true}""")).hasStatus(204);
        assertThat(publicar(venda.evento, 3, false)).hasStatus(204);

        var ingresso = http.get().uri("/reservas/" + venda.codigo).with(user(ana)).exchange();
        assertThat(ingresso).hasStatus(200).bodyJson().extractingPath("$.evento").isEqualTo("Nome comprado");
        assertThat(ingresso).bodyJson().extractingPath("$.totalCentavos").isEqualTo(2800);
        assertThat(http.get().uri("/sessoes/" + venda.sessao + "/assentos")).as("fora de cartaz").hasStatus(404);
    }

    @Test
    void sessaoVendidaNaoECancelada() {
        Venda venda = venderUmLugar("Vendida", 2800);

        assertThat(enviar("/admin/sessoes/" + venda.sessao + "/cancelar", "")).hasStatus(409);
        assertThat(dados.contar("select count(*) from sessao where id = ? and not cancelada", venda.sessao)).isEqualTo(1);
    }

    @Test
    void cancelarLiberaASalaETiraASessaoDaVenda() {
        long sala = criar("/admin/salas", sala(nomeNovo(), 1, 2));
        long evento = criar("/admin/eventos", evento("Remarcado", 90));
        publicar(evento, 1, true);
        long sessao = criar("/admin/sessoes", sessao(evento, sala, DIA + "T20:00", 2800));

        assertThat(enviar("/admin/sessoes/" + sessao + "/cancelar", "")).hasStatus(204);

        assertThat(http.get().uri("/sessoes/" + sessao + "/assentos")).hasStatus(404);
        assertThat(enviar("/admin/sessoes/" + sessao + "/cancelar", "")).as("já cancelada").hasStatus(404);
        criar("/admin/sessoes", sessao(evento, sala, DIA + "T20:00", 2800));
    }

    /** Evento de 90 minutos às 20h ocupa a sala até 21h45: 90 de sessão e 15 de intervalo. */
    @ParameterizedTest
    @CsvSource({"18:15, 201", "18:16, 409", "20:00, 409", "21:44, 409", "21:45, 201"})
    void sessoesDaMesmaSalaNaoSeSobrepoem(String hora, int esperado) {
        long sala = criar("/admin/salas", sala(nomeNovo(), 1, 1));
        long evento = criar("/admin/eventos", evento("Lotado", 90));
        criar("/admin/sessoes", sessao(evento, sala, DIA + "T20:00", 2800));

        assertThat(enviar("/admin/sessoes", sessao(evento, sala, DIA + "T" + hora, 2800))).hasStatus(esperado);
    }

    @Test
    void duracaoNovaValeParaAsSessoesFuturasENaoPodeSobrepor() {
        long sala = criar("/admin/salas", sala(nomeNovo(), 1, 1));
        long evento = criar("/admin/eventos", evento("Esticado", 90));
        criar("/admin/sessoes", sessao(evento, sala, DIA + "T20:00", 2800));
        criar("/admin/sessoes", sessao(evento, sala, DIA + "T22:00", 2800));

        assertThat(mudar("/admin/eventos/" + evento, """
                {"versao": 1, "dados": %s}""".formatted(evento("Esticado", 106)))).hasStatus(409);
        assertThat(mudar("/admin/eventos/" + evento, """
                {"versao": 1, "dados": %s}""".formatted(evento("Esticado", 105)))).hasStatus(204);
        assertThat(dados.contar("select count(*) from sessao where evento_id = ? and duracao_min = 105", evento)).isEqualTo(2);
    }

    /** Uma sessão que já passou não impede ninguém de corrigir a duração. */
    @Test
    void sessaoPassadaNaoPrendeADuracao() {
        long sala = dados.novaSala();
        long passada = dados.novaSessao(sala, "-10 hours");
        dados.novaSessao(sala, "-8 hours");
        long evento = dados.contar("select evento_id from sessao where id = ?", passada);

        assertThat(mudar("/admin/eventos/" + evento, """
                {"versao": 1, "dados": %s}""".formatted(evento("Show", 300)))).hasStatus(204);
    }

    @Test
    void quemEditaUmaVersaoAntigaNaoApagaAMudancaDoOutro() {
        long evento = criar("/admin/eventos", evento("Original", 90));
        String mudanca = "{\"versao\": 1, \"dados\": %s}";

        assertThat(mudar("/admin/eventos/" + evento, mudanca.formatted(evento("Da Ana", 90)))).hasStatus(204);
        assertThat(mudar("/admin/eventos/" + evento, mudanca.formatted(evento("Do Bruno", 90)))).hasStatus(412);
        assertThat(publicar(evento, 1, true)).hasStatus(412);

        assertThat(dados.contar("select count(*) from evento where id = ? and nome = 'Da Ana' and not publicado", evento))
                .isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"nome\": \"\"", "\"nome\": \"  \"", "\"nome\": \"!!!\"", "\"nome\": \"A\\u0000\"", "\"nome\": null",
            "\"tipo\": \"circo\"", "\"sinopse\": null", "\"sinopse\": \"duas\\nlinhas\"", "\"credito\": \"\\u202Ex\"",
            "\"duracaoMin\": 0", "\"duracaoMin\": 601", "\"duracaoMin\": 90.5", "\"classificacao\": \"13\"",
            "\"cartazCor\": \"azul\"", "\"cartazComposicao\": \"foto\""})
    void eventoForaDaRegraERecusado(String campo) {
        // Em um JSON com o campo repetido, vale o último.
        String corpo = evento("Certo", 90).replace("\"disco\"}", "\"disco\", " + campo + "}");
        assertThat(enviar("/admin/eventos", corpo)).hasStatus(400);
    }

    @ParameterizedTest
    @CsvSource({"0, 5", "5, 0", "21, 5", "5, 21", "-1, 5"})
    void salaForaDoTamanhoERecusada(int fileiras, int lugares) {
        assertThat(enviar("/admin/salas", sala(nomeNovo(), fileiras, lugares))).hasStatus(400);
    }

    @Test
    void nomeDeSalaNaoSeRepete() {
        String nome = nomeNovo();
        criar("/admin/salas", sala(nome, 1, 1));
        assertThat(enviar("/admin/salas", sala(nome, 2, 2))).hasStatus(409);
    }

    // O "Z" no fim mudaria a hora em silêncio, e 30 de fevereiro viraria 28.
    @ParameterizedTest
    @ValueSource(strings = {"2020-01-01T20:00", "2099-01-01T20:00", "%sT20:00Z", "%sT20:00-03:00", "%sT25:00",
            "2027-02-30T20:00", "%s", "amanhã", "999999999-01-01T00:00", ""})
    void horarioForaDaRegraERecusado(String horario) {
        long evento = criar("/admin/eventos", evento("Horário", 90));
        assertThat(enviar("/admin/sessoes", sessao(evento, dados.novaSala(), horario.formatted(DIA), 2800))).hasStatus(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "100001", "28.5", "null", "99999999999", "\"R$ 28\""})
    void precoForaDaRegraERecusado(String preco) {
        Venda venda = venderUmLugar("Preço", 2800);
        assertThat(mudar("/admin/sessoes/" + venda.sessao + "/preco", """
                {"versao": 1, "precoCentavos": %s}""".formatted(preco))).hasStatus(400);
        assertThat(dados.contar("select preco_centavos from sessao where id = ?", venda.sessao)).isEqualTo(2800);
    }

    @Test
    void salaArquivadaNaoRecebeSessaoNova() {
        long sala = criar("/admin/salas", sala(nomeNovo(), 1, 1));
        long evento = criar("/admin/eventos", evento("Sem sala", 90));
        mudar("/admin/salas/" + sala + "/arquivada", "{\"arquivada\": true}");

        assertThat(enviar("/admin/sessoes", sessao(evento, sala, DIA + "T20:00", 2800))).hasStatus(404);
    }

    @Test
    void oQueNaoExisteResponde404() {
        assertThat(mudar("/admin/eventos/0", "{\"versao\": 1, \"dados\": %s}".formatted(evento("X", 1)))).hasStatus(404);
        assertThat(publicar(0, 1, true)).hasStatus(404);
        assertThat(mudar("/admin/salas/0/arquivada", "{\"arquivada\": true}")).hasStatus(404);
        assertThat(mudar("/admin/sessoes/0/preco", "{\"versao\": 1, \"precoCentavos\": 1}")).hasStatus(404);
        assertThat(enviar("/admin/sessoes/0/cancelar", "")).hasStatus(404);
    }

    @Test
    void cadaMudancaFicaRegistradaEAsRecusadasNao() {
        long evento = criar("/admin/eventos", evento("Registrado", 90));
        publicar(evento, 1, true);
        publicar(evento, 1, false); // versão antiga: 412

        assertThat(dados.contar("select count(*) from registro_admin where usuario_id = ?", chefe.id())).isEqualTo(2);
        assertThat(dados.contar("select count(*) from registro_admin where usuario_id = ? and acao = ?",
                chefe.id(), "publicou o evento " + evento)).isEqualTo(1);
    }

    /** Dados de antes da V2: só o nome. */
    @Test
    void eventoAntigoIncompletoApareceEPodeSerPublicado() {
        long sala = dados.novaSala();
        long sessao = dados.novaSessao(sala, "1 day");
        long evento = dados.contar("select evento_id from sessao where id = ?", sessao);

        assertThat(http.get().uri("/admin/eventos").with(user(chefe))).hasStatus(200).bodyJson()
                .extractingPath("$[?(@.id == %d)].sinopse".formatted(evento)).asArray().containsExactly("");
        assertThat(publicar(evento, 1, false)).hasStatus(204);
        assertThat(publicar(evento, 2, true)).hasStatus(204);
    }

    private record Venda(long sala, long evento, long sessao, UUID codigo) {}

    private Venda venderUmLugar(String nome, int preco) {
        long sala = criar("/admin/salas", sala(nomeNovo(), 1, 2));
        long evento = criar("/admin/eventos", evento(nome, 90));
        publicar(evento, 1, true);
        long sessao = criar("/admin/sessoes", sessao(evento, sala, DIA + "T20:00", preco));
        UUID codigo = UUID.randomUUID();
        long lugar = dados.contar("select min(id) from assento where sala_id = ?", sala);
        service.reservar(codigo, ana.id(), sessao, Set.of(lugar), "Ana", preco, false);
        return new Venda(sala, evento, sessao, codigo);
    }

    private long criar(String caminho, String corpo) {
        var resposta = enviar(caminho, corpo);
        assertThat(resposta).hasStatus(201);
        // O corpo é {"id": 7}.
        return Long.parseLong(new String(resposta.getResponse().getContentAsByteArray()).replaceAll("\\D", ""));
    }

    private MvcTestResult publicar(long evento, int versao, boolean publicado) {
        return mudar("/admin/eventos/" + evento + "/publicado", """
                {"versao": %d, "publicado": %s}""".formatted(versao, publicado));
    }

    private MvcTestResult enviar(String caminho, String corpo) {
        return pedir(HttpMethod.POST, caminho, corpo);
    }

    private MvcTestResult mudar(String caminho, String corpo) {
        return pedir(HttpMethod.PUT, caminho, corpo);
    }

    private MvcTestResult pedir(HttpMethod metodo, String caminho, String corpo) {
        return http.method(metodo).uri(caminho).with(user(chefe)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(corpo).exchange();
    }

    private static String nomeNovo() {
        return "Sala " + UUID.randomUUID().toString().substring(0, 13);
    }

    static String evento(String nome, int duracao) {
        return """
                {"nome": "%s", "tipo": "cinema", "sinopse": "Uma história.", "credito": "Direção de Ana",
                 "duracaoMin": %d, "classificacao": "12", "cartazCor": "preto", "cartazComposicao": "disco"}"""
                .formatted(nome, duracao);
    }

    static String sala(String nome, int fileiras, int lugares) {
        return """
                {"nome": "%s", "tipo": "teatro", "fileiras": %d, "lugaresPorFileira": %d}""".formatted(nome, fileiras, lugares);
    }

    static String sessao(long evento, long sala, String horario, int preco) {
        return """
                {"eventoId": %d, "salaId": %d, "horarioDeBrasilia": "%s", "precoCentavos": %d}"""
                .formatted(evento, sala, horario, preco);
    }
}
