package io.github.nobony.bilheteria;

import static java.net.URLEncoder.encode;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

/** Faz o que o navegador faz: guarda os cookies e devolve o código anti-CSRF no cabeçalho. Cada um é uma pessoa. */
class Navegador {

    static final String SENHA = "uma senha de teste";

    final String email = "teste-" + UUID.randomUUID() + "@exemplo.com";

    /** Traz o cookie XSRF-TOKEN, que só vem quando o navegador ainda não tem um. */
    final HttpResponse<String> primeiraResposta;

    private final CookieManager cookies = new CookieManager();
    private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();
    private final String endereco;

    Navegador(int porta) {
        endereco = "http://localhost:" + porta;
        primeiraResposta = abrir("/conta");
    }

    /** Alguém com conta criada e já conectado. */
    static Navegador conectado(int porta) {
        var navegador = new Navegador(porta);
        navegador.criarConta(navegador.email, SENHA);
        navegador.entrar(navegador.email, SENHA);
        return navegador;
    }

    HttpResponse<String> criarConta(String email, String senha) {
        return enviar("/conta", """
                {"email": "%s", "nome": "Ana", "senha": "%s"}""".formatted(email, senha));
    }

    HttpResponse<String> entrar(String email, String senha) {
        return pedir(novo("/conta/entrar").header("Content-Type", "application/x-www-form-urlencoded")
                .header("X-XSRF-TOKEN", cookie("XSRF-TOKEN"))
                .POST(HttpRequest.BodyPublishers.ofString(
                        "email=" + encode(email, UTF_8) + "&senha=" + encode(senha, UTF_8))));
    }

    HttpResponse<String> sair() {
        return enviar("/conta/sair", "");
    }

    HttpResponse<String> abrir(String caminho) {
        return pedir(novo(caminho));
    }

    HttpResponse<String> enviar(String caminho, String json) {
        return pedir(novo(caminho).header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", cookie("XSRF-TOKEN")).POST(HttpRequest.BodyPublishers.ofString(json)));
    }

    HttpResponse<String> mudar(String caminho, String json) {
        return pedir(novo(caminho).header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", cookie("XSRF-TOKEN")).PUT(HttpRequest.BodyPublishers.ofString(json)));
    }

    HttpResponse<String> enviarSemCsrf(String caminho, String json) {
        return pedir(novo(caminho).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)));
    }

    /** Vazio se o navegador não tem esse cookie. */
    String cookie(String nome) {
        return cookies.getCookieStore().getCookies().stream()
                .filter(c -> c.getName().equals(nome)).map(HttpCookie::getValue).findFirst().orElse("");
    }

    void trocarCookie(String nome, String valor) {
        cookies.getCookieStore().getCookies().stream()
                .filter(c -> c.getName().equals(nome)).forEach(c -> c.setValue(valor));
    }

    private HttpRequest.Builder novo(String caminho) {
        return HttpRequest.newBuilder(URI.create(endereco + caminho));
    }

    private HttpResponse<String> pedir(HttpRequest.Builder pedido) {
        try {
            return http.send(pedido.build(), HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
