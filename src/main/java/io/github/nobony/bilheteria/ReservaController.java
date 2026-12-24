package io.github.nobony.bilheteria;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class ReservaController {

    record NovaReserva(@NotNull Long sessaoId, @NotNull Long assentoId, @NotBlank String nomeCliente) {}

    record ReservaCriada(long id) {}

    private final ReservaRepository reservas;

    ReservaController(ReservaRepository reservas) {
        this.reservas = reservas;
    }

    @GetMapping("/sessoes/{sessaoId}/assentos")
    List<ReservaRepository.AssentoDaSessao> listar(@PathVariable("sessaoId") long sessaoId) {
        return reservas.listarAssentos(sessaoId);
    }

    @PostMapping("/reservas")
    @ResponseStatus(HttpStatus.CREATED)
    ReservaCriada reservar(@Valid @RequestBody NovaReserva pedido) {
        try {
            return reservas.reservar(pedido.sessaoId(), pedido.assentoId(), pedido.nomeCliente())
                    .map(ReservaCriada::new)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Sessão ou assento não encontrado"));
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Assento já reservado para esta sessão");
        }
    }
}
