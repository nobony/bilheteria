package io.github.nobony.bilheteria;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Quantos pedidos cada regra deixa passar, e em quanto tempo. Os valores ficam em application.properties. */
@ConfigurationProperties("bilheteria.limite")
record Limites(Regra loginPorEmail, Regra loginPorIp, Regra criarConta, Regra envios, Regra leituras) {

    record Regra(int maximo, Duration janela) {}
}
