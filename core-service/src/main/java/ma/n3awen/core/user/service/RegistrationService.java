package ma.n3awen.core.user.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.geo.Quartiers;
import ma.n3awen.core.user.dto.RegisterRequest;
import ma.n3awen.core.user.dto.RegisterResponse;
import ma.n3awen.core.user.entity.EmailVerificationToken;
import ma.n3awen.core.user.event.EmailVerificationRequested;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.entity.AssociationProfile;
import ma.n3awen.core.user.repository.AssociationProfileRepository;
import ma.n3awen.core.user.repository.EmailVerificationTokenRepository;
import ma.n3awen.core.user.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** US-01 (N3W-11) : inscription + confirmation d'email. */
@Service
@RequiredArgsConstructor
public class RegistrationService {

    private static final Duration VERIFICATION_TTL = Duration.ofHours(24);
    /** Délai minimal entre deux envois au même compte : empêche d'inonder une boîte mail. */
    static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);

    private final UserRepository users;
    private final AssociationProfileRepository profiles;
    private final EmailVerificationTokenRepository verificationTokens;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final N3awenProperties props;
    private final ApplicationEventPublisher events;

    @Transactional
    public RegisterResponse register(RegisterRequest req) {
        if (req.type() == UserType.ADMIN) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Création d'un compte admin interdite");
        }
        if (req.type() == UserType.ASSOCIATION
                && (blank(req.legalName()) || blank(req.registrationNumber()))) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "legalName et registrationNumber sont requis pour une association");
        }
        if (req.type() == UserType.DONOR && req.donorCategory() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "donorCategory est requis pour un donateur");
        }
        String email = req.email().trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) {
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_USED);
        }

        String registrationNumber = req.type() == UserType.ASSOCIATION
                ? AssociationVerificationService.normalizeRegistrationNumber(req.registrationNumber())
                : null;
        if (registrationNumber != null && profiles.existsByRegistrationNumber(registrationNumber)) {
            throw new BusinessException(ErrorCode.REGISTRATION_NUMBER_TAKEN);
        }

        // Facultatif ; sinon un quartier de la liste, enregistré sous son nom officiel (« gueliz » -> « Guéliz »)
        String quartier = null;
        if (req.quartier() != null && !req.quartier().isBlank()) {
            quartier = Quartiers.canonical(req.quartier()).orElseThrow(() -> new BusinessException(
                    ErrorCode.VALIDATION_ERROR, "quartier : choisir un quartier de la liste"));
        }

        // Seule une catégorie de donateur est conservée : pour une association elle est ignorée.
        String donorCategory = req.type() == UserType.DONOR ? req.donorCategory().name() : null;

        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        // Association : PENDING jusqu'à validation admin (US-03) ; donateur : ACTIVE après confirmation d'email.
        AccountStatus status = req.type() == UserType.ASSOCIATION ? AccountStatus.PENDING : AccountStatus.ACTIVE;
        users.insert(id, req.type().name(), status.name(), req.name().trim(), email, req.phone(),
                passwordEncoder.encode(req.password()), quartier, req.address(),
                req.latitude(), req.longitude(), req.locale() == null ? "fr" : req.locale(), donorCategory, now);

        if (req.type() == UserType.ASSOCIATION) {
            profiles.save(AssociationProfile.initial(id, req.legalName().trim(), registrationNumber,
                    req.managerName(), req.managerPhone(), now));
        }

        sendVerificationEmail(id, email, req.name().trim(), req.locale(), now);

        return new RegisterResponse(id, status.name(), "Un lien de confirmation a été envoyé par email.");
    }

    /**
     * Renvoie le lien de confirmation. La réponse est toujours la même, que l'adresse existe ou non, soit déjà
     * confirmée, ou qu'un lien vienne d'être envoyé : on ne révèle pas quelles adresses ont un compte.
     */
    @Transactional
    public void resendConfirmation(String rawEmail) {
        Instant now = clock.instant();
        users.findByEmailIgnoreCase(rawEmail.trim()).ifPresent(user -> {
            if (user.isEmailVerified()) {
                return;
            }
            boolean tooSoon = verificationTokens.findFirstByUserIdOrderByCreatedAtDesc(user.getId())
                    .map(last -> last.getCreatedAt().plus(RESEND_COOLDOWN).isAfter(now))
                    .orElse(false);
            if (tooSoon) {
                return;
            }
            verificationTokens.invalidateAllFor(user.getId());
            sendVerificationEmail(user.getId(), user.getEmail(), user.getName(), user.getLocale(), now);
        });
    }

    private void sendVerificationEmail(UUID userId, String email, String name, String locale, Instant now) {
        String token = TokenHasher.newToken();
        verificationTokens.save(new EmailVerificationToken(UUID.randomUUID(), userId,
                TokenHasher.hash(token), now.plus(VERIFICATION_TTL), now));
        // L'email part après le commit (VerificationEmailSender). Il ne passe pas par Kafka : le contrat des événements
        // interdit d'y mettre une adresse email, et le jeton est un secret.
        events.publishEvent(new EmailVerificationRequested(email, name, locale,
                props.publicBaseUrl() + "/confirm-email?token=" + token));
    }

    @Transactional
    public void confirmEmail(String token) {
        EmailVerificationToken evt = verificationTokens.findByTokenHash(TokenHasher.hash(token))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TOKEN, "Lien invalide"));
        Instant now = clock.instant();
        if (evt.isUsed() || evt.getExpiresAt().isBefore(now)) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN, "Lien expiré ou déjà utilisé");
        }
        evt.markUsed();
        users.markEmailVerified(evt.getUserId(), now);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
