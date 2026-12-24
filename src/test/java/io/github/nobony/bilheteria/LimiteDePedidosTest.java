package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * O limite na aplicação inteira, com números pequenos. Todos os pedidos saem do mesmo endereço, então cada teste
 * começa com um contexto novo, com os contadores zerados.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "bilheteria.limite.login-por-email.maximo=3",
        "bilheteria.limite.login-por-ip.maximo=8",
        "bilheteria.limite.criar-conta.maximo=3",
        "bilheteria.limite.envios.maximo=4",
        "bilheteria.limite.leituras.maximo=15"})
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class LimiteDePedidosTest {

    @Value("${local.server.port}")
    int porta;

    @MockitoSpyBean
    PasswordEncoder senhas;

    @Test
    void loginContaPorEmailECertoOuErradoETambemPorEndereco() {
        var ana = new Navegador(porta);
        assertThat(ana.criarConta(ana.email, Navegador.SENHA).statusCode()).isEqualTo(201);

        // Sem o código anti-CSRF não se gasta a cota de ninguém.
        for (int i = 0; i < 20; i++) {
            assertThat(ana.enviarSemCsrf("/conta/entrar", "{}").statusCode()).isEqualTo(403);
        }
        assertThat(ana.entrar(ana.email, "errada errada").statusCode()).isEqualTo(401);
        assertThat(ana.entrar("  " + ana.email.toUpperCase() + " ", "errada errada").statusCode()).isEqualTo(401);
        assertThat(ana.entrar(ana.email, Navegador.SENHA).statusCode()).as("o certo também conta").isEqualTo(204);

        clearInvocations(senhas);
        var recusado = ana.entrar(ana.email, Navegador.SENHA);
        assertThat(recusado.statusCode()).isEqualTo(429);
        verify(senhas, never()).matches(anyString(), anyString());
        conferirRecusa(recusado, 900);
        assertThat(ana.entrar(ana.email.toUpperCase() + "\t", Navegador.SENHA).statusCode()).isEqualTo(429);

        // O mesmo endereço com outro e-mail tem outra contagem, até o limite do endereço (8).
        // Já foram 5: três que passaram e dois recusados pelo par.
        for (int i = 0; i < 3; i++) {
            assertThat(ana.entrar("outra" + i + "@exemplo.com", "errada errada").statusCode()).isEqualTo(401);
        }
        assertThat(ana.entrar("mais@exemplo.com", "errada errada").statusCode()).isEqualTo(429);
    }

    @Test
    void criarContaContaPorEnderecoEIgnoraXForwardedFor() throws Exception {
        var ana = new Navegador(porta);
        for (int i = 0; i < 3; i++) {
            assertThat(ana.criarConta("limite-" + System.nanoTime() + "@exemplo.com", Navegador.SENHA).statusCode())
                    .isEqualTo(201);
        }
        clearInvocations(senhas);
        conferirRecusa(ana.criarConta(ana.email, Navegador.SENHA), 3600);
        verify(senhas, never()).encode(anyString());

        var pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + porta + "/conta"))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", "203.0.113.7")
                .header("Forwarded", "for=203.0.113.7")
                .header("Cookie", "XSRF-TOKEN=" + ana.cookie("XSRF-TOKEN"))
                .header("X-XSRF-TOKEN", ana.cookie("XSRF-TOKEN"))
                .POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        try (var http = HttpClient.newHttpClient()) {
            assertThat(http.send(pedido, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(429);
        }
    }

    @Test
    void conectadoContaPelaContaEVisitantePeloEndereco() {
        var ana = Navegador.conectado(porta);
        var bia = Navegador.conectado(porta);
        for (int i = 0; i < 4; i++) {
            assertThat(ana.mudar("/reserva-temporaria", "{}").statusCode()).isEqualTo(400);
        }
        conferirRecusa(ana.mudar("/reserva-temporaria", "{}"), 60);
        assertThat(bia.mudar("/reserva-temporaria", "{}").statusCode()).as("outra conta").isEqualTo(400);
        assertThat(ana.abrir("/reservas").statusCode()).as("leitura é outra regra").isEqualTo(200);
    }

    @Test
    void quemGastouACotaAindaConsegueSair() {
        var ana = Navegador.conectado(porta);
        for (int i = 0; i < 4; i++) {
            ana.mudar("/reserva-temporaria", "{}");
        }
        conferirRecusa(ana.mudar("/reserva-temporaria", "{}"), 60);
        assertThat(ana.sair().statusCode()).isEqualTo(204);
        assertThat(ana.abrir("/reservas").statusCode()).isEqualTo(401);
    }

    @Test
    void leiturasSimultaneasPassamExatamenteNEAsTelasFicamDeFora() throws Exception {
        var visitantes = IntStream.range(0, 4).mapToObj(i -> new Navegador(porta)).toList(); // 4 leituras
        var respostas = new ArrayList<Integer>();
        try (var linhas = Executors.newFixedThreadPool(20)) {
            var pedidos = IntStream.range(0, 40)
                    .<Callable<Integer>>mapToObj(i -> () -> visitantes.get(i % 4).abrir("/eventos").statusCode())
                    .toList();
            for (var resposta : linhas.invokeAll(pedidos)) {
                respostas.add(resposta.get());
            }
        }
        assertThat(respostas).containsOnly(200, 429).filteredOn(s -> s == 200).hasSize(11);

        var ana = visitantes.getFirst();
        conferirRecusa(ana.abrir("/sessoes"), 60);
        assertThat(ana.abrir("/v3/api-docs").statusCode()).isEqualTo(429);
        assertThat(ana.abrir("/nao-existe").statusCode()).isEqualTo(429);
        for (var livre : new String[] {"/actuator/health", "/", "/entrar", "/favicon.svg", "/swagger-ui/index.html"}) {
            assertThat(ana.abrir(livre).statusCode()).as(livre).isNotEqualTo(429);
        }
        // Quem está conectado não divide a cota do endereço: o login tem a própria regra.
        ana.criarConta(ana.email, Navegador.SENHA);
        assertThat(ana.entrar(ana.email, Navegador.SENHA).statusCode()).isEqualTo(204);
        assertThat(ana.abrir("/eventos").statusCode()).isEqualTo(200);
    }

    private static void conferirRecusa(HttpResponse<String> resposta, int janelaEmSegundos) {
        assertThat(resposta.statusCode()).isEqualTo(429);
        assertThat(resposta.headers().firstValue("Retry-After").map(Integer::parseInt).orElseThrow())
                .isBetween(janelaEmSegundos - 30, janelaEmSegundos);
        assertThat(resposta.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
        assertThat(resposta.body()).contains("\"title\": \"Too Many Requests\", \"status\": 429",
                "Muitos pedidos em pouco tempo. Espere ");
    }
}
