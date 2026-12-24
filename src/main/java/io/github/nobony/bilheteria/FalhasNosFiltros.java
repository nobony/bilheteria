package io.github.nobony.bilheteria;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * O acesso é lido do banco antes de o pedido chegar a um controller e gravado depois, onde FalhasDoBanco não alcança.
 * Este filtro fica por fora de todos e entrega a ela as falhas que acontecem nesse caminho.
 */
@Component
@ConditionalOnWebApplication
@Order(Ordered.HIGHEST_PRECEDENCE)
class FalhasNosFiltros extends OncePerRequestFilter {

    private final HandlerExceptionResolver tratadores;

    FalhasNosFiltros(@Qualifier("handlerExceptionResolver") HandlerExceptionResolver tratadores) {
        this.tratadores = tratadores;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse resposta, FilterChain cadeia)
            throws ServletException, IOException {
        try {
            cadeia.doFilter(pedido, resposta);
        } catch (RuntimeException | ServletException e) {
            // Se a falha acontece ao enviar a resposta, o Spring MVC a embrulha em uma ServletException.
            Throwable causa = e instanceof ServletException ? e.getCause() : e;
            boolean doBanco = causa instanceof DataAccessException || causa instanceof TransactionException;
            if (!doBanco || resposta.isCommitted()) {
                throw e;
            }
            // Joga fora o pedaço de resposta que já estava escrito. Sem isto, sairiam dois JSON grudados.
            resposta.resetBuffer();
            // Se nada em FalhasDoBanco trata este erro, ele segue e vira 500.
            if (tratadores.resolveException(pedido, resposta, null, (Exception) causa) == null) {
                throw e;
            }
        }
    }
}
