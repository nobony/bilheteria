package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.TreeSet;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DocumentacaoDaApiTest {

    @Autowired
    MockMvcTester http;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mapeamento;

    private DocumentContext contrato() throws Exception {
        var resposta = http.get().uri("/v3/api-docs").header("Host", "site-de-outro.example").exchange();
        assertThat(resposta).hasStatus(200);
        return JsonPath.parse(resposta.getResponse().getContentAsString());
    }

    @Test
    void todaRotaDeControllerEstaDocumentada() throws Exception {
        var rotas = new TreeSet<String>();
        mapeamento.getHandlerMethods().forEach((rota, metodo) -> {
            // Só os controllers da bilheteria, e não o das telas, que devolve HTML.
            if (metodo.getBeanType().getPackageName().equals(getClass().getPackageName())
                    && metodo.getBeanType() != PaginasController.class) {
                rota.getMethodsCondition().getMethods().forEach(verbo ->
                        rota.getPatternValues().forEach(caminho -> rotas.add(verbo + " " + caminho)));
            }
        });
        rotas.add("POST /conta/entrar");
        rotas.add("POST /conta/sair");

        var documentadas = new TreeSet<String>();
        var contrato = contrato();
        var caminhos = contrato.<java.util.Map<String, java.util.Map<String, java.util.Map<String, Object>>>>read("$.paths");
        caminhos.forEach((caminho, operacoes) -> operacoes.forEach((verbo, operacao) -> {
            var rota = verbo.toUpperCase() + " " + caminho;
            documentadas.add(rota);
            assertThat((String) operacao.get("summary")).as(rota).isNotBlank();
            assertThat((String) operacao.get("description")).as(rota).startsWith("Exige: ");
            // Sair é a única rota fora do limite de pedidos.
            assertThat(((java.util.Map<?, ?>) operacao.get("responses")).containsKey("429")).as(rota)
                    .isEqualTo(!rota.equals("POST /conta/sair"));
        }));
        assertThat(documentadas).containsExactlyElementsOf(rotas);
    }

    @Test
    void oContratoDizOQueCadaRotaExigeEDevolve() throws Exception {
        var contrato = contrato();
        assertThat(contrato.<java.util.List<String>>read("$.servers[*].url")).containsExactly("/");
        assertThat(contrato.<String>read("$.paths['/reservas'].post.description"))
                .isEqualTo("Exige: login e código anti-CSRF.");
        assertThat(contrato.<java.util.Map<String, ?>>read("$.paths['/reservas'].post.responses"))
                .containsKeys("201", "400", "401", "402", "403", "404", "406", "409", "412", "429", "503");
        assertThat(contrato.<java.util.Map<String, ?>>read("$.paths['/reserva-temporaria'].put.responses"))
                .containsKey("406");
        assertThat(contrato.<java.util.Map<String, ?>>read("$.paths['/conta/entrar'].post.responses"))
                .containsOnlyKeys("204", "400", "401", "403", "413", "429", "503");
        assertThat(contrato.<String>read(
                "$.paths['/reservas'].post.responses['402'].content['application/problem+json'].schema.$ref"))
                .isEqualTo("#/components/schemas/Erro");
        // O usuário conectado vem do cookie: não pode aparecer como um parâmetro que se preenche.
        var parametros = new ArrayList<String>(contrato.read("$.paths.*.*.parameters[*].name"));
        assertThat(parametros).containsOnly("sessaoId", "codigo", "id", "devolver");
    }

    @Test
    void todaReferenciaDoContratoExisteEOFormularioDeEntrarTemCampos() throws Exception {
        var contrato = contrato();
        var referencias = contrato.<java.util.List<String>>read("$..['$ref']");
        assertThat(referencias).isNotEmpty();
        var esquemas = contrato.<java.util.Map<String, ?>>read("$.components.schemas").keySet();
        assertThat(referencias).allSatisfy(ref ->
                assertThat(esquemas).contains(ref.replace("#/components/schemas/", "")));
        // Sem o "type", a página não desenha os campos do formulário.
        var formulario = "$.paths['/conta/entrar'].post.requestBody.content['application/x-www-form-urlencoded'].schema";
        assertThat(contrato.<String>read(formulario + ".type")).isEqualTo("object");
        assertThat(contrato.<java.util.Map<String, ?>>read(formulario + ".properties")).containsOnlyKeys("email", "senha");
    }

    @Test
    void aPaginaAbreComACspEEnviaOCsrf() {
        assertThat(http.get().uri("/swagger-ui.html")).hasStatus(302);
        var pagina = http.get().uri("/swagger-ui/index.html").exchange();
        assertThat(pagina).hasStatus(200).hasHeader("Content-Security-Policy", "default-src 'self'; base-uri 'none'; "
                + "object-src 'none'; frame-ancestors 'none'; form-action 'self'; img-src 'self' data:");
        assertThat(pagina).bodyText().doesNotContainPattern("<script(?![^>]*src=)").doesNotContain("<style");
        assertThat(http.get().uri("/swagger-ui/swagger-initializer.js")).hasStatus(200).bodyText()
                .contains("/v3/api-docs/swagger-config", "XSRF-TOKEN", "X-XSRF-TOKEN").doesNotContain("petstore");
        assertThat(http.get().uri("/v3/api-docs/swagger-config")).hasStatus(200);
        // A exceção para imagens "data:" é só da página do Swagger.
        assertThat(http.get().uri("/eventos").exchange().getResponse().getHeader("Content-Security-Policy"))
                .doesNotContain("data:");
    }

    @Test
    void todoCampoComFormatoTemUmExemploQueAApiAceita() throws Exception {
        var comFormato = contrato().<java.util.List<java.util.Map<String, ?>>>read("$.components.schemas..[?(@.pattern)]");
        assertThat(comFormato).isNotEmpty().allSatisfy(campo ->
                assertThat((String) campo.get("example")).isNotNull().matches((String) campo.get("pattern")));
    }
}
