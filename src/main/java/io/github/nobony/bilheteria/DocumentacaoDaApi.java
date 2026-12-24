package io.github.nobony.bilheteria;

import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.servers.Server;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * O que o springdoc não descobre sozinho: o texto de cada rota, o que ela exige e os erros que devolve.
 * Fica tudo aqui, para os controllers continuarem curtos. Rota nova precisa de uma linha em ROTAS,
 * e DocumentacaoDaApiTest falha se faltar.
 */
@Configuration
@ConditionalOnWebApplication
class DocumentacaoDaApi {

    private enum Exige { NADA, LOGIN, ADMINISTRADOR }

    /** "erros" são só os próprios da rota. Os que valem para várias são acrescentados em completar(). */
    private record Rota(Exige exige, String resumo, Map<String, String> erros) {
        Rota(Exige exige, String resumo) {
            this(exige, resumo, Map.of());
        }
    }

    private static final String SEM_SESSAO = "Sessão encerrada ou assento não encontrado";
    private static final String OCUPADO = "Algum dos lugares já foi vendido ou está guardado por outra pessoa";
    private static final String NAO_EXISTE = "Não existe, já passou ou foi cancelado";
    private static final String MUDOU = "Outra pessoa mudou isto antes de você; nada foi gravado";

    private static final Map<String, String> EXEMPLOS = Map.of(
            "nome", "Ana", "nomeCliente", "Ana", "email", "ana@exemplo.com", "pagamento", "aprova",
            "tipo", "cinema", "sinopse", "Uma frase sobre a história", "credito", "Direção de Ana",
            "classificacao", "12", "cartazCor", "vermelho", "cartazComposicao", "pilha");

    private static final String SO_JSON = "O cabeçalho Accept não aceita JSON; nada é gravado";

    private static final Map<String, Rota> ROTAS = Map.ofEntries(
            Map.entry("GET /eventos", new Rota(Exige.NADA, "Lista os eventos publicados que ainda têm sessão")),
            Map.entry("GET /sessoes", new Rota(Exige.NADA, "Lista as próximas sessões")),
            Map.entry("GET /sessoes/{sessaoId}/assentos", new Rota(Exige.NADA, "Lista os lugares de uma sessão",
                    Map.of("404", "Sessão não encontrada"))),
            Map.entry("GET /conta", new Rota(Exige.NADA, "Diz quem está conectado; 204 se ninguém")),
            Map.entry("POST /conta", new Rota(Exige.NADA, "Cria uma conta de cliente",
                    Map.of("409", "Já existe uma conta com este e-mail"))),
            Map.entry("POST /conta/entrar", new Rota(Exige.NADA, "Entra na conta",
                    Map.of("401", "E-mail ou senha não conferem"))),
            Map.entry("POST /conta/sair", new Rota(Exige.NADA, "Sai da conta")),
            Map.entry("PUT /reserva-temporaria", new Rota(Exige.LOGIN, "Guarda de 1 a 6 lugares por um tempo",
                    Map.of("404", SEM_SESSAO, "406", SO_JSON, "409", OCUPADO))),
            Map.entry("GET /reserva-temporaria", new Rota(Exige.LOGIN, "Diz o que está guardado; 204 se nada")),
            Map.entry("DELETE /reserva-temporaria", new Rota(Exige.LOGIN, "Solta os lugares guardados")),
            Map.entry("POST /reservas", new Rota(Exige.LOGIN, "Compra de 1 a 6 lugares, com pagamento simulado",
                    Map.of("402", "O pagamento simulado foi recusado", "404", SEM_SESSAO, "406", SO_JSON,
                            "409", OCUPADO, "412", "O preço mudou desde que a pessoa o viu"))),
            Map.entry("GET /reservas", new Rota(Exige.LOGIN, "Lista os ingressos de quem está conectado")),
            Map.entry("GET /reservas/{codigo}", new Rota(Exige.LOGIN, "Mostra um ingresso de quem está conectado",
                    Map.of("404", "Ingresso não encontrado"))),
            Map.entry("POST /reservas/{codigo}/cancelamento", new Rota(Exige.LOGIN, "Cancela a compra inteira",
                    Map.of("404", "Ingresso não encontrado", "409", "A sessão já começou",
                            "429", "Já cancelou 10 compras em 24 horas, ou fez pedidos demais"))),
            Map.entry("GET /admin/eventos", new Rota(Exige.ADMINISTRADOR, "Lista todos os eventos")),
            Map.entry("POST /admin/eventos", new Rota(Exige.ADMINISTRADOR, "Cria um evento, fora de cartaz")),
            Map.entry("PUT /admin/eventos/{id}", new Rota(Exige.ADMINISTRADOR, "Muda um evento",
                    Map.of("404", NAO_EXISTE, "409", "A duração nova faria sessões se sobreporem", "412", MUDOU))),
            Map.entry("PUT /admin/eventos/{id}/publicado", new Rota(Exige.ADMINISTRADOR,
                    "Publica um evento ou o tira de cartaz", Map.of("404", NAO_EXISTE, "412", MUDOU))),
            Map.entry("GET /admin/salas", new Rota(Exige.ADMINISTRADOR, "Lista as salas")),
            Map.entry("POST /admin/salas", new Rota(Exige.ADMINISTRADOR, "Cria uma sala com os seus lugares",
                    Map.of("409", "Já existe uma sala com este nome"))),
            Map.entry("PUT /admin/salas/{id}/arquivada", new Rota(Exige.ADMINISTRADOR, "Arquiva ou reabre uma sala",
                    Map.of("404", NAO_EXISTE))),
            Map.entry("GET /admin/sessoes", new Rota(Exige.ADMINISTRADOR, "Lista as sessões")),
            Map.entry("POST /admin/sessoes", new Rota(Exige.ADMINISTRADOR, "Cria uma sessão",
                    Map.of("404", "Evento não encontrado, ou sala arquivada",
                            "409", "A sala já está ocupada nesse horário"))),
            Map.entry("PUT /admin/sessoes/{id}/preco", new Rota(Exige.ADMINISTRADOR, "Muda o preço de uma sessão",
                    Map.of("404", NAO_EXISTE, "412", MUDOU))),
            Map.entry("POST /admin/sessoes/{id}/cancelar", new Rota(Exige.ADMINISTRADOR, "Cancela uma sessão",
                    Map.of("404", NAO_EXISTE, "409", "Há ingresso vendido: cancele com devolver=true"))));

