package io.github.nobony.bilheteria;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CatalogoController {

    private final CatalogoRepository catalogo;

    CatalogoController(CatalogoRepository catalogo) {
        this.catalogo = catalogo;
    }

    @GetMapping("/eventos")
    List<CatalogoRepository.Evento> eventos() {
        return catalogo.listarEventos();
    }

    @GetMapping("/sessoes")
    List<CatalogoRepository.Sessao> sessoes() {
        return catalogo.listarSessoes();
    }
}
