package io.github.nobony.bilheteria;

import java.io.IOException;
import java.io.InputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputFilter;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.session.autoconfigure.DefaultCookieSerializerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.ConfigurableObjectInputStream;
import org.springframework.core.convert.ConversionService;
import org.springframework.core.convert.support.GenericConversionService;
import org.springframework.core.serializer.support.DeserializingConverter;
import org.springframework.core.serializer.support.SerializationFailedException;
import org.springframework.core.serializer.support.SerializingConverter;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/** Quem pode chamar o quê, login, logout, CSRF e cabeçalhos. */
@Configuration
@EnableConfigurationProperties(Limites.class)
class Seguranca {

    /** Telas, arquivos, a página da documentação e a verificação de saúde: abertos e fora do limite de pedidos. */
    static final String[] SEM_LIMITE = {"/", "/index.html", "/evento/*", "/sessao/*", "/ingresso/*", "/ingressos",
            "/entrar", "/criar-conta", "/cabine/**", "/assets/**", "/licencas/**", "/favicon.svg",
            "/swagger-ui.html", "/swagger-ui/**", "/actuator/health"};

    private static final String CSP = "default-src 'self'; base-uri 'none'; object-src 'none'; "
            + "frame-ancestors 'none'; form-action 'self'";

    /** Tudo o que existe dentro de um login gravado. O "!*" no fim recusa o resto. */
    private static final ObjectInputFilter CLASSES_DO_ACESSO = ObjectInputFilter.Config.createFilter(String.join(";",
            "maxbytes=10000",
            "io.github.nobony.bilheteria.UsuarioLogado",
            "org.springframework.security.core.context.SecurityContextImpl",
            "org.springframework.security.core.userdetails.User",
            "org.springframework.security.core.userdetails.User$AuthorityComparator",
            "org.springframework.security.core.authority.FactorGrantedAuthority",
            "org.springframework.security.authentication.AbstractAuthenticationToken",
            "org.springframework.security.authentication.UsernamePasswordAuthenticationToken",
            "org.springframework.security.web.authentication.WebAuthenticationDetails",
            "java.util.Collections$Unmodifiable*",
            "java.util.ArrayList",
            "java.util.TreeSet",
            "java.time.Instant",
            "java.time.Ser",
            "java.lang.Object",
            "!*"));

    private static final Logger log = LoggerFactory.getLogger(Seguranca.class);

    // O perfil "migracao" não abre a web, e sem ela não há o que proteger.
    @Bean
    @ConditionalOnWebApplication
    SecurityFilterChain regras(HttpSecurity http, UsuarioRepository usuarios,
            @Value("${server.servlet.session.cookie.secure}") boolean cookieSeguro, Limites limites) {
        // As telas leem o código anti-CSRF neste cookie e o devolvem no cabeçalho X-XSRF-TOKEN.
        // Outro site consegue fazer o navegador enviar o cookie, mas não consegue lê-lo para montar o cabeçalho.
        var csrf = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrf.setCookieCustomizer(cookie -> cookie.secure(cookieSeguro).sameSite("Strict"));
        var paginaDoSwagger = PathPatternRequestMatcher.withDefaults().matcher("/swagger-ui/**");

        return http
                // O que não está nesta lista exige login: uma rota esquecida nasce fechada.
                .authorizeHttpRequests(rotas -> rotas
                        .requestMatchers("/admin/**").access((quem, pedido) ->
                                new AuthorizationDecision(ehAdministrador(quem.get(), usuarios)))
                        .requestMatchers("/eventos", "/sessoes/**", "/conta", "/error", "/v3/api-docs/**").permitAll()
                        .requestMatchers(SEM_LIMITE).permitAll()
                        .anyRequest().authenticated())
                .formLogin(login -> login
                        .loginProcessingUrl("/conta/entrar")
                        .usernameParameter("email")
                        .passwordParameter("senha")
                        .successHandler((pedido, resposta, quem) -> resposta.setStatus(204))
                        .failureHandler((pedido, resposta, erro) -> {
                            // Este erro é de quem procura a conta, como o banco fora do ar. A senha pode estar certa.
                            if (erro instanceof InternalAuthenticationServiceException) {
                                explicar(resposta, HttpStatus.SERVICE_UNAVAILABLE, FalhasDoBanco.TENTE_DE_NOVO);
                            } else {
                                explicar(resposta, HttpStatus.UNAUTHORIZED, "E-mail ou senha não conferem");
                            }
                        }))
                .logout(sair -> sair
                        .logoutUrl("/conta/sair")
                        .logoutSuccessHandler((pedido, resposta, quem) -> resposta.setStatus(204)))
                .exceptionHandling(erros -> erros
                        .authenticationEntryPoint((pedido, resposta, erro) ->
                                explicar(resposta, HttpStatus.UNAUTHORIZED, "Entre na sua conta para continuar"))
                        .accessDeniedHandler((pedido, resposta, erro) ->
                                explicar(resposta, HttpStatus.FORBIDDEN, "Pedido não permitido")))
                .csrf(protecao -> protecao.spa().csrfTokenRepository(csrf))
                // Depois do CSRF e antes do login: veja LimiteDePedidos.
                .addFilterAfter(new LimiteDePedidos(limites, System::nanoTime), CsrfFilter.class)
                // Sem isto, cada visitante recusado com 401 ganharia uma linha em spring_session.
                .requestCache(cache -> cache.disable())
                // O Spring Security já manda "nosniff" e, em tudo o que não define outro valor, "no-store".
                .headers(cabecalhos -> cabecalhos
                        // A folha de estilo do Swagger traz imagens embutidas (data:). Só a página dele pode usá-las.
                        .addHeaderWriter((pedido, resposta) -> resposta.setHeader("Content-Security-Policy",
                                paginaDoSwagger.matches(pedido) ? CSP + "; img-src 'self' data:" : CSP))
                        .referrerPolicy(origem -> origem.policy(ReferrerPolicy.SAME_ORIGIN)))
                .build();
    }

