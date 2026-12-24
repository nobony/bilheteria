package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
class ProgramacaoDemoTest {

    @Autowired
    DadosDeTeste dados;

    ProgramacaoDemo demo;

    @BeforeEach
    void preparar() {
        demo = new ProgramacaoDemo(dados.bancoDoDono);
    }

    @Test
    void rodarDuasVezesNaoDuplicaNada() {
        demo.atualizar();
        List<Long> primeira = contagens();
        demo.atualizar();

        assertThat(primeira).doesNotContain(0L);
        assertThat(contagens()).isEqualTo(primeira);
    }

    /** O playbook roda a demonstração a cada execução. O que um administrador mudou fica como ele deixou. */
    @Test
    void naoDesfazOQueOAdministradorMudou() {
        // Tudo isto é desfeito no fim, para não mudar a demonstração que os outros testes veem.
        var transacao = new TransactionTemplate(new DataSourceTransactionManager(dados.bancoDoDono));
        transacao.executeWithoutResult(estado -> {
            estado.setRollbackOnly();
            demo.atualizar();
            dados.alterar("update evento set nome = 'Outro título', duracao_min = 80 where cartaz = 'onibus'");
            dados.alterar("update evento set publicado = false where cartaz = 'seca'");
            dados.alterar("update sala set arquivada = true where nome = 'Palco Principal'");
            // Apaga os últimos dias, como se o playbook estivesse atrasado, para a demonstração ter o que criar.
            dados.alterar("delete from reserva where sessao_id in (select id from sessao where horario > now() + interval '20 days')");
            dados.alterar("delete from sessao where horario > now() + interval '20 days'");
            // O administrador cancelou uma sessão desses dias e, em outra sala e outro dia, criou uma dele.
            long cancelada = dados.contar("""
                    insert into sessao (evento_id, sala_id, horario, cancelada)
                    select e.id, s.id, ((now() at time zone 'America/Sao_Paulo')::date + 25 + time '18:30')
                           at time zone 'America/Sao_Paulo', true
                    from evento e, sala s where e.cartaz = 'onibus' and s.nome = 'Sala Vermelha' returning id""");
            long doAdministrador = dados.contar("""
                    insert into sessao (evento_id, sala_id, horario)
                    select e.id, s.id, ((now() at time zone 'America/Sao_Paulo')::date + 26 + time '16:30')
                           at time zone 'America/Sao_Paulo'
                    from evento e, sala s where e.cartaz = 'mergulho' and s.nome = 'Sala Branca' returning id""");

            demo.atualizar();

            assertThat(dados.contar("select count(*) from evento where cartaz = 'onibus' and nome = 'Outro título'")).isEqualTo(1);
            assertThat(dados.contar("select count(*) from evento where cartaz = 'seca' and publicado")).isZero();
            assertThat(novasDe("onibus")).as("evento em cartaz ganha sessões").isPositive();
            assertThat(novasDe("seca")).as("evento fora de cartaz não ganha").isZero();
            assertThat(novasDe("cadeira")).as("sala arquivada não recebe").isZero();
            assertThat(dados.contar("""
                    select count(*) from sessao s join sessao c on c.id = ? and s.sala_id = c.sala_id and s.horario = c.horario
                    """, cancelada)).as("sessão cancelada não renasce").isEqualTo(1);
            assertThat(dados.contar("select count(*) from reserva where sessao_id = ?", doAdministrador))
                    .as("não inventa público na sessão do administrador").isZero();
        });
    }

    private long novasDe(String cartaz) {
        return dados.contar("""
                select count(*) from sessao s join evento e on e.id = s.evento_id
                where e.cartaz = ? and not s.cancelada and s.horario > now() + interval '20 days'
                """, cartaz);
    }

    private List<Long> contagens() {
        return Stream.of("sala", "assento", "evento", "sessao", "reserva")
                .map(tabela -> dados.contar("select count(*) from " + tabela))
                .toList();
    }
}
