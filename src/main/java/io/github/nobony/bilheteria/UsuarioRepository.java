package io.github.nobony.bilheteria;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Repository;

/** Como UserDetailsService, é aqui que o Spring Security procura a conta na hora do login. */
@Repository
class UsuarioRepository implements UserDetailsService {

    /**
     * Letras sem acento, números e os sinais comuns. Aspas, crase e barra ficam de fora: o dono do banco copia
     * este texto para um comando no terminal. Não confere se o endereço existe.
     */
    static final String EMAIL = "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+";

    private final JdbcClient jdbc;

    UsuarioRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UsuarioLogado loadUserByUsername(String email) {
        if (!email.matches(EMAIL)) {
            throw new UsernameNotFoundException("E-mail fora do formato");
        }
        return jdbc.sql("select id, email, nome, senha_hash from usuario where lower(email) = lower(:email)")
                .param("email", email)
                .query((linha, numero) -> new UsuarioLogado(linha.getLong("id"), linha.getString("email"),
                        linha.getString("nome"), linha.getString("senha_hash")))
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("Conta não encontrada"));
    }

    /** O banco escolhe o papel, que é sempre "cliente". Se o e-mail já tem conta, lança DuplicateKeyException. */
    void criar(String email, String nome, String senhaHash) {
        jdbc.sql("insert into usuario (email, nome, senha_hash) values (:email, :nome, :senhaHash)")
                .param("email", email)
                .param("nome", nome)
                .param("senhaHash", senhaHash)
                .update();
    }

    boolean ehAdministrador(long id) {
        return jdbc.sql("select papel = 'administrador' from usuario where id = :id")
                .param("id", id)
                .query(Boolean.class)
                .optional()
                .orElse(false);
    }
}
