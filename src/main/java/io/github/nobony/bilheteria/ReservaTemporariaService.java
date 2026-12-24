package io.github.nobony.bilheteria;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Cada pessoa tem no máximo uma reserva temporária: alguns lugares de uma sessão, por alguns minutos. */
@Service
class ReservaTemporariaService {

    record Guardada(long sessaoId, List<Long> assentoIds, int segundos) {}

    private final ReservaTemporariaRepository temporarias;
    private final Duration duracao;

    ReservaTemporariaService(ReservaTemporariaRepository temporarias,
            @Value("${bilheteria.reserva-temporaria.prazo}") Duration duracao) {
        this.temporarias = temporarias;
        this.duracao = duracao;
    }

    /**
     * Guarda todos os lugares pedidos, ou nenhum, e solta os que a pessoa tinha antes. Qualquer exceção desfaz
     * a transação, e a reserva temporária anterior fica como estava.
     */
    @Transactional
    Guardada guardar(long usuarioId, long sessaoId, Set<Long> assentoIds) {
        temporarias.esperarAVez(usuarioId);
        var prazo = temporarias.prazoPara(usuarioId, sessaoId, duracao);
        // Um comando por lugar, em ordem, parando no primeiro que falhar. Em um comando só, quem é recusado
        // continuaria segurando a linha do outro enquanto espera os demais, e os dois poderiam travar (decisão 14).
        for (long assentoId : new TreeSet<>(assentoIds)) {
            if (!temporarias.guardar(usuarioId, sessaoId, assentoId, prazo.venceEm())) {
                if (!temporarias.lugarAVenda(sessaoId, assentoId)) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sessão encerrada ou assento não encontrado");
                }
                throw new DuplicateKeyException("Lugar guardado por outra pessoa");
            }
        }
        // Em um comando separado: ele enxerga uma venda que terminou enquanto os comandos acima esperavam.
        if (temporarias.algumVendido(sessaoId, assentoIds)) {
            throw new DuplicateKeyException("Lugar já vendido");
        }
        // Só depois de ter os novos é que os antigos saem.
        temporarias.soltarOsOutros(usuarioId, sessaoId, assentoIds);
        // A resposta sai do que acabou de ser gravado. Consultar de novo poderia não achar nada: um administrador
        // pode tirar o evento de cartaz neste meio tempo.
        return new Guardada(sessaoId, List.copyOf(new TreeSet<>(assentoIds)), prazo.segundos());
    }

    @Transactional
    void soltar(long usuarioId) {
        temporarias.esperarAVez(usuarioId);
        temporarias.soltarTudo(usuarioId);
    }

    Optional<Guardada> buscar(long usuarioId) {
        var lugares = temporarias.buscar(usuarioId);
        if (lugares.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Guardada(lugares.getFirst().sessaoId(),
                lugares.stream().map(ReservaTemporariaRepository.LugarGuardado::assentoId).toList(),
                lugares.getFirst().segundos()));
    }
}
