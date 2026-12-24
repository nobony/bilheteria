package io.github.nobony.bilheteria;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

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

    // Ao menos uma letra, e nenhum caractere invisível (Cc: controle, Cf: formatação, Cs: metade solta de um par).
    private static final String NOME =
            "[^\\p{L}\\p{Cc}\\p{Cf}\\p{Cs}]*\\p{L}[^\\p{Cc}\\p{Cf}\\p{Cs}]*";

    record NovaReserva(
            UUID codigo,
            @NotNull Long sessaoId,
            @NotNull @Size(min = 1, max = 6) Set<@NotNull Long> assentoIds,
            @NotBlank @Size(max = 80) @Pattern(regexp = NOME) String nomeCliente) {}

    record ReservaCriada(UUID codigo) {}

    record Ingresso(UUID codigo, String nomeCliente, String evento, String tipo, String cartaz, String classificacao,
            String sala, OffsetDateTime horario, int totalCentavos, List<String> assentos) {}

    private final ReservaRepository reservas;
    private final ReservaService service;

    ReservaController(ReservaRepository reservas, ReservaService service) {
        this.reservas = reservas;
        this.service = service;
    }

    @GetMapping("/sessoes/{sessaoId}/assentos")
    List<ReservaRepository.AssentoDaSessao> listar(@PathVariable("sessaoId") long sessaoId) {
        var assentos = reservas.listarAssentos(sessaoId);
        if (assentos.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sessão não encontrada");
        }
        return assentos;
    }

    // Com "produces", quem não aceita JSON recebe 406 antes da compra, e não depois de ela ser gravada.
    @PostMapping(path = "/reservas", produces = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    ReservaCriada reservar(@Valid @RequestBody NovaReserva pedido) {
        UUID codigo = Objects.requireNonNullElseGet(pedido.codigo(), UUID::randomUUID);
        try {
            service.reservar(codigo, pedido.sessaoId(), pedido.assentoIds(), pedido.nomeCliente().strip());
            return new ReservaCriada(codigo);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Assento já reservado para esta sessão");
        }
    }

    @GetMapping("/reservas/{codigo}")
    Ingresso buscar(@PathVariable("codigo") UUID codigo) {
        var linhas = reservas.buscarPorCodigo(codigo);
        if (linhas.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ingresso não encontrado");
        }
        var l = linhas.getFirst();
        return new Ingresso(l.codigo(), l.nomeCliente(), l.evento(), l.tipo(), l.cartaz(), l.classificacao(),
                l.sala(), l.horario(), linhas.stream().mapToInt(ReservaRepository.LinhaDoIngresso::precoCentavos).sum(),
                linhas.stream().map(ReservaRepository.LinhaDoIngresso::assento).toList());
    }
}
