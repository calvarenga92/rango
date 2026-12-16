package com.rango.rastreador.comum;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;

/** Contrato gerado do codigo: rota que muda aqui muda na documentacao, sem arquivo a parte para esquecer. */
@Configuration
class OpenApiConfig {

    private static final String JWT = "jwt";

    @Bean
    OpenAPI contrato() {
        Components componentes = new Components().addSecuritySchemes(JWT, new SecurityScheme()
                .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"));
        ModelConverters.getInstance().read(ApiError.class).forEach(componentes::addSchemas);
        return new OpenAPI()
                .info(new Info().title("Rango API").version("1")
                        .description("Rastreador de pedidos de delivery. Entre em /api/auth/login, copie o token e "
                                + "use o botão Authorize. Todo erro responde no formato ApiError, e o campo codigo é o contrato."))
                // relativo: atras do proxy do Render a API se enxerga em http e a tela chamaria o endereco errado
                .servers(List.of(new Server().url("/")))
                .components(componentes)
                .addSecurityItem(new SecurityRequirement().addList(JWT));
    }

    /** Os erros de @Erros, mais 401 (rota com token) e 429, que valem para todas as que tem @Erros. */
    @Bean
    OperationCustomizer errosDoContrato() {
        return (operacao, metodo) -> {
            Erros erros = metodo.getMethodAnnotation(Erros.class);
            if (erros == null) {
                return operacao; // /api/saude: aberta e sem limite
            }
            for (int status : erros.value()) {
                documentar(operacao, status);
            }
            if (operacao.getSecurity() == null) {
                documentar(operacao, 401);
            }
            documentar(operacao, 429);
            return operacao;
        };
    }

    private static void documentar(Operation operacao, int status) {
        operacao.getResponses().addApiResponse(String.valueOf(status), new ApiResponse()
                .description(HttpStatus.valueOf(status).getReasonPhrase())
                .content(new Content().addMediaType("application/json", new MediaType()
                        .schema(new Schema<>().$ref("#/components/schemas/ApiError")))));
    }
}
