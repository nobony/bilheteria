package io.github.nobony.bilheteria;

import jakarta.annotation.PostConstruct;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** A API não cria tabelas. Se o banco não estiver pronto, ela para antes de abrir a porta e diz o motivo. */
@Component
class ConferenciaDoBanco {

    private final JdbcClient jdbc;

    ConferenciaDoBanco(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @PostConstruct
    void conferir() {
        try {
            // A tabela reserva_temporaria nasceu na última migração. Uma migração nova que a API exija precisa mudar esta linha.
            jdbc.sql("select sessao.cancelada from evento, sala, assento, sessao, reserva, usuario, spring_session,"
                    + " spring_session_attributes, reserva_temporaria limit 0").query().listOfRows();
        } catch (DataAccessException e) {
            throw new IllegalStateException("""
                    O banco não está pronto para a API. Confira se ele está no ar, se as migrações já rodaram \
                    (perfil "migracao") e se DB_API_SENHA é a senha do papel bilheteria_api.""", e);
        }
    }
}
