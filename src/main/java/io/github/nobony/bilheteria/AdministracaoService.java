package io.github.nobony.bilheteria;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Set;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Cada método é uma transação: a mudança e a linha em registro_admin são gravadas juntas, ou nenhuma das duas.
 * DataIntegrityViolationException é o "não" de uma restrição do banco. Aqui ele vira uma explicação.
 */
@Service
@Transactional
class AdministracaoService {

    private static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");

    private final AdministracaoRepository cadastro;

    private final ReservaRepository reservas;
    private final PagamentoRepository pagamentos;

    AdministracaoService(AdministracaoRepository cadastro, ReservaRepository reservas, PagamentoRepository pagamentos) {
        this.reservas = reservas;
        this.pagamentos = pagamentos;
        this.cadastro = cadastro;
    }

    long criarEvento(long quem, AdministracaoController.DadosDoEvento dados) {
        long id = cadastro.criarEvento(dados);
        cadastro.registrar(quem, "criou o evento " + id + ": " + dados);
        return id;
    }

    void mudarEvento(long quem, long id, int versao, AdministracaoController.DadosDoEvento dados) {
        int mudados;
        try {
            mudados = cadastro.mudarEvento(id, versao, dados);
        } catch (DataIntegrityViolationException e) {
            throw recusar(HttpStatus.CONFLICT,
                    "Com esta duração, uma sessão deste evento terminaria depois do começo da próxima na mesma sala");
        }
        conferirVersao(mudados, cadastro.existeEvento(id));
        cadastro.registrar(quem, "mudou o evento " + id + ": " + dados);
    }

    void publicar(long quem, long id, int versao, boolean publicado) {
        conferirVersao(cadastro.publicar(id, versao, publicado), cadastro.existeEvento(id));
        cadastro.registrar(quem, (publicado ? "publicou o evento " : "tirou de cartaz o evento ") + id);
    }

    long criarSala(long quem, AdministracaoController.NovaSala dados) {
        try {
            long id = cadastro.criarSala(dados.nome().strip(), dados.tipo());
            cadastro.criarAssentos(id, dados.fileiras(), dados.lugaresPorFileira());
            cadastro.registrar(quem, "criou a sala " + id + ": " + dados);
            return id;
        } catch (DuplicateKeyException e) {
            throw recusar(HttpStatus.CONFLICT, "Já existe uma sala com este nome");
        }
    }

    void arquivarSala(long quem, long id, boolean arquivada) {
        if (cadastro.arquivarSala(id, arquivada) == 0) {
            throw naoEncontrado();
        }
        cadastro.registrar(quem, (arquivada ? "arquivou a sala " : "reabriu a sala ") + id);
    }

    long criarSessao(long quem, AdministracaoController.NovaSessao dados) {
        OffsetDateTime horario = dados.horarioDeBrasilia().atZone(BRASILIA).toOffsetDateTime();
        OffsetDateTime agora = OffsetDateTime.now(BRASILIA);
        if (!horario.isAfter(agora) || horario.isAfter(agora.plusYears(1))) {
            throw recusar(HttpStatus.BAD_REQUEST, "A sessão precisa começar no futuro e em até um ano");
        }
        try {
            long id = cadastro.criarSessao(dados.eventoId(), dados.salaId(), horario, dados.precoCentavos())
                    .orElseThrow(() -> recusar(HttpStatus.NOT_FOUND, "Evento não encontrado, ou sala arquivada"));
            cadastro.registrar(quem, "criou a sessão " + id + ": " + dados);
            return id;
        } catch (DataIntegrityViolationException e) {
            throw recusar(HttpStatus.CONFLICT, "A sala já está ocupada nesse horário, contando 15 minutos entre as sessões");
        }
    }

    void mudarPreco(long quem, long id, int versao, int precoCentavos) {
        conferirVersao(cadastro.mudarPreco(id, versao, precoCentavos), cadastro.existeSessao(id));
        cadastro.registrar(quem, "mudou o preço da sessão " + id + " para " + precoCentavos + " centavos");
    }

    /** Com "devolver", cancela antes os ingressos vendidos e estorna os pagamentos, tudo na mesma transação. */
    void cancelarSessao(long quem, long id, boolean devolver) {
        // A trava vem antes de olhar as reservas: nenhuma compra entra entre a devolução e o cancelamento.
        if (!cadastro.travarSessaoFutura(id)) {
            throw naoEncontrado();
        }
        String devolvidos = "";
        if (devolver) {
            var lugares = reservas.cancelarDaSessao(id);
            var compras = Set.copyOf(lugares);
            pagamentos.estornar(compras);
            devolvidos = ", devolvendo " + lugares.size() + " lugares de " + compras.size() + " compras";
        }
        try {
            cadastro.cancelarSessao(id);
        } catch (DataIntegrityViolationException e) {
            throw recusar(HttpStatus.CONFLICT, "Esta sessão já tem ingresso vendido. Cancele com devolução");
        }
        cadastro.registrar(quem, "cancelou a sessão " + id + devolvidos);
    }

    /** Nenhuma linha mudada quer dizer que ela não existe ou que alguém a mudou depois que a tela foi aberta. */
    private static void conferirVersao(int mudados, boolean existe) {
        if (mudados == 0) {
            throw existe ? recusar(HttpStatus.PRECONDITION_FAILED, "Outra pessoa mudou isto antes de você. Nada foi gravado")
                    : naoEncontrado();
        }
    }

    private static ResponseStatusException naoEncontrado() {
        return recusar(HttpStatus.NOT_FOUND, "Não encontrado");
    }

    private static ResponseStatusException recusar(HttpStatus status, String motivo) {
        return new ResponseStatusException(status, motivo);
    }
}
