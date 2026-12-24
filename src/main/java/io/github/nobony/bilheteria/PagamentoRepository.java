package io.github.nobony.bilheteria;

import java.util.Collection;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** O pagamento simulado (decisão 15): uma linha por compra, sem nenhum dado de cartão. */
@Repository
class PagamentoRepository {

    private final JdbcClient jdbc;

    PagamentoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** O valor é a soma dos preços gravados nas reservas, nunca um número que veio do pedido. */
    void cobrar(UUID codigo) {
        jdbc.sql("""
                insert into pagamento (codigo, usuario_id, valor_centavos)
                select codigo, usuario_id, sum(preco_centavos) from reserva
                where codigo = :codigo
                group by codigo, usuario_id
                """)
                .param("codigo", codigo)
                .update();
    }

    /** Quem já foi estornado fica como está. Compra sem pagamento não muda nada. */
    void estornar(Collection<UUID> codigos) {
        // "in ()" não é SQL válido.
        if (codigos.isEmpty()) {
            return;
        }
        jdbc.sql("update pagamento set estornado_em = now() where codigo in (:codigos) and estornado_em is null")
                .param("codigos", codigos)
                .update();
    }
}
