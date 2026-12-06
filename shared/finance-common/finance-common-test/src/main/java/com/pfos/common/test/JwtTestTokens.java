package com.pfos.common.test;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.Algorithm;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;

public final class JwtTestTokens implements AutoCloseable {

    private final ECKey ecKey;
    private final HttpServer jwksServer;

    public JwtTestTokens() {
        try {
            this.ecKey = new ECKeyGenerator(Curve.P_256).keyID("test-es256-key").generate();
            byte[] jwksBytes = new JWKSet(ecKey.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            this.jwksServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            this.jwksServer.createContext("/.well-known/jwks.json", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, jwksBytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(jwksBytes);
                }
            });
            this.jwksServer.start();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to initialize JwtTestTokens", ex);
        }
    }

    public String jwksUri() {
        return "http://127.0.0.1:" + jwksServer.getAddress().getPort() + "/.well-known/jwks.json";
    }

    public String mintEs256(String subject, String issuer, List<String> audience, Instant expiresAt) {
        try {
            Instant now = Instant.now();
            Instant issuedAt = expiresAt.isBefore(now) ? expiresAt.minusSeconds(60) : now;
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .subject(subject)
                    .issuer(issuer)
                    .audience(audience)
                    .issueTime(Date.from(issuedAt))
                    .expirationTime(Date.from(expiresAt))
                    .build();
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(ecKey.getKeyID()).build(),
                    claims);
            jwt.sign(new ECDSASigner(ecKey));
            return jwt.serialize();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to sign ES256 token", ex);
        }
    }

    public String mintHs256(String subject, String issuer, List<String> audience, Instant expiresAt) {
        try {
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .subject(subject)
                    .issuer(issuer)
                    .audience(audience)
                    .expirationTime(Date.from(expiresAt))
                    .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            jwt.sign(new MACSigner("01234567890123456789012345678901".getBytes(StandardCharsets.UTF_8)));
            return jwt.serialize();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to sign HS256 token", ex);
        }
    }

    public String mintAlgNone(String subject, String issuer, List<String> audience, Instant expiresAt) {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(subject)
                .issuer(issuer)
                .audience(audience)
                .expirationTime(Date.from(expiresAt))
                .build();
        assertThat(Algorithm.NONE.getName()).isEqualTo("none");
        return new PlainJWT(claims).serialize();
    }

    @Override
    public void close() {
        jwksServer.stop(0);
    }
}
