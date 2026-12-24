package io.github.nobony.bilheteria;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
    static final String NOME =
            "[^\\p{L}\\p{Cc}\\p{Cf}\\p{Cs}]*\\p{L}[^\\p{Cc}\\p{Cf}\\p{Cs}]*";

    static final String LUGAR_OCUPADO = "Assento já reservado para esta sessão";

    record NovaReserva(
            UUID codigo,
            @NotNull Long sessaoId,
            @NotNull @Size(min = 1, max = 6) Set<@NotNull Long> assentoIds,
            @NotBlank @Size(max = 80) @Pattern(regexp = NOME) String nomeCliente,
            Integer precoCentavos,
            // Simulação: não há dado de cartão. Sem o campo, como nas abas abertas antes dele, o cartão aprova.
            @Pattern(regexp = "aprova|recusa") String pagamento) {}

    record ReservaCriada(UUID codigo) {}

    record Ingresso(UUID codigo, String nomeCliente, String evento, String tipo, String cartaz, String cartazCor,
            String cartazComposicao, String classificacao, String sala, OffsetDateTime horario,
            int totalCentavos, List<String> assentos, OffsetDateTime compradoEm, Pago pago,
            OffsetDateTime canceladoEm, OffsetDateTime estornadoEm, boolean sessaoCancelada) {}

    /** Nulo no ingresso de uma compra sem pagamento registrado. */
    record Pago(int valorCentavos, OffsetDateTime quando) {}

    private final ReservaRepository reservas;
    private final ReservaService service;

    ReservaController(ReservaRepository reservas, ReservaService service) {
        this.reservas = reservas;
        this.service = service;
    }

    @GetMapping("/sessoes/{sessaoId}/assentos")
    List<ReservaRepository.AssentoDaSessao> listar(@PathVariable("sessaoId") long sessaoId,
            @AuthenticationPrincipal UsuarioLogado usuario) {
        // A rota é pública: sem login, o usuário chega nulo.
        var assentos = reservas.listarAssentos(sessaoId, usuario == null ? null : usuario.id());
        if (assentos.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sessão não encontrada");
        }
        return assentos;
    }

    // Com "produces", quem não aceita JSON recebe 406 antes da compra, e não depois de ela ser gravada.
    @PostMapping(path = "/reservas", produces = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    ReservaCriada reservar(@Valid @RequestBody NovaReserva pedido, @AuthenticationPrincipal UsuarioLogado usuario) {
        UUID codigo = Objects.requireNonNullElseGet(pedido.codigo(), UUID::randomUUID);
        try {
            service.reservar(codigo, usuario.id(), pedido.sessaoId(), pedido.assentoIds(),
                    pedido.nomeCliente().strip(), pedido.precoCentavos(), "recusa".equals(pedido.pagamento()));
            return new ReservaCriada(codigo);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, LUGAR_OCUPADO);
        }
    }

    @PostMapping("/reservas/{codigo}/cancelamento")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancelar(@PathVariable("codigo") UUID codigo, @AuthenticationPrincipal UsuarioLogado usuario) {
        service.cancelar(codigo, usuario.id());
    }

    @GetMapping("/reservas")
    List<Ingresso> meusIngressos(@AuthenticationPrincipal UsuarioLogado usuario) {
        // O LinkedHashMap mantém a ordem em que as compras vieram do banco.
        var porCompra = reservas.buscarDoUsuario(usuario.id()).stream().collect(Collectors.groupingBy(
                ReservaRepository.LinhaDoIngresso::codigo, LinkedHashMap::new, Collectors.toList()));
        return porCompra.values().stream().map(ReservaController::ingresso).toList();
    }

    @GetMapping("/reservas/{codigo}")
    Ingresso buscar(@PathVariable("codigo") UUID codigo, @AuthenticationPrincipal UsuarioLogado usuario) {
        var linhas = reservas.buscarPorCodigo(codigo, usuario.id());
        if (linhas.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ingresso não encontrado");
        }
        return ingresso(linhas);
    }

    /** Junta as linhas de uma compra, uma por lugar, em um ingresso. */
    private static Ingresso ingresso(List<ReservaRepository.LinhaDoIngresso> linhas) {
        var l = linhas.getFirst();
        return new Ingresso(l.codigo(), l.nomeCliente(), l.evento(), l.tipo(), l.cartaz(), l.cartazCor(),
                l.cartazComposicao(), l.classificacao(), l.sala(), l.horario(),
                linhas.stream().mapToInt(ReservaRepository.LinhaDoIngresso::precoCentavos).sum(),
                linhas.stream().map(ReservaRepository.LinhaDoIngresso::assento).toList(),
                l.compradoEm(), l.pagoEm() == null ? null : new Pago(l.valorPagoCentavos(), l.pagoEm()),
                l.canceladoEm(), l.estornadoEm(), l.sessaoCancelada());
    }
}
