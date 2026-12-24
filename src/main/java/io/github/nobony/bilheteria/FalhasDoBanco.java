package io.github.nobony.bilheteria;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Falhas passageiras do banco: disputa de travas (deadlock) e conexão que caiu ou não abriu.
 * Se a conexão cai no meio da compra, o Spring avisa com TransactionException, porque nem desfazer ele consegue.
 * A mensagem não diz que nada foi gravado: se a conexão caiu durante o COMMIT, não há como saber.
 */
@RestControllerAdvice
class FalhasDoBanco {

    static final String TENTE_DE_NOVO = "A bilheteria não conseguiu responder agora. Tente de novo";

    private static final Logger log = LoggerFactory.getLogger(FalhasDoBanco.class);

    @ExceptionHandler({
            PessimisticLockingFailureException.class,
            DataAccessResourceFailureException.class,
            TransactionException.class})
    ProblemDetail tentarDeNovo(Exception e) {
        log.warn("Falha passageira do banco", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, TENTE_DE_NOVO);
    }
}
