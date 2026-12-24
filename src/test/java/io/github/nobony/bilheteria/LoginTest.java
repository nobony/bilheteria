package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ObjectInputStream;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.SerializationUtils;

/** Cadastro, login e logout com servidor, cookies e banco de verdade. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
@ExtendWith(OutputCaptureExtension.class)
class LoginTest {

    @Autowired
    DadosDeTeste dados;

    /** Entra no banco com o papel da API, e não com o do dono. */
    @Autowired
    JdbcClient api;

    @Value("${local.server.port}")
    int porta;

    Navegador ana;

    @BeforeEach
    void abrirONavegador() {
        ana = new Navegador(porta);
    }

    @Test
    void criarContaEntrarESair() {
        assertThat(ana.criarConta(ana.email, Navegador.SENHA).statusCode()).isEqualTo(201);
        assertThat(ana.abrir("/conta").statusCode()).as("criar a conta não conecta").isEqualTo(204);

        assertThat(ana.entrar(ana.email, Navegador.SENHA).statusCode()).isEqualTo(204);
        assertThat(ana.abrir("/conta").body()).contains(ana.email, "Ana");

        String acesso = ana.cookie("SESSION");
        assertThat(ana.sair().statusCode()).isEqualTo(204);
        assertThat(ana.abrir("/reservas").statusCode()).isEqualTo(401);

        // Quem copiou o cookie antes também perde o acesso.
        var outro = Navegador.conectado(porta);
        outro.trocarCookie("SESSION", acesso);
        assertThat(outro.abrir("/reservas").statusCode()).isEqualTo(401);
    }

    @Test
    void senhaErradaEContaInexistenteRespondemIgual() {
        ana.criarConta(ana.email, Navegador.SENHA);

        var senhaErrada = ana.entrar(ana.email, "outra senha qualquer");
        var contaInexistente = ana.entrar("ninguem-" + ana.email, Navegador.SENHA);

        assertThat(senhaErrada.statusCode()).isEqualTo(401);
        assertThat(contaInexistente.statusCode()).isEqualTo(401);
        assertThat(contaInexistente.body()).isEqualTo(senhaErrada.body());
        assertThat(ana.abrir("/reservas").statusCode()).isEqualTo(401);
    }

    @Test
    void oCodigoDoAcessoMudaACadaLogin() {
        ana.criarConta(ana.email, Navegador.SENHA);
        ana.entrar(ana.email, Navegador.SENHA);
        String antes = ana.cookie("SESSION");

        ana.entrar(ana.email, Navegador.SENHA);

        assertThat(ana.cookie("SESSION")).isNotEmpty().isNotEqualTo(antes);
    }

    @Test
    void osCookiesNaoVaoParaOutrosSitesEOScriptNaoLeOAcesso() {
        ana.criarConta(ana.email, Navegador.SENHA);

        assertThat(ana.entrar(ana.email, Navegador.SENHA).headers().allValues("Set-Cookie"))
                .filteredOn(cookie -> cookie.startsWith("SESSION="))
                .singleElement().asString().contains("HttpOnly", "SameSite=Strict");
        assertThat(ana.primeiraResposta.headers().allValues("Set-Cookie"))
                .singleElement().asString().startsWith("XSRF-TOKEN=").contains("SameSite=Strict")
                // As telas precisam ler este. Com HttpOnly, nenhum envio funcionaria.
                .doesNotContain("HttpOnly");
    }

    @Test
    void umEmailTemUmaContaSoMesmoComMaiusculas() {
        ana.criarConta(ana.email, Navegador.SENHA);

        assertThat(ana.criarConta(ana.email.toUpperCase(), Navegador.SENHA).statusCode()).isEqualTo(409);
        assertThat(ana.entrar(ana.email.toUpperCase(), Navegador.SENHA).statusCode()).isEqualTo(204);
    }

    @Test
    void cadastrosSimultaneosCriamUmaContaSo() throws Exception {
        int pedidos = 10;
        var largada = new CyclicBarrier(pedidos);
        List<Callable<Integer>> cadastros = IntStream.range(0, pedidos).<Callable<Integer>>mapToObj(i -> () -> {
            var navegador = new Navegador(porta);
            String email = i % 2 == 0 ? ana.email : ana.email.toUpperCase();
            largada.await();
            return navegador.criarConta(email, Navegador.SENHA).statusCode();
        }).toList();

        try (var threads = Executors.newFixedThreadPool(pedidos)) {
            var respostas = threads.invokeAll(cadastros).stream().map(r -> r.resultNow()).toList();
            assertThat(respostas).containsOnly(201, 409).containsOnlyOnce(201);
        }
        assertThat(contasDaAna()).isEqualTo(1);
    }

    // A última tem 37 letras, mas ocupa 74 bytes. O bcrypt usa 72.
    @ParameterizedTest
    @ValueSource(strings = {"", "onze letras", "ááááááááááááááááááááááááááááááááááááá"})
    void senhaForaDaRegraERecusada(String senha) {
        assertThat(ana.criarConta(ana.email, senha).statusCode()).isEqualTo(400);
        assertThat(contasDaAna()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "sem-arroba", "@exemplo.com", "a b@exemplo.com", "a@b@exemplo.com", "a\\u0000@exemplo.com",
            "x'or'1'='1@exemplo.com", "a$(id)@exemplo.com", "a`id`@exemplo.com", "a\\\\@exemplo.com", "a\\\"@exemplo.com"})
    void emailForaDoFormatoERecusado(String email) {
        assertThat(ana.criarConta(email, Navegador.SENHA).statusCode()).isEqualTo(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ana.souza+cinema@", "ana_souza-2@", "100%ana@"})
    void emailComumEAceito(String comeco) {
        assertThat(ana.criarConta(comeco + ana.email.replace("@", "."), Navegador.SENHA).statusCode()).isEqualTo(201);
    }

    @Test
    void loginComLixoRespondeComoSenhaErrada() {
        assertThat(ana.entrar("a\0@exemplo.com", "x").statusCode()).isEqualTo(401);
        assertThat(ana.entrar("", "").statusCode()).isEqualTo(401);
    }

    @Test
    void aSenhaNaoApareceNoLogNemNaResposta(CapturedOutput log) {
        String curta = "segredo-123";
        assertThat(ana.criarConta(ana.email, curta).body()).doesNotContain(curta);
        assertThat(ana.criarConta("sem-arroba", "segredo-1234567").body()).doesNotContain("segredo");
        ana.criarConta(ana.email, "segredo-1234567");
        ana.criarConta(ana.email, "segredo-1234567");
        ana.entrar(ana.email, "segredo-1234567");

        assertThat(new ContaController.NovaConta(ana.email, "Ana", "segredo-1234567").toString())
                .doesNotContain("segredo");
        assertThat(log.getAll()).doesNotContain("segredo-");
    }

    @Test
    void semOCodigoAntiCsrfNadaEFeito() {
        var bruno = Navegador.conectado(porta);

        assertThat(bruno.enviarSemCsrf("/reservas", "{}").statusCode()).isEqualTo(403);
        assertThat(bruno.enviarSemCsrf("/conta", "{}").statusCode()).isEqualTo(403);
        assertThat(bruno.enviarSemCsrf("/conta/entrar", "").statusCode()).isEqualTo(403);
        assertThat(bruno.enviarSemCsrf("/conta/sair", "").statusCode()).isEqualTo(403);
        assertThat(bruno.abrir("/reservas").statusCode()).as("continua conectado").isEqualTo(200);
    }

    @Test
    void visitanteNaoOcupaEspacoNoBanco() {
        long antes = dados.contar("select count(*) from spring_session");

        ana.abrir("/sessoes");
        ana.abrir("/reservas");
        ana.entrar(ana.email, "senha de quem não tem conta");

        assertThat(ana.cookie("SESSION")).isEmpty();
        assertThat(dados.contar("select count(*) from spring_session")).isLessThanOrEqualTo(antes);
    }

    // O primeiro valor é um caractere nulo, que o PostgreSQL não aceita. Com o cookie em base64, ele dava erro 500.
    @ParameterizedTest
    @ValueSource(strings = {"\0", "' or 1=1 --", "não existe"})
    void cookieInventadoNaoEntraNemQuebra(String acesso) {
        var bruno = Navegador.conectado(porta);
        bruno.trocarCookie("SESSION", Base64.getEncoder().encodeToString(acesso.getBytes()));

        assertThat(bruno.abrir("/reservas").statusCode()).isEqualTo(401);
    }

    @Test
    void oAcessoVenceSemUso() {
        var bruno = Navegador.conectado(porta);
        dados.alterar("update spring_session set last_access_time = last_access_time - 31 * 60 * 1000, "
                + "expiry_time = expiry_time - 31 * 60 * 1000 where principal_name = ?", bruno.email);

        assertThat(bruno.abrir("/reservas").statusCode()).isEqualTo(401);
    }

    @Test
    void acessoQueEstaVersaoNaoLePedeLoginDeNovo() {
        var bruno = Navegador.conectado(porta);
        dados.alterar("""
                update spring_session_attributes set attribute_bytes = 'lixo'
                where session_primary_id = (select primary_id from spring_session where principal_name = ?)
                """, bruno.email);

        assertThat(bruno.abrir("/sessoes").statusCode()).isEqualTo(200);
        assertThat(bruno.abrir("/reservas").statusCode()).isEqualTo(401);
        assertThat(bruno.entrar(bruno.email, Navegador.SENHA).statusCode()).isEqualTo(204);
        assertThat(bruno.abrir("/reservas").statusCode()).isEqualTo(200);
    }

    /** Estas instruções rodam durante a leitura, como nos ataques de desserialização. */
    static class Armadilha implements Serializable {

        static boolean disparou;

        private void readObject(ObjectInputStream bytes) {
            disparou = true;
        }
    }

    @Test
    void objetoEstranhoNoLugarDoAcessoNaoEExecutado() {
        var bruno = Navegador.conectado(porta);
        trocarAcesso(bruno, new Armadilha());

        assertThat(bruno.abrir("/reservas").statusCode()).isEqualTo(401);
        assertThat(Armadilha.disparou).isFalse();
    }

    /** São classes da lista permitida, mas não são um login. */
    static List<Object> naoSaoLogin() {
        return List.of("texto", new ArrayList<>(), new SecurityContextImpl(),
                new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated("ana", null, List.of())));
    }

    @ParameterizedTest
    @MethodSource("naoSaoLogin")
    void objetoPermitidoQueNaoELoginValeComoNenhumAcesso(Object objeto) {
        var bruno = Navegador.conectado(porta);
        trocarAcesso(bruno, objeto);

        assertThat(bruno.abrir("/eventos").statusCode()).isEqualTo(200);
        assertThat(bruno.abrir("/reservas").statusCode()).isEqualTo(401);
    }

    /** Um limite conhecido, da decisão 8. Se um dia este teste falhar, a decisão precisa mudar junto. */
    @Test
    void quemInvadeAApiConsegueSePassarPorUmAdministradorQueJaExiste() {
        // O administrador criou a conta, foi promovido e nunca entrou.
        ana.criarConta(ana.email, Navegador.SENHA);
        dados.alterar("update usuario set papel = 'administrador' where email = ?", ana.email);
        var invasor = Navegador.conectado(porta);
        assertThat(invasor.abrir("/admin/eventos").statusCode()).isEqualTo(403);

        // Só com o papel da API: lê quem é administrador e troca o conteúdo do próprio acesso.
        long id = api.sql("select id from usuario where papel = 'administrador' and email = ?")
                .param(ana.email).query(Long.class).single();
        var falso = new UsuarioLogado(id, ana.email, "Ana", "");
        var login = new SecurityContextImpl(
                UsernamePasswordAuthenticationToken.authenticated(falso, null, falso.getAuthorities()));
        api.sql(TROCAR_ACESSO).params(SerializationUtils.serialize(login), invasor.email).update();

        assertThat(invasor.abrir("/admin/eventos").statusCode()).isEqualTo(200);
    }

    private static final String TROCAR_ACESSO = """
            update spring_session_attributes set attribute_bytes = ?
            where session_primary_id = (select primary_id from spring_session where principal_name = ?)
            """;

    private void trocarAcesso(Navegador quem, Object objeto) {
        dados.alterar(TROCAR_ACESSO, SerializationUtils.serialize(objeto), quem.email);
    }

    @Test
    void formularioDeLoginGrandeDemaisERecusado() {
        assertThat(ana.entrar(ana.email, "x".repeat(17 * 1024)).statusCode()).isEqualTo(413);
    }

    @Test
    void soAdministradorPassaDeAdmin() {
        assertThat(ana.abrir("/admin/eventos").statusCode()).isEqualTo(401);
        var bruno = Navegador.conectado(porta);
        assertThat(bruno.abrir("/admin/eventos").statusCode()).isEqualTo(403);

        // Vale na hora, sem entrar de novo.
        dados.alterar("update usuario set papel = 'administrador' where email = ?", bruno.email);
        assertThat(bruno.abrir("/admin/eventos").statusCode()).isEqualTo(200);
        assertThat(bruno.abrir("/conta").body()).contains("\"administrador\":true");

        dados.alterar("update usuario set papel = 'cliente' where email = ?", bruno.email);
        assertThat(bruno.abrir("/admin/eventos").statusCode()).isEqualTo(403);
        assertThat(bruno.abrir("/conta").body()).contains("\"administrador\":false");
    }

    private long contasDaAna() {
        return dados.contar("select count(*) from usuario where lower(email) = lower(?)", ana.email);
    }
}
