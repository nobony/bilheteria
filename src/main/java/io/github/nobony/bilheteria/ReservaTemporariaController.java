package io.github.nobony.bilheteria;

import java.util.Set;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Os lugares guardados de quem está conectado. Em Seguranca, rota que não está na lista exige login. */
@RestController
class ReservaTemporariaController {

    record PedidoDeGuarda(
            @NotNull Long sessaoId,
            @NotNull @Size(min = 1, max = 6) Set<@NotNull Long> assentoIds) {}

    private final ReservaTemporariaService temporarias;

    ReservaTemporariaController(ReservaTemporariaService temporarias) {
        this.temporarias = temporarias;
    }

    @PutMapping(path = "/reserva-temporaria", produces = "application/json")
    ReservaTemporariaService.Guardada guardar(@Valid @RequestBody PedidoDeGuarda pedido,
            @AuthenticationPrincipal UsuarioLogado usuario) {
        try {
            return temporarias.guardar(usuario.id(), pedido.sessaoId(), pedido.assentoIds());
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, ReservaController.LUGAR_OCUPADO);
        }
    }

    @GetMapping("/reserva-temporaria")
    ResponseEntity<ReservaTemporariaService.Guardada> buscar(@AuthenticationPrincipal UsuarioLogado usuario) {
        return temporarias.buscar(usuario.id())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @DeleteMapping("/reserva-temporaria")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void soltar(@AuthenticationPrincipal UsuarioLogado usuario) {
        temporarias.soltar(usuario.id());
    }
}
