package io.github.nobony.bilheteria;

import javax.sql.DataSource;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Mantém uma programação fictícia para os próximos dias. Só existe com o perfil "demo" ligado. */
@Configuration
@EnableScheduling
@Profile("demo")
class ProgramacaoDemo {

    private final DataSource banco;

    ProgramacaoDemo(DataSource banco) {
        this.banco = banco;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "0 5 0 * * *", zone = "America/Sao_Paulo")
    void atualizar() {
        var script = new ResourceDatabasePopulator(new ClassPathResource("demo.sql"));
        script.setSqlScriptEncoding("UTF-8");
        script.execute(banco);
    }
}
