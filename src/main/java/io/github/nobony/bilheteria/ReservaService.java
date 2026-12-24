package io.github.nobony.bilheteria;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class ReservaService {

    // Sem limite, comprar e cancelar em laço enche o banco, porque cancelar não apaga (decisão 16).
    private static final int CANCELAMENTOS = 10;
    private static final Duration PERIODO = Duration.ofHours(24);

    private final ReservaRepository reservas;
    private final ReservaTemporariaService temporarias;

    private final PagamentoRepository pagamentos;
    private final ReservaTemporariaRepository filaDaPessoa;

    ReservaService(ReservaRepository reservas, ReservaTemporariaService temporarias, PagamentoRepository pagamentos,
            ReservaTemporariaRepository filaDaPessoa) {
        this.filaDaPessoa = filaDaPessoa;
        this.pagamentos = pagamentos;
        this.reservas = reservas;
        this.temporarias = temporarias;
    }

    /**
     * Ou o cliente fica com todos os assentos pedidos, ou com nenhum. Repetir o mesmo código não compra de novo.
     * precoVisto é o preço que a tela mostrava, ou null se quem compra não informou.
     * cartaoRecusa simula um cartão sem limite: nada é gravado, e o que a pessoa tinha guardado continua guardado.
     */
    @Transactional
    void reservar(UUID codigo, long usuarioId, long sessaoId, Set<Long> assentoIds, String nomeCliente,
            Integer precoVisto, boolean cartaoRecusa) {
        reservas.esperarAVez(codigo);
        if (!reservas.buscarPorCodigo(codigo, usuarioId).isEmpty()) {
            return;
        }
        if (reservas.codigoEmUso(codigo)) {
            // A compra é de outra pessoa. O erro é o mesmo de um lugar ocupado, para a resposta não contar isso.
            throw new DuplicateKeyException("Código de outra compra");
        }
        // Comprar passa primeiro por guardar, na mesma transação: quem não tinha guardado consegue se o lugar
        // estiver livre, e não passa na frente de quem guardou.
        temporarias.guardar(usuarioId, sessaoId, assentoIds);
        int gravados = reservas.reservar(codigo, usuarioId, sessaoId, assentoIds, nomeCliente, precoVisto);
        if (gravados != assentoIds.size()) {
            // As duas exceções desfazem a transação, inclusive os assentos que chegaram a ser gravados.
            if (precoVisto != null && reservas.precoMudou(sessaoId, precoVisto)) {
                throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED,
                        "O preço desta sessão mudou. Confira o valor novo antes de comprar");
            }
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sessão encerrada ou assento não encontrado");
        }
        // A cobrança vem depois de tudo conferido. A exceção desfaz a venda inteira, e a soltura abaixo não acontece.
        if (cartaoRecusa) {
            throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED,
                    "O cartão foi recusado: nada foi cobrado nem vendido. Troque de cartão e tente de novo");
        }
        pagamentos.cobrar(codigo);
        temporarias.soltar(usuarioId);
    }

    /**
     * Cancela a compra inteira e estorna o pagamento. Repetir não faz nada de novo.
     * Cada conta cancela até 10 compras em 24 horas.
     * A ordem das travas é sempre a mesma: código, pessoa, sessão, reservas, pagamento.
     */
    @Transactional
    void cancelar(UUID codigo, long usuarioId) {
        // A mesma fila da compra: dois cancelamentos do mesmo código passam um de cada vez.
        reservas.esperarAVez(codigo);
        // E a fila da pessoa, na mesma ordem da compra: pedidos ao mesmo tempo não passam juntos pelo limite.
        filaDaPessoa.esperarAVez(usuarioId);
        long sessaoId = reservas.sessaoDaCompra(codigo, usuarioId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ingresso não encontrado"));
        boolean aindaVaiAcontecer = reservas.travarSessao(sessaoId);
        // Consultado depois da trava: um administrador pode ter cancelado a sessão enquanto este pedido esperava.
        if (!reservas.temReservaValida(codigo)) {
            return;
        }
        if (!aindaVaiAcontecer) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A sessão já começou, e não dá mais para cancelar esta compra");
        }
        if (reservas.comprasCanceladas(usuarioId, PERIODO) >= CANCELAMENTOS) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Você já cancelou 10 compras nas últimas 24 horas. Esta compra continua valendo");
        }
        reservas.cancelarCompra(codigo);
        pagamentos.estornar(List.of(codigo));
    }
}
