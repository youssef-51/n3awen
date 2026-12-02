package ma.n3awen.core.shared.security;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Charge la paire de clés RSA des JWT (RS256).
 * - clé privée : signe les tokens au login (seul core-service la possède) ;
 * - clé publique : vérifie les tokens, et est publiée sur /.well-known/jwks.json pour notification-service.
 * Les chemins viennent de n3awen.jwt.* (préfixe "file:" ou "classpath:"). Générer les clés : make keys.
 */
@Configuration
public class RsaKeyConfig {

    @Value("${n3awen.jwt.public-key}")
    private RSAPublicKey publicKey;

    @Value("${n3awen.jwt.private-key}")
    private RSAPrivateKey privateKey;

    @Bean
    RSAKey rsaKey() {
        return new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID("n3awen-key-1")
                .build();
    }

    @Bean
    JwtEncoder jwtEncoder(RSAKey rsaKey) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsaKey)));
    }

    @Bean
    JwtDecoder jwtDecoder() {
        return NimbusJwtDecoder.withPublicKey(publicKey).build();
    }
}
