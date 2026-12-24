package io.github.nobony.bilheteria;

import java.util.List;

import org.springframework.security.core.userdetails.User;

/**
 * Quem está conectado. O Spring Security guarda este objeto na tabela spring_session_attributes.
 * A classe User apaga o hash da senha depois do login, antes de guardar.
 * O papel não vem junto: ele é lido do banco a cada pedido de administração.
 */
class UsuarioLogado extends User {

    // O objeto fica gravado no banco. Com um número fixo, acrescentar um campo não invalida os logins existentes.
    private static final long serialVersionUID = 1;

    private final long id;
    private final String nome;

    UsuarioLogado(long id, String email, String nome, String senhaHash) {
        super(email, senhaHash, List.of());
        this.id = id;
        this.nome = nome;
    }

    long id() {
        return id;
    }

    String nome() {
        return nome;
    }
}
