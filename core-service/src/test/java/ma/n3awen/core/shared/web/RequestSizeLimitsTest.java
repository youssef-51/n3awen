package ma.n3awen.core.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.Set;
import ma.n3awen.core.user.dto.LoginRequest;
import ma.n3awen.core.user.dto.RefreshRequest;
import ma.n3awen.core.user.dto.RegisterRequest;
import ma.n3awen.core.user.model.UserType;
import org.junit.jupiter.api.Test;

/** Les corps de requête de l'authentification ont une taille maximale (N3W-54) : rien de démesuré n'arrive à bcrypt ni à la base. */
class RequestSizeLimitsTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private static String of(int n) {
        return "a".repeat(n);
    }

    private <T> Set<String> fields(T dto) {
        return validator.validate(dto).stream().map(v -> v.getPropertyPath().toString())
                .collect(java.util.stream.Collectors.toSet());
    }

    @Test
    void login_refuses_oversized_email_and_password() {
        assertThat(fields(new LoginRequest("a@b.ma", "secret123"))).isEmpty();
        assertThat(fields(new LoginRequest(of(256), "x"))).containsExactly("email");
        assertThat(fields(new LoginRequest("a@b.ma", of(129)))).containsExactly("password");
    }

    @Test
    void refresh_refuses_oversized_token() {
        assertThat(fields(new RefreshRequest(of(43)))).isEmpty();
        assertThat(fields(new RefreshRequest(of(513)))).containsExactly("refreshToken");
    }

    private RegisterRequest register(String name, double lat, double lon) {
        return new RegisterRequest(UserType.DONOR, name, "a@b.ma", "secret123", "+212600000000", "Guéliz",
                "rue 1", lat, lon, "fr", null, null, null, null, null);
    }

    @Test
    void register_refuses_oversized_name_and_impossible_coordinates() {
        assertThat(fields(register("Boulangerie", 31.63, -8.0))).isEmpty();
        assertThat(fields(register(of(151), 31.63, -8.0))).containsExactly("name");
        assertThat(fields(register("Boulangerie", 91, -8.0))).containsExactly("latitude");
        assertThat(fields(register("Boulangerie", 31.63, -181))).containsExactly("longitude");
    }
}