    /**
     * Por padrão, o cookie leva o código do acesso em base64. Alguém poderia esconder ali um caractere nulo,
     * que o PostgreSQL recusa com erro. Sem o base64, o próprio Tomcat barra esse caractere.
     */
    @Bean
    DefaultCookieSerializerCustomizer cookieSemBase64() {
        return cookie -> cookie.setUseBase64Encoding(false);
    }

    /**
     * Como o acesso é gravado e lido do banco. É o padrão do Spring Session, menos em um ponto: um acesso que esta
     * versão não consegue ler vale como nenhum, e a pessoa entra de novo. O padrão daria erro 500 em todas as páginas.
     */
    @Bean
    ConversionService springSessionConversionService() {
        var leitor = new DeserializingConverter(Seguranca::lerAcesso);
        var conversor = new GenericConversionService();
        conversor.addConverter(Object.class, byte[].class, new SerializingConverter());
        conversor.addConverter(byte[].class, Object.class, bytes -> {
            try {
                return leitor.convert(bytes);
            } catch (SerializationFailedException e) {
                log.warn("Acesso ilegível para esta versão. A pessoa vai precisar entrar de novo", e);
                return null;
            }
        });
        return conversor;
    }

    /**
     * Ler um objeto Java gravado executa código das classes que estão nele. Quem conseguisse escrever em
     * spring_session_attributes escolheria essas classes. Por isso só passam as que fazem parte de um login.
     */
    private static Object lerAcesso(InputStream bytes) throws IOException {
        try (var objetos = new ConfigurableObjectInputStream(bytes, Seguranca.class.getClassLoader())) {
            objetos.setObjectInputFilter(CLASSES_DO_ACESSO);
            // Uma lista ou um texto também passam pelo filtro, mas não são um login e quebrariam todas as páginas.
            if (objetos.readObject() instanceof SecurityContext acesso && acesso.getAuthentication() != null
                    && acesso.getAuthentication().getPrincipal() instanceof UsuarioLogado) {
                return acesso;
            }
            throw new InvalidClassException("O que está gravado não é um login");
        } catch (ClassNotFoundException e) {
            throw new InvalidClassException("Classe desconhecida: " + e.getMessage());
        }
    }

    /** Hoje usa bcrypt. O nome do algoritmo vai no começo do hash, o que permite trocar no futuro. */
    @Bean
    PasswordEncoder senhas() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /** Pergunta ao banco a cada pedido: quem deixa de ser administrador perde o acesso na hora. */
    private static boolean ehAdministrador(Authentication quem, UsuarioRepository usuarios) {
        return quem != null && quem.getPrincipal() instanceof UsuarioLogado usuario
                && usuarios.ehAdministrador(usuario.id());
    }

    /** Mesmo formato dos outros erros da API. Aqui o pedido ainda não chegou a um controller. */
    static void explicar(HttpServletResponse resposta, HttpStatus status, String motivo) throws IOException {
        resposta.setStatus(status.value());
        resposta.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        resposta.setCharacterEncoding(StandardCharsets.UTF_8);
        resposta.getWriter().write("""
                {"title": "%s", "status": %d, "detail": "%s"}"""
                .formatted(status.getReasonPhrase(), status.value(), motivo));
    }
}
