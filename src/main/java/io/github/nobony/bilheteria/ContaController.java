package io.github.nobony.bilheteria;

import java.nio.charset.StandardCharsets;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Cadastro e "quem sou eu". Entrar e sair ficam com o Spring Security: veja Seguranca. */
@RestController
class ContaController {

    private static final int SENHA_MINIMO = 12;
    // O bcrypt só usa os primeiros 72 bytes. Uma letra com acento ocupa dois.
    private static final int SENHA_MAXIMO_BYTES = 72;

    record NovaConta(
            @NotNull @Size(max = 100) @Pattern(regexp = UsuarioRepository.EMAIL) String email,
            @NotBlank @Size(max = 80) @Pattern(regexp = ReservaController.NOME) String nome,
            @NotNull String senha) {

        // O toString de um record mostra todos os campos. A senha não pode aparecer em um log.
        @Override
        public String toString() {
            return "NovaConta";
        }
    }

    /** "administrador" só serve para a tela mostrar o link da cabine. Quem protege /admin é Seguranca. */
    record Conta(String email, String nome, boolean administrador) {}

    private final UsuarioRepository usuarios;
    private final PasswordEncoder senhas;

    ContaController(UsuarioRepository usuarios, PasswordEncoder senhas) {
        this.usuarios = usuarios;
        this.senhas = senhas;
    }

    @PostMapping("/conta")
    @ResponseStatus(HttpStatus.CREATED)
    Conta criar(@Valid @RequestBody NovaConta pedido) {
        String senha = pedido.senha();
        if (senha.length() < SENHA_MINIMO || senha.getBytes(StandardCharsets.UTF_8).length > SENHA_MAXIMO_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A senha precisa ter pelo menos 12 caracteres e no máximo 72 bytes");
        }
        String nome = pedido.nome().strip();
        try {
            usuarios.criar(pedido.email(), nome, senhas.encode(senha));
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Já existe uma conta com este e-mail");
        }
        return new Conta(pedido.email(), nome, false);
    }

    /** 204 quer dizer que ninguém está conectado. Não é um erro: a tela pergunta isso a todo visitante. */
    @GetMapping("/conta")
    ResponseEntity<Conta> quemSou(@AuthenticationPrincipal UsuarioLogado usuario) {
        if (usuario == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(new Conta(usuario.getUsername(), usuario.nome(),
                usuarios.ehAdministrador(usuario.id())));
    }
}
