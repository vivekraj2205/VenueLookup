package com.venuelookup.users.config;

import java.util.Collection;
import java.util.List;

import tools.jackson.databind.ObjectMapper;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.http.ProblemDetail;

@Configuration
@EnableMethodSecurity
public class SecurityConfiguration {

	@Bean
	SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			JwtAuthenticationConverter jwtAuthenticationConverter,
			CorsConfigurationSource corsConfigurationSource,
			AuthenticationEntryPoint problemAuthenticationEntryPoint,
			AccessDeniedHandler problemAccessDeniedHandler,
			Environment environment) throws Exception {
		if (environment.acceptsProfiles(Profiles.of("pilot"))) {
			http.addFilterAfter(new PilotRequestGuard(java.time.Clock.systemUTC()), org.springframework.web.filter.CorsFilter.class);
			http.addFilterAfter(new PilotAuthThrottle(java.time.Clock.systemUTC()), PilotRequestGuard.class);
		}
		return http
				.csrf(AbstractHttpConfigurer::disable)
				.cors(cors -> cors.configurationSource(corsConfigurationSource))
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.exceptionHandling(exceptions -> exceptions
						.authenticationEntryPoint(problemAuthenticationEntryPoint)
						.accessDeniedHandler(problemAccessDeniedHandler))
				.authorizeHttpRequests(authorize -> {
					if (environment.acceptsProfiles(Profiles.of("pilot"))) {
						authorize.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").denyAll();
                        authorize.requestMatchers(HttpMethod.POST, "/api/v1/auth/recover").permitAll();
                        // The hosted pilot is discovery and enquiry only, not reservation processing.
                        authorize.requestMatchers("/api/v1/bookings", "/api/v1/bookings/**",
                                "/api/v1/owner/bookings", "/api/v1/owner/bookings/**",
                                "/api/v1/admin/bookings", "/api/v1/admin/bookings/**",
                                "/api/v1/venues/{id}/availability").denyAll();
					}
					authorize
						.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
						.requestMatchers("/api/v1/health", "/actuator/health").permitAll()
						.requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login").permitAll()
						.requestMatchers(HttpMethod.GET, "/api/v1/venues/**").permitAll()
						.requestMatchers(HttpMethod.GET, "/api/v1/images/**").permitAll()
						.requestMatchers(HttpMethod.HEAD, "/api/v1/images/**").permitAll()
						.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
						.anyRequest().authenticated();
				})
				.oauth2ResourceServer(resourceServer -> resourceServer
						.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
						.authenticationEntryPoint(problemAuthenticationEntryPoint))
				.build();
	}

	@Bean
	JwtAuthenticationConverter jwtAuthenticationConverter() {
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(this::authoritiesFromRoles);
		return converter;
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder(12);
	}

	@Bean
	CorsConfigurationSource corsConfigurationSource(CorsProperties properties) {
		CorsConfiguration cors = new CorsConfiguration();
		cors.setAllowedOrigins(properties.allowedOrigins());
		cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		cors.setAllowedHeaders(List.of("Authorization", "Content-Type"));
		cors.setExposedHeaders(List.of("WWW-Authenticate"));
		cors.setAllowCredentials(false);

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/api/**", cors);
		return source;
	}

	@Bean
	AuthenticationEntryPoint problemAuthenticationEntryPoint(ObjectMapper objectMapper) {
		return (request, response, exception) -> writeProblem(
				objectMapper, response, HttpStatus.UNAUTHORIZED, "Unauthorized", "Authentication is required");
	}

	@Bean
	AccessDeniedHandler problemAccessDeniedHandler(ObjectMapper objectMapper) {
		return (request, response, exception) -> writeProblem(
				objectMapper, response, HttpStatus.FORBIDDEN, "Forbidden", "You are not allowed to perform this action");
	}

	private Collection<GrantedAuthority> authoritiesFromRoles(Jwt jwt) {
		List<String> roles = jwt.getClaimAsStringList("roles");
		if (roles == null) {
			return List.of();
		}
		return roles.stream()
				.filter(role -> role.matches("CUSTOMER|OWNER|ADMIN"))
				.<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role))
				.toList();
	}

	private void writeProblem(
			ObjectMapper objectMapper,
			jakarta.servlet.http.HttpServletResponse response,
			HttpStatus status,
			String title,
			String detail) throws java.io.IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setTitle(title);
		problem.setProperty("errors", List.of());
		objectMapper.writeValue(response.getOutputStream(), problem);
	}
}
