package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import pt.ua.hipereats.adapters.out.identity.KeycloakProperties;

/**
 * The real decoder of the backend while Keycloak is down (HE-195). The 503 of
 * {@code UserControllerTest} relies on this: the decoder must not call the token bad (which would
 * be a 401 and log the person out) when it only could not fetch the keys of the realm.
 */
class KeycloakJwtDecoderTest {

    @Test
    @Requirement("HE-28")
    void whenTheKeysOfTheRealmCannotBeFetched_thenTheErrorIsNotABadToken() throws Exception {
        KeycloakProperties keycloakDown = new KeycloakProperties(
                URI.create("http://localhost:" + closedPort()), "hipereats", "hipereats-backend", null);
        JwtDecoder decoder = new SecurityConfiguration().jwtDecoder(keycloakDown, List.of());

        Throwable error = catchThrowable(() -> decoder.decode(signedToken(keycloakDown)));

        assertThat(error).isInstanceOf(JwtException.class).isNotInstanceOf(BadJwtException.class);
    }

    private static int closedPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static String signedToken(KeycloakProperties keycloak) throws JOSEException {
        RSAKey key = new RSAKeyGenerator(2048).keyID("realm-key").generate();
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(keycloak.issuer())
                .subject("sofia")
                .claim("email", "sofia@example.test")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .build();
        return encoder.encode(JwtEncoderParameters.from(
                        JwsHeader.with(SignatureAlgorithm.RS256)
                                .keyId("realm-key")
                                .build(),
                        claims))
                .getTokenValue();
    }
}
