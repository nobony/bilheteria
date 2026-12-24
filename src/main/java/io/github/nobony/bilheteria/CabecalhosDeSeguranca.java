package io.github.nobony.bilheteria;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Diz ao navegador para só aceitar scripts e estilos do próprio site, não abrir o site dentro de outro
 * e não guardar cópia dos ingressos, que têm o nome de quem comprou.
 */
@Component
class CabecalhosDeSeguranca extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse resposta, FilterChain cadeia)
            throws ServletException, IOException {
        resposta.setHeader("Content-Security-Policy",
                "default-src 'self'; base-uri 'none'; object-src 'none'; frame-ancestors 'none'; form-action 'self'");
        resposta.setHeader("X-Content-Type-Options", "nosniff");
        resposta.setHeader("Referrer-Policy", "same-origin");
        if (pedido.getRequestURI().startsWith("/reservas")) {
            resposta.setHeader("Cache-Control", "no-store");
        }
        cadeia.doFilter(pedido, resposta);
    }
}
