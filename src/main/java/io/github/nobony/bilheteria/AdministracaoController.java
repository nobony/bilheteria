package io.github.nobony.bilheteria;

import java.time.LocalDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.OptBoolean;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cadastro de eventos, salas e sessões. Quem barra quem não é administrador é a regra de /admin/** em Seguranca.
 * Nada aqui apaga. O que não pode acontecer com um ingresso vendido é recusado pelo banco: veja a migração V5.
 */
@RestController
@RequestMapping("/admin")
class AdministracaoController {

    // Texto livre, sem caracteres invisíveis (Cc: controle, Cf: formatação, Cs: metade solta de um par).
    private static final String TEXTO = "[^\\p{Cc}\\p{Cf}\\p{Cs}]*";
    // O mesmo, com ao menos uma letra ou número: "1917" é nome de filme.
    private static final String NOME = "[^\\p{L}\\p{N}\\p{Cc}\\p{Cf}\\p{Cs}]*[\\p{L}\\p{N}]" + TEXTO;
    private static final String TIPO = "cinema|teatro";
    private static final int PRECO_MAXIMO = 100_000; // R$ 1.000,00

    record DadosDoEvento(
            @NotNull @Size(max = 80) @Pattern(regexp = NOME) String nome,
            @NotNull @Pattern(regexp = TIPO) String tipo,
            @NotNull @Size(max = 500) @Pattern(regexp = TEXTO) String sinopse,
            @NotNull @Size(max = 80) @Pattern(regexp = TEXTO) String credito,
            @NotNull @Min(1) @Max(600) Integer duracaoMin,
            @NotNull @Pattern(regexp = "L|10|12|14|16|18") String classificacao,
            @NotNull @Pattern(regexp = "branco|vermelho|preto") String cartazCor,
            @NotNull @Pattern(regexp = "pilha|disco|queda") String cartazComposicao) {}

    /** "versao" é a que a tela mostrava. Se outra pessoa mudou o evento depois disso, nada é gravado. */
    record MudancaDoEvento(@NotNull Integer versao, @NotNull @Valid DadosDoEvento dados) {}

    record Publicacao(@NotNull Integer versao, @NotNull Boolean publicado) {}

    record NovaSala(
            @NotNull @Size(max = 40) @Pattern(regexp = NOME) String nome,
            @NotNull @Pattern(regexp = TIPO) String tipo,
            @NotNull @Min(1) @Max(20) Integer fileiras,
            @NotNull @Min(1) @Max(20) Integer lugaresPorFileira) {}

    record Arquivamento(@NotNull Boolean arquivada) {}

    /** O horário vem como está no relógio de Brasília, sem fuso: "2026-12-30T20:00". */
    record NovaSessao(
            @NotNull Long eventoId,
            @NotNull Long salaId,
            @NotNull @JsonFormat(pattern = "uuuu-MM-dd'T'HH:mm", lenient = OptBoolean.FALSE)
            LocalDateTime horarioDeBrasilia,
            @NotNull @Min(0) @Max(PRECO_MAXIMO) Integer precoCentavos) {}

    record MudancaDePreco(@NotNull Integer versao, @NotNull @Min(0) @Max(PRECO_MAXIMO) Integer precoCentavos) {}

    record Criado(long id) {}

    private final AdministracaoRepository cadastro;
    private final AdministracaoService service;

    AdministracaoController(AdministracaoRepository cadastro, AdministracaoService service) {
        this.cadastro = cadastro;
        this.service = service;
    }

    @GetMapping("/eventos")
    List<AdministracaoRepository.Evento> eventos() {
        return cadastro.listarEventos();
    }

    @PostMapping("/eventos")
    @ResponseStatus(HttpStatus.CREATED)
    Criado criarEvento(@Valid @RequestBody DadosDoEvento pedido, @AuthenticationPrincipal UsuarioLogado quem) {
        return new Criado(service.criarEvento(quem.id(), pedido));
    }

    @PutMapping("/eventos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void mudarEvento(@PathVariable("id") long id, @Valid @RequestBody MudancaDoEvento pedido,
            @AuthenticationPrincipal UsuarioLogado quem) {
        service.mudarEvento(quem.id(), id, pedido.versao(), pedido.dados());
    }

    @PutMapping("/eventos/{id}/publicado")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void publicar(@PathVariable("id") long id, @Valid @RequestBody Publicacao pedido,
            @AuthenticationPrincipal UsuarioLogado quem) {
        service.publicar(quem.id(), id, pedido.versao(), pedido.publicado());
    }

    @GetMapping("/salas")
    List<AdministracaoRepository.Sala> salas() {
        return cadastro.listarSalas();
    }

    @PostMapping("/salas")
    @ResponseStatus(HttpStatus.CREATED)
    Criado criarSala(@Valid @RequestBody NovaSala pedido, @AuthenticationPrincipal UsuarioLogado quem) {
        return new Criado(service.criarSala(quem.id(), pedido));
    }

    @PutMapping("/salas/{id}/arquivada")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void arquivar(@PathVariable("id") long id, @Valid @RequestBody Arquivamento pedido,
            @AuthenticationPrincipal UsuarioLogado quem) {
        service.arquivarSala(quem.id(), id, pedido.arquivada());
    }

    @GetMapping("/sessoes")
    List<AdministracaoRepository.Sessao> sessoes() {
        return cadastro.listarSessoes();
    }

    @PostMapping("/sessoes")
    @ResponseStatus(HttpStatus.CREATED)
    Criado criarSessao(@Valid @RequestBody NovaSessao pedido, @AuthenticationPrincipal UsuarioLogado quem) {
        return new Criado(service.criarSessao(quem.id(), pedido));
    }

    @PutMapping("/sessoes/{id}/preco")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void mudarPreco(@PathVariable("id") long id, @Valid @RequestBody MudancaDePreco pedido,
            @AuthenticationPrincipal UsuarioLogado quem) {
        service.mudarPreco(quem.id(), id, pedido.versao(), pedido.precoCentavos());
    }

    /** Sem volta: para desfazer, cria-se outra sessão. Uma sessão vendida só é cancelada com "devolver=true". */
    @PostMapping("/sessoes/{id}/cancelar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancelarSessao(@PathVariable("id") long id,
            @RequestParam(name = "devolver", defaultValue = "false") boolean devolver,
            @AuthenticationPrincipal UsuarioLogado quem) {
        service.cancelarSessao(quem.id(), id, devolver);
    }
}
