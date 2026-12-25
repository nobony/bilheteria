package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Como no OpenShift: quem abre a conexão é o roteador, e o endereço do visitante vem no X-Forwarded-For.
 * A propriedade é a que openshift/api.yaml define. Sem ela, o cabeçalho é ignorado (LimiteDePedidosTest).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.forward-headers-strategy=native",
        "bilheteria.limite.criar-conta.maximo=2"})
@ActiveProfiles("test")
class LimiteAtrasDeProxyTest {

    @Value("${local.server.port}")
    int porta;

    @Test
    void cadaVisitanteTemASuaCotaEOQueEleEscreveAntesNaoConta() throws Exception {
        var roteador = new Navegador(porta);
        assertThat(criarConta(roteador, "203.0.113.7")).isEqualTo(400);
        assertThat(criarConta(roteador, "203.0.113.7")).isEqualTo(400);
        assertThat(criarConta(roteador, "203.0.113.7")).isEqualTo(429);
        assertThat(criarConta(roteador, "203.0.113.8")).as("outro visitante").isEqualTo(400);
        // O último endereço da lista é o que o proxy viu. Os da esquerda, o visitante pode ter inventado.
        assertThat(criarConta(roteador, "198.51.100.1, 203.0.113.7")).isEqualTo(429);
    }

    /** Um pedido vazio: conta para o limite e, se passar, é recusado com 400, sem criar nada. */
    private int criarConta(Navegador navegador, String visitante) throws Exception {
        var pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + porta + "/conta"))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", visitante)
                .header("Cookie", "XSRF-TOKEN=" + navegador.cookie("XSRF-TOKEN"))
                .header("X-XSRF-TOKEN", navegador.cookie("XSRF-TOKEN"))
                .POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        try (var http = HttpClient.newHttpClient()) {
            return http.send(pedido, HttpResponse.BodyHandlers.ofString()).statusCode();
        }
    }
}
