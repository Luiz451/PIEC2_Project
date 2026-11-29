package com.sigg.fazendadigital.infraestructure;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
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

import java.util.List;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final SecurityFilter securityFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"mensagem\": \"Não autorizado. Faça login para acessar este recurso.\"}");
                        })
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"mensagem\": \"Acesso negado. Seu perfil não tem permissão para esta ação.\"}");
                        })
                )
                .authorizeHttpRequests(auth -> auth
                        // Libera preflight do CORS (necessário para o React) e rotas de erro/autenticação
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/register").permitAll()

                        // Regras RBAC - Módulo de Animais
                        .requestMatchers(HttpMethod.GET, "/api/v1/animals/**")
                        .hasAnyRole("ADMIN", "FAZENDEIRO", "OPERADOR", "VETERINARIO")
                        .requestMatchers(HttpMethod.POST, "/api/v1/animals/**")
                        .hasAnyRole("ADMIN", "FAZENDEIRO", "VETERINARIO")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/animals/**")
                        .hasAnyRole("ADMIN", "FAZENDEIRO", "VETERINARIO")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/animals/**")
                        .hasAnyRole("ADMIN", "FAZENDEIRO")

                        // Regras RBAC - Módulo de Ordenhas
                        .requestMatchers(HttpMethod.GET, "/api/v1/ordenhas/**")
                        .hasAnyRole("ADMIN", "FAZENDEIRO", "OPERADOR", "VETERINARIO")
                        .requestMatchers(HttpMethod.POST, "/api/v1/ordenhas/**")
                        .hasAnyRole("ADMIN", "FAZENDEIRO", "OPERADOR")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/ordenhas/**")
                        .hasAnyRole("ADMIN", "FAZENDEIRO", "OPERADOR")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/ordenhas/**")
                        .hasAnyRole("ADMIN", "FAZENDEIRO")

                        // Qualquer outra rota exige apenas estar autenticado
                        .anyRequest().authenticated()
                )
                .addFilterBefore(securityFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of("*"));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}