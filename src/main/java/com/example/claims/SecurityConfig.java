package com.example.claims;

import io.swagger.v3.oas.annotations.Operation;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Configuration
@SecurityScheme(name = "bearer", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
class SecurityConfig {
    @Bean
    SecretKey signingKey(@Value("${JWT_SECRET}") String secret) {
        if (secret.length() < 32) throw new IllegalArgumentException("JWT_SECRET needs 32+ characters");
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    @Bean
    JwtDecoder decoder(SecretKey key) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("claims-api"));
        return decoder;
    }

    @Bean
    JwtEncoder encoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    @Bean
    SecurityFilterChain api(HttpSecurity http) throws Exception {
        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.POST, "/token").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/claims").hasAuthority("SCOPE_submit")
                        .requestMatchers(HttpMethod.PUT, "/claims/*/decision").hasAuthority("SCOPE_review")
                        .requestMatchers(HttpMethod.GET, "/claims/*/history", "/reports/**")
                            .hasAuthority("SCOPE_audit")
                        .requestMatchers(HttpMethod.GET, "/claims/*")
                            .hasAnyAuthority("SCOPE_submit", "SCOPE_review", "SCOPE_audit")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(o -> o.jwt(j -> {})).build();
    }
}

@RestController
class TokenController {
    record Login(@NotBlank String username, @NotBlank @Size(max = 256) String password) {}
    private record Account(String password, String scope) {}
    private final Map<String, Account> accounts;
    private final JwtEncoder encoder;

    TokenController(JwtEncoder encoder, @Value("${SUBMIT_PASSWORD}") String submit,
                    @Value("${REVIEW_PASSWORD}") String review, @Value("${AUDIT_PASSWORD}") String audit) {
        this.encoder = encoder;
        accounts = Map.of("submitter", new Account(submit, "submit"),
                "reviewer", new Account(review, "review"), "auditor", new Account(audit, "audit"));
    }

    @Operation(summary = "Exchange local credentials for a 15-minute bearer token")
    @PostMapping("/token")
    ResponseEntity<Map<String, Object>> token(@RequestBody @Valid Login login) {
        Account account = accounts.get(login.username());
        if (account == null || !java.security.MessageDigest.isEqual(
                account.password().getBytes(StandardCharsets.UTF_8),
                login.password().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("claims-api").subject(login.username())
                .issuedAt(now).expiresAt(now.plusSeconds(900)).claim("scope", account.scope()).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("access_token", token, "expires_in", 900, "token_type", "Bearer"));
    }
}
