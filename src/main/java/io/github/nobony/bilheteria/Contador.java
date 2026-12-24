package io.github.nobony.bilheteria;

import java.util.LinkedHashMap;
import java.util.function.LongSupplier;

/**
 * Conta pedidos por chave em janelas fixas, na memória. A janela de uma chave começa no primeiro pedido dela;
 * quando acaba, a contagem recomeça do zero. Cada regra de limite tem o seu contador.
 */
class Contador {

    private static final class Janela {
        final long fim;
        int pedidos;

        Janela(long fim) {
            this.fim = fim;
        }
    }

    // Como todas as janelas de um contador duram o mesmo, a ordem de entrada é também a ordem em que vencem.
    private final LinkedHashMap<String, Janela> janelas = new LinkedHashMap<>();

    private final int maximo;
    private final long duracao;
    private final int teto;
    private final LongSupplier relogio;

    /** O relógio conta nanossegundos, como System.nanoTime: acertar a hora do computador não mexe nele. */
    Contador(Limites.Regra regra, int teto, LongSupplier relogio) {
        this.maximo = regra.maximo();
        this.duracao = regra.janela().toNanos();
        this.teto = teto;
        this.relogio = relogio;
    }

    /**
     * Devolve 0 se o pedido pode passar, ou quantos segundos faltam para a janela acabar.
     * O "synchronized" deixa um pedido por vez aqui dentro: dois não leem o mesmo número antes de somar.
     */
    synchronized long contar(String chave) {
        long agora = relogio.getAsLong();
        // Descarta as janelas vencidas, que estão todas no começo.
        var antigas = janelas.values().iterator();
        while (antigas.hasNext() && antigas.next().fim - agora <= 0) {
            antigas.remove();
        }
        Janela janela = janelas.get(chave);
        if (janela == null) {
            // Cheio: sai a janela mais antiga. Assim a memória tem limite, e ninguém novo fica de fora.
            if (janelas.size() >= teto) {
                janelas.pollFirstEntry();
            }
            janela = new Janela(agora + duracao);
            janelas.put(chave, janela);
        }
        if (janela.pedidos >= maximo) {
            // Arredonda para cima: quem esperar esse tempo encontra a janela nova.
            return Math.ceilDiv(janela.fim - agora, 1_000_000_000L);
        }
        janela.pedidos++;
        return 0;
    }

    synchronized int chaves() {
        return janelas.size();
    }
}
