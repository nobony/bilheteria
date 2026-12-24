package io.github.nobony.bilheteria;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.LongSupplier;
import java.util.stream.Stream;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limite de pedidos. Fica na cadeia do Spring Security, depois da conferência de CSRF (outro site não gasta a cota
 * de ninguém) e antes de o login conferir a senha. Seguranca cria o filtro: ele não é um @Component de propósito,
 * senão o Spring Boot o registraria uma segunda vez, fora da cadeia.
 */
class LimiteDePedidos extends OncePerRequestFilter {

    /** Teto de chaves por regra. */
    static final int TETO = 10_000;

    // Os mesmos comparadores que o Spring Security usa: o que é login para ele é login aqui.
    private static final PathPatternRequestMatcher.Builder ROTA = PathPatternRequestMatcher.withDefaults();
    private static final RequestMatcher ENTRAR = ROTA.matcher(HttpMethod.POST, "/conta/entrar");
    private static final RequestMatcher CRIAR_CONTA = ROTA.matcher(HttpMethod.POST, "/conta");

    /**
     * Telas, arquivos, a verificação de saúde e sair da conta: quem gastou a cota ainda precisa conseguir sair.
     * Tudo o que não está aqui cai em alguma regra.
     */
    private static final RequestMatcher SEM_LIMITE = new OrRequestMatcher(Stream.concat(
            Arrays.stream(Seguranca.SEM_LIMITE).<RequestMatcher>flatMap(caminho -> Stream.of(
                    ROTA.matcher(HttpMethod.GET, caminho), ROTA.matcher(HttpMethod.HEAD, caminho))),
            Stream.of(ROTA.matcher(HttpMethod.POST, "/conta/sair")))
            .toList());

    private final Contador loginPorEmail;
    private final Contador loginPorIp;
    private final Contador criarConta;
    private final Contador envios;
    private final Contador leituras;

    LimiteDePedidos(Limites limites, LongSupplier relogio) {
        loginPorEmail = new Contador(limites.loginPorEmail(), TETO, relogio);
        loginPorIp = new Contador(limites.loginPorIp(), TETO, relogio);
        criarConta = new Contador(limites.criarConta(), TETO, relogio);
        envios = new Contador(limites.envios(), TETO, relogio);
        leituras = new Contador(limites.leituras(), TETO, relogio);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest pedido) {
        return SEM_LIMITE.matches(pedido);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse resposta, FilterChain cadeia)
            throws ServletException, IOException {
        long segundos = segundosDeEspera(pedido);
        if (segundos == 0) {
            cadeia.doFilter(pedido, resposta);
            return;
        }
        resposta.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(segundos));
        String espera = segundos == 1 ? "1 segundo"
                : segundos <= 90 ? segundos + " segundos" : Math.ceilDiv(segundos, 60) + " minutos";
        Seguranca.explicar(resposta, HttpStatus.TOO_MANY_REQUESTS,
                "Muitos pedidos em pouco tempo. Espere " + espera + " e tente de novo");
    }

    /** Escolhe a regra do pedido e conta. */
    private long segundosDeEspera(HttpServletRequest pedido) {
        // O endereço de quem abriu a conexão. Cabeçalhos como X-Forwarded-For são escritos por quem pede.
        String ip = pedido.getRemoteAddr();
        if (ENTRAR.matches(pedido)) {
            // O endereço vem primeiro: quem já passou do limite dele não cria chaves novas de e-mail.
            long espera = loginPorIp.contar(ip);
            return espera > 0 ? espera : loginPorEmail.contar(ip + " " + chaveDoEmail(pedido.getParameter("email")));
        }
        if (CRIAR_CONTA.matches(pedido)) {
            return criarConta.contar(ip);
        }
        Authentication quem = SecurityContextHolder.getContext().getAuthentication();
        boolean envio = switch (pedido.getMethod()) {
            case "POST", "PUT", "DELETE", "PATCH" -> true;
            default -> false;
        };
        if (quem != null && quem.getPrincipal() instanceof UsuarioLogado usuario) {
            return (envio ? envios : leituras).contar("conta " + usuario.id());
        }
        return leituras.contar(ip);
    }

    /**
     * O login tira os espaços das pontas com trim() e o banco compara sem diferenciar maiúsculas. A chave faz o
     * mesmo. O corte em 100 caracteres, o máximo de um e-mail daqui, impede chaves gigantes.
     */
    static String chaveDoEmail(String email) {
        if (email == null) {
            return "";
        }
        String limpo = email.trim().toLowerCase(Locale.ROOT);
        return limpo.substring(0, Math.min(limpo.length(), 100));
    }
}
