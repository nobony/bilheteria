package io.github.nobony.bilheteria;

import java.util.Set;
import java.util.UUID;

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

    /** Ou o cliente fica com todos os assentos pedidos, ou com nenhum. Repetir o mesmo código não compra de novo. */
    @Transactional
    void reservar(UUID codigo, long sessaoId, Set<Long> assentoIds, String nomeCliente) {
        reservas.esperarAVez(codigo);
        if (!reservas.buscarPorCodigo(codigo).isEmpty()) {
            return;
        }
        int gravados = reservas.reservar(codigo, sessaoId, assentoIds, nomeCliente);
        if (gravados != assentoIds.size()) {
            // A exceção desfaz a transação, inclusive os assentos que chegaram a ser gravados.
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sessão encerrada ou assento não encontrado");
        }
    }
}
