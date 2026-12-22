package com.ticketflow.customerservice;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

public final class JwtTestSupport {

    public static final String ISSUER = "http://localhost:8180/realms/ticketflow";
    public static final String AUDIENCE = "ticketflow-api";

    private final RSAKey key;
    private final HttpServer server;

    private JwtTestSupport(RSAKey key, HttpServer server) {
        this.key = key;
        this.server = server;
    }

    public static JwtTestSupport start() {
        try {
            RSAKey key = new RSAKeyGenerator(2048)
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256)
                    .generate();
            JWKSet jwkSet = new JWKSet(key.toPublicJWK());
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/certs", exchange -> {
                byte[] body = jwkSet.toString().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            server.start();
            return new JwtTestSupport(key, server);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (JOSEException e) {
            throw new IllegalStateException("Could not generate test RSA key", e);
        }
    }

    public String jwkSetUri() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/certs";
    }

    public String validToken() {
        return validToken("CUSTOMER");
    }

    public String validToken(String... roles) {
        return token(Instant.now().plusSeconds(300), AUDIENCE, List.of(roles));
    }

    /** A token of a given account (sub) with its email, as Keycloak issues it. */
    public String tokenFor(String subject, String email, boolean emailVerified, String... roles) {
        return token(Instant.now().plusSeconds(300), AUDIENCE, List.of(roles), subject, email, emailVerified);
    }

    public String expiredToken() {
        return token(Instant.now().minusSeconds(300), AUDIENCE, List.of("CUSTOMER"));
    }

    public String wrongAudienceToken() {
        return token(Instant.now().plusSeconds(300), "other-api", List.of("CUSTOMER"));
    }

    public String noRolesToken() {
        return token(Instant.now().plusSeconds(300), AUDIENCE, List.of());
    }

    private String token(Instant expiration, String audience, List<String> roles) {
        return token(expiration, audience, roles, "test-user", null, false);
    }

    private String token(Instant expiration, String audience, List<String> roles,
                         String subject, String email, boolean emailVerified) {
        try {
            JWTClaimsSet.Builder builder = new JWTClaimsSet.Builder();
            if (email != null) {
                builder.claim("email", email).claim("email_verified", emailVerified);
            }
            JWTClaimsSet claims = builder
                    .issuer(ISSUER)
                    .subject(subject)
                    .audience(List.of(audience))
                    .issueTime(Date.from(Instant.now()))
                    .expirationTime(Date.from(expiration))
                    .claim("realm_access", Map.of("roles", roles))
                    .build();
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256)
                            .keyID(key.getKeyID())
                            .build(),
                    claims);
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Could not create test JWT", e);
        }
    }

    public void stop() {
        server.stop(0);
    }
}
