package io.github.nobony.bilheteria;

import javax.sql.DataSource;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

/** Cria uma programação fictícia para os próximos 30 dias, logo depois das migrações. A API não tem permissão para isso. */
@Component
@Profile("migracao & demo")
class ProgramacaoDemo implements ApplicationRunner {

    private final DataSource banco;

    ProgramacaoDemo(DataSource banco) {
        this.banco = banco;
    }

    @Override
    public void run(ApplicationArguments args) {
        atualizar();
    }

    void atualizar() {
        var script = new ResourceDatabasePopulator(new ClassPathResource("demo.sql"));
        script.setSqlScriptEncoding("UTF-8");
        script.execute(banco);
    }
}
