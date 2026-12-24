package io.github.nobony.bilheteria;

import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class ReservaService {

    private final ReservaRepository reservas;

    ReservaService(ReservaRepository reservas) {
        this.reservas = reservas;
    }

    /**
     * Ou o cliente fica com todos os assentos pedidos, ou com nenhum. Repetir o mesmo código não compra de novo.
     * precoVisto é o preço que a tela mostrava, ou null se quem compra não informou.
     */
    @Transactional
    void reservar(UUID codigo, long usuarioId, long sessaoId, Set<Long> assentoIds, String nomeCliente,
            Integer precoVisto) {
        reservas.esperarAVez(codigo);
        if (!reservas.buscarPorCodigo(codigo, usuarioId).isEmpty()) {
            return;
        }
        if (reservas.codigoEmUso(codigo)) {
            // A compra é de outra pessoa. O erro é o mesmo de um lugar ocupado, para a resposta não contar isso.
            throw new DuplicateKeyException("Código de outra compra");
        }
        int gravados = reservas.reservar(codigo, usuarioId, sessaoId, assentoIds, nomeCliente, precoVisto);
        if (gravados != assentoIds.size()) {
            // As duas exceções desfazem a transação, inclusive os assentos que chegaram a ser gravados.
            if (precoVisto != null && reservas.precoMudou(sessaoId, precoVisto)) {
                throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED,
                        "O preço desta sessão mudou. Confira o valor novo antes de comprar");
            }
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sessão encerrada ou assento não encontrado");
        }
    }
}