    /** Sem um exemplo, a página inventa um texto embaralhado para cada campo que tem "pattern". */
    private static void darExemplos(Schema<?> esquema) {
        if (esquema.getProperties() == null) {
            return;
        }
        esquema.getProperties().forEach((campo, valor) -> {
            if (valor.getPattern() != null && EXEMPLOS.containsKey(campo)) {
                valor.setExample(EXEMPLOS.get(campo));
            }
        });
    }

    private static Schema<?> esquemaDoErro() {
        return new ObjectSchema()
                .description("O formato dos erros da API (ProblemDetail, RFC 9457)")
                .addProperty("title", new StringSchema())
                .addProperty("status", new IntegerSchema())
                .addProperty("detail", new StringSchema().description("O motivo, para mostrar a quem usa"))
                .addProperty("instance", new StringSchema());
    }

    @Bean
    OpenAPI contrato() {
        return new OpenAPI()
                .info(new Info().title("Bilheteria").version("1").description("""
                        Venda de ingressos de cinema e teatro. Projeto de estudo: nada é cobrado.
                        O login fica em um cookie, e todo POST, PUT e DELETE leva o código anti-CSRF do cookie
                        XSRF-TOKEN no cabeçalho X-XSRF-TOKEN. Nesta página, o "Try it out" já o envia.
                        Para as rotas com login, use antes POST /conta/entrar."""))
                // Endereço fixo. Sem isto, o springdoc o montaria com o cabeçalho Host, escrito por quem pede.
                .servers(List.of(new Server().url("/")));
    }

