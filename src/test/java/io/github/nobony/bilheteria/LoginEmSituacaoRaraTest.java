package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Login com COOKIE_SEGURO ligado e com o banco fora do ar. A busca da conta é simulada. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "COOKIE_SEGURO=true")
@ActiveProfiles("test")
class LoginEmSituacaoRaraTest {

    @Autowired
    PasswordEncoder senhas;

    @MockitoBean
    UsuarioRepository usuarios;

    @Value("${local.server.port}")
    int porta;

    @Test
    void comCookieSeguroOsDoisCookiesSaoSecure() throws Exception {
        var ana = new UsuarioLogado(1, "ana@exemplo.com", "Ana", senhas.encode(Navegador.SENHA));
        doReturn(ana).when(usuarios).loadUserByUsername(anyString());

        assertThat(cookie(pedir("/conta", ""), "XSRF-TOKEN=")).contains("Secure");
        assertThat(cookie(entrar(), "SESSION=")).contains("Secure");
    }

    @Test
    void bancoForaDoArNaoDizQueASenhaEstaErrada() throws Exception {
        doThrow(new CannotGetJdbcConnectionException("fora do ar")).when(usuarios).loadUserByUsername(anyString());

        assertThat(entrar().statusCode()).isEqualTo(503);
    }

    private HttpResponse<String> entrar() throws Exception {
        return pedir("/conta/entrar", "email=ana@exemplo.com&senha=" + Navegador.SENHA.replace(' ', '+'));
    }

    // O Navegador não serve aqui: como um de verdade, ele não envia um cookie "Secure" por http.
    private HttpResponse<String> pedir(String caminho, String formulario) throws Exception {
        var pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho));
        if (!formulario.isEmpty()) {
            pedido.header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Cookie", "XSRF-TOKEN=qualquer").header("X-XSRF-TOKEN", "qualquer")
                    .POST(HttpRequest.BodyPublishers.ofString(formulario));
        }
        try (var http = HttpClient.newHttpClient()) {
            return http.send(pedido.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private static String cookie(HttpResponse<String> resposta, String comeco) {
        return resposta.headers().allValues("Set-Cookie").stream()
                .filter(c -> c.startsWith(comeco)).findFirst().orElseThrow();
    }
}
