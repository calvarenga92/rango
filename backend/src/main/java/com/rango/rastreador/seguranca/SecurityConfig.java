package com.rango.rastreador.seguranca;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rango.rastreador.comum.ApiError;
import com.rango.rastreador.comum.RastreioFilter;
import com.rango.rastreador.redis.RedisSeguro;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final LimiteRequisicoesFilter limiteRequisicoesFilter;
    private final ObjectMapper json;
    private final String tokenMetricas;

    public SecurityConfig(JwtAuthFilter jwtAuthFilter, RedisSeguro redis, ObjectMapper json,
                          @Value("${app.limite.autenticado-por-minuto:120}") int limiteAutenticado,
                          @Value("${app.limite.anonimo-por-minuto:30}") int limiteAnonimo,
                          @Value("${app.metricas.token:}") String tokenMetricas) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.json = json;
        this.tokenMetricas = tokenMetricas;
        this.limiteRequisicoesFilter = new LimiteRequisicoesFilter(redis, json, limiteAutenticado, limiteAnonimo);
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(req -> req
                        .requestMatchers("/api/auth/**", "/api/saude").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .requestMatchers("/actuator/**").access((quem, contexto) ->
                                new AuthorizationDecision(podeLerMetricas(contexto.getRequest())))
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(this::naoAutenticado)
                        .accessDeniedHandler(this::acessoNegado))
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                // depois do JWT: o limite ja sabe se conta por usuario ou por IP
                .addFilterAfter(limiteRequisicoesFilter, JwtAuthFilter.class)
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.origens:http://localhost:5173}") List<String> origens) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origens);
        config.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setExposedHeaders(List.of("Retry-After", "X-RateLimit-Limit", "X-RateLimit-Remaining",
                "Idempotency-Replayed", "X-Cache", HttpHeaders.ETAG, HttpHeaders.LINK, "X-Total-Count",
                RastreioFilter.CABECALHO));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    /** Metrica mostra volume e rotas: so com o token proprio. Sem METRICAS_TOKEN a rota fica fechada. */
    private boolean podeLerMetricas(HttpServletRequest request) {
        String enviado = request.getHeader(HttpHeaders.AUTHORIZATION);
        return !tokenMetricas.isBlank() && enviado != null && MessageDigest.isEqual(
                ("Bearer " + tokenMetricas).getBytes(StandardCharsets.UTF_8), enviado.getBytes(StandardCharsets.UTF_8));
    }

    private void naoAutenticado(HttpServletRequest request,
                                HttpServletResponse response,
                                org.springframework.security.core.AuthenticationException ex)
            throws IOException {
        responderErro(response, HttpStatus.UNAUTHORIZED,
                "NAO_AUTENTICADO", "Autenticacao necessaria para acessar este recurso");
    }

    private void acessoNegado(HttpServletRequest request,
                              HttpServletResponse response,
                              org.springframework.security.access.AccessDeniedException ex)
            throws IOException {
        responderErro(response, HttpStatus.FORBIDDEN,
                "ACESSO_NEGADO", "Voce nao tem permissao para este recurso");
    }

    private void responderErro(HttpServletResponse response, HttpStatus status,
                               String codigo, String mensagem) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        json.writeValue(response.getWriter(), ApiError.de(codigo, mensagem));
    }
}