    @Bean
    OpenApiCustomizer rotas() {
        return api -> {
            // Aqui, e não em contrato(): o springdoc descarta o esquema que ainda não tem quem aponte para ele.
            api.getComponents().addSchemas("Erro", esquemaDoErro());
            api.getComponents().getSchemas().values().forEach(DocumentacaoDaApi::darExemplos);
            // Entrar e sair são do Spring Security: não há controller de onde o springdoc os tire.
            var formulario = new ObjectSchema()
                    .addProperty("email", new StringSchema())
                    .addProperty("senha", new StringSchema().format("password"))
                    .required(List.of("email", "senha"));
            api.path("/conta/entrar", new PathItem().post(new Operation()
                    .requestBody(new RequestBody().required(true).content(new Content().addMediaType(
                            "application/x-www-form-urlencoded", new MediaType().schema(formulario))))
                    .responses(semCorpo())));
            api.path("/conta/sair", new PathItem().post(new Operation().responses(semCorpo())));

            api.getPaths().forEach((caminho, item) -> item.readOperationsMap().forEach((metodo, operacao) -> {
                var rota = ROTAS.get(metodo + " " + caminho);
                if (rota != null) {
                    completar(caminho, metodo, operacao, rota);
                }
            }));
        };
    }

    private static ApiResponses semCorpo() {
        return new ApiResponses().addApiResponse("204", new ApiResponse().description("Feito"));
    }

    private static void completar(String caminho, PathItem.HttpMethod metodo, Operation operacao, Rota rota) {
        boolean envio = metodo != PathItem.HttpMethod.GET;
        String login = switch (rota.exige()) {
            case NADA -> "";
            case LOGIN -> "login";
            case ADMINISTRADOR -> "login de administrador";
        };
        String csrf = envio ? "código anti-CSRF" : "";
        String exige = String.join(" e ", List.of(login, csrf).stream().filter(t -> !t.isEmpty()).toList());

        operacao.summary(rota.resumo())
                .description("Exige: " + (exige.isEmpty() ? "nada" : exige) + ".")
                .tags(List.of(assunto(caminho)));

        if (caminho.equals("/conta") && !envio || caminho.equals("/reserva-temporaria") && !envio) {
            operacao.getResponses().addApiResponse("204", new ApiResponse().description("Não há o que devolver"));
        }
        // Entrar é do Spring Security: outro tipo de conteúdo dá 401, e o 400 e o 413 não são ProblemDetail.
        boolean entrar = caminho.equals("/conta/entrar");
        if (entrar) {
            operacao.getResponses()
                    .addApiResponse("400", new ApiResponse().description("Formulário mal codificado"))
                    .addApiResponse("413", new ApiResponse().description("Corpo acima de 16 KB"));
        }
        if (!entrar && (operacao.getRequestBody() != null || operacao.getParameters() != null)) {
            erro(operacao, "400", "Pedido fora da regra: campo, número ou código inválido");
        }
        if (!entrar && operacao.getRequestBody() != null) {
            erro(operacao, "413", "Corpo acima de 16 KB");
            erro(operacao, "415", "Tipo de conteúdo que a rota não aceita");
        }
        if (rota.exige() != Exige.NADA) {
            erro(operacao, "401", "Falta entrar, ou o acesso venceu");
        }
        if (envio || rota.exige() == Exige.ADMINISTRADOR) {
            erro(operacao, "403", "Falta o código anti-CSRF, ou a conta não é de administrador");
        }
        // Sair não entra no limite de pedidos.
        if (!caminho.equals("/conta/sair")) {
            erro(operacao, "429", "Pedidos demais em pouco tempo; Retry-After diz quantos segundos esperar");
        }
        erro(operacao, "503", "O banco não respondeu");
        rota.erros().forEach((status, motivo) -> erro(operacao, status, motivo));
    }

    private static void erro(Operation operacao, String status, String motivo) {
        operacao.getResponses().addApiResponse(status, new ApiResponse().description(motivo)
                .content(new Content().addMediaType("application/problem+json",
                        new MediaType().schema(new Schema<>().$ref("#/components/schemas/Erro")))));
    }

    private static String assunto(String caminho) {
        if (caminho.startsWith("/admin")) {
            return "Administração";
        }
        if (caminho.startsWith("/conta")) {
            return "Conta";
        }
        if (caminho.startsWith("/reserva-temporaria")) {
            return "Lugares guardados";
        }
        return caminho.startsWith("/reservas") ? "Ingressos" : "Programação";
    }
}
