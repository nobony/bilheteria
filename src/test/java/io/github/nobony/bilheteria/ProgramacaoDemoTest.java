package io.github.nobony.bilheteria;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@Import(DadosDeTeste.class)
class ProgramacaoDemoTest {

    @Autowired
    DadosDeTeste dados;

    @Test
    void rodarDuasVezesNaoDuplicaNada() {
        var demo = new ProgramacaoDemo(dados.bancoDoDono);

        demo.atualizar();
        List<Long> primeira = contagens();
        demo.atualizar();

        assertThat(primeira).doesNotContain(0L);
        assertThat(contagens()).isEqualTo(primeira);
    }

    private List<Long> contagens() {
        return Stream.of("sala", "assento", "evento", "sessao", "reserva")
                .map(tabela -> dados.contar("select count(*) from " + tabela))
                .toList();
    }
}
