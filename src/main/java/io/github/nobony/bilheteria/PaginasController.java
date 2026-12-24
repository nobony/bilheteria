package io.github.nobony.bilheteria;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** As rotas das telas são resolvidas no navegador, então todas recebem o mesmo index.html. */
@Controller
class PaginasController {

    @GetMapping({"/evento/{id}", "/sessao/{id}", "/ingresso/{codigo}", "/ingressos", "/entrar", "/criar-conta"})
    String tela() {
        return "forward:/index.html";
    }
}
