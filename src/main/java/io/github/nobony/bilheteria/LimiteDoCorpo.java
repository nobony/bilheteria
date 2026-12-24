package io.github.nobony.bilheteria;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;

import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

/** Recusa corpos grandes antes de interpretar o JSON. Conta os bytes lidos, porque o tamanho pode não ser informado. */
@ControllerAdvice
class LimiteDoCorpo extends RequestBodyAdviceAdapter {

    private static final int LIMITE = 16 * 1024;

    @Override
    public boolean supports(MethodParameter parametro, Type tipo,
            Class<? extends HttpMessageConverter<?>> conversor) {
        return true;
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage pedido, MethodParameter parametro, Type tipo,
            Class<? extends HttpMessageConverter<?>> conversor) throws IOException {
        // Um byte além do limite já basta para saber que passou.
        byte[] corpo = pedido.getBody().readNBytes(LIMITE + 1);
        if (corpo.length > LIMITE) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "Pedido grande demais");
        }
        return new HttpInputMessage() {
            @Override
            public InputStream getBody() {
                return new ByteArrayInputStream(corpo);
            }

            @Override
            public HttpHeaders getHeaders() {
                return pedido.getHeaders();
            }
        };
    }
}
