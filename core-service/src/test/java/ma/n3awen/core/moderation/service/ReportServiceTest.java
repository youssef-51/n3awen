package ma.n3awen.core.moderation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.moderation.dto.ReportRequest;
import ma.n3awen.core.moderation.repository.ReportRepository;
import ma.n3awen.core.moderation.repository.ReportRepository.ReportedDonation;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.ModerationEvents.DonationModerated;
import java.util.List;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.service.UserBlockService;
import ma.n3awen.core.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ReportServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    private final ReportRepository reports = mock(ReportRepository.class);
    private final UserService userService = mock(UserService.class);
    private final UserBlockService userBlocks = mock(UserBlockService.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final ReportService service =
            new ReportService(reports, userService, userBlocks, outbox, Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID reporter = UUID.randomUUID();
    private final UUID donor = UUID.randomUUID();
    private final UUID donation = UUID.randomUUID();

    private void donation(DonationStatus status) {
        when(reports.lockDonation(donation)).thenReturn(Optional.of(new ReportedDonation(donor, status, "Couscous")));
    }

    private void filed() {
        when(reports.insert(any(), eq(donation), any(), any(), any(), eq(NOW))).thenReturn(true);
    }

    private void assertRefused(ErrorCode code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test
    void an_association_report_is_recorded_with_a_trimmed_comment_and_does_not_hide_below_three() {
        donation(DonationStatus.AVAILABLE);
        filed();
        when(reports.countOpenByAssociations(donation)).thenReturn(2);

        service.report(reporter, UserType.ASSOCIATION, donation,
                new ReportRequest("PRODUIT_PERIME", "  Odeur suspecte "));

        verify(userService).requireActiveAssociation(reporter);
        verify(reports).insert(any(), eq(donation), eq(reporter), eq("PRODUIT_PERIME"), eq("Odeur suspecte"), eq(NOW));
        verify(reports, never()).hideIfAvailable(any(), any());
        verifyNoInteractions(outbox);
    }

    @Test
    void the_third_distinct_association_hides_the_donation_and_removes_its_pin() {
        donation(DonationStatus.AVAILABLE);
        filed();
        when(reports.countOpenByAssociations(donation)).thenReturn(3);
        when(reports.hideIfAvailable(donation, NOW)).thenReturn(true);

        service.report(reporter, UserType.ASSOCIATION, donation, new ReportRequest("INFORMATIONS_TROMPEUSES", null));

        var event = ArgumentCaptor.forClass(DonationCancelled.class);
        verify(outbox).publish(eq(Topics.DONATION_CANCELLED), eq(donation), event.capture());
        assertThat(event.getValue().donorId()).isEqualTo(donor);
        assertThat(event.getValue().associationId()).isNull();
        assertThat(event.getValue().reservationId()).isNull(); // c'est le don qui disparaît de la carte
    }

    @Test
    void the_automatic_hiding_tells_the_donor_and_the_active_admins() {
        donation(DonationStatus.AVAILABLE);
        filed();
        UUID admin = UUID.randomUUID();
        when(userBlocks.activeAdminIds()).thenReturn(List.of(admin));
        when(reports.countOpenByAssociations(donation)).thenReturn(3);
        when(reports.hideIfAvailable(donation, NOW)).thenReturn(true);

        service.report(reporter, UserType.ASSOCIATION, donation, new ReportRequest("PRODUIT_PERIME", null));

        var event = ArgumentCaptor.forClass(DonationModerated.class);
        verify(outbox).publish(eq(Topics.DONATION_MODERATED), eq(donation), event.capture());
        assertThat(event.getValue()).isEqualTo(
                new DonationModerated(donation, "Couscous", donor, "HIDDEN", "SYSTEM", List.of(admin)));
    }

    @Test
    void a_donation_that_is_no_longer_available_is_not_hidden_and_publishes_nothing() {
        donation(DonationStatus.RESERVED);
        filed();
        when(reports.countOpenByAssociations(donation)).thenReturn(3);
        when(reports.hideIfAvailable(donation, NOW)).thenReturn(false);

        service.report(reporter, UserType.ASSOCIATION, donation, new ReportRequest("PRODUIT_PERIME", null));

        verifyNoInteractions(outbox);
    }

    @Test
    void a_report_by_the_same_account_twice_is_a_conflict() {
        donation(DonationStatus.AVAILABLE);
        when(reports.insert(any(), eq(donation), eq(reporter), any(), any(), any())).thenReturn(false);

        assertRefused(ErrorCode.REPORT_ALREADY_FILED,
                () -> service.report(reporter, UserType.ASSOCIATION, donation, new ReportRequest("AUTRE", null)));

        verify(reports, never()).countOpenByAssociations(any());
        verifyNoInteractions(outbox);
    }

    @Test
    void a_donor_reports_the_association_on_his_own_donation_without_ever_hiding_it() {
        UUID owner = donor;
        donation(DonationStatus.RESERVED);
        filed();

        service.report(owner, UserType.DONOR, donation, new ReportRequest("ASSOCIATION_ABSENTE", "Jamais venue"));

        verify(reports).insert(any(), eq(donation), eq(owner), eq("ASSOCIATION_ABSENTE"), eq("Jamais venue"), eq(NOW));
        verify(reports, never()).countOpenByAssociations(any());
        verify(reports, never()).hideIfAvailable(any(), any());
        verifyNoInteractions(userService, outbox);
    }

    @Test
    void a_donor_cannot_report_a_donation_that_is_not_his() {
        donation(DonationStatus.AVAILABLE);

        assertRefused(ErrorCode.DONATION_NOT_FOUND,
                () -> service.report(UUID.randomUUID(), UserType.DONOR, donation, new ReportRequest("AUTRE", null)));

        verify(reports, never()).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void an_association_cannot_report_a_hidden_or_cancelled_donation() {
        for (DonationStatus status : new DonationStatus[] {DonationStatus.HIDDEN, DonationStatus.CANCELLED}) {
            donation(status);
            assertRefused(ErrorCode.DONATION_NOT_FOUND,
                    () -> service.report(reporter, UserType.ASSOCIATION, donation, new ReportRequest("AUTRE", null)));
        }
        verify(reports, never()).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void reasons_are_checked_against_the_account_type() {
        assertRefused(ErrorCode.VALIDATION_ERROR, () -> service.report(reporter, UserType.ASSOCIATION, donation,
                new ReportRequest("REVENTE_SUSPECTEE", null)));
        assertRefused(ErrorCode.VALIDATION_ERROR, () -> service.report(donor, UserType.DONOR, donation,
                new ReportRequest("PRODUIT_PERIME", null)));
        assertRefused(ErrorCode.VALIDATION_ERROR, () -> service.report(reporter, UserType.ASSOCIATION, donation,
                new ReportRequest("N_IMPORTE_QUOI", null)));
        verify(reports, never()).lockDonation(any());
    }

    @Test
    void an_administrator_does_not_report() {
        assertRefused(ErrorCode.FORBIDDEN, () -> service.report(reporter, UserType.ADMIN, donation,
                new ReportRequest("AUTRE", null)));
        verifyNoInteractions(reports);
    }

    @Test
    void an_unverified_association_cannot_report() {
        doThrow(new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE)).when(userService).requireActiveAssociation(reporter);

        assertRefused(ErrorCode.ACCOUNT_NOT_ACTIVE, () -> service.report(reporter, UserType.ASSOCIATION, donation,
                new ReportRequest("AUTRE", null)));
        verifyNoInteractions(reports);
    }

    @Test
    void an_unknown_donation_is_a_404() {
        when(reports.lockDonation(donation)).thenReturn(Optional.empty());

        assertRefused(ErrorCode.DONATION_NOT_FOUND,
                () -> service.report(reporter, UserType.ASSOCIATION, donation, new ReportRequest("AUTRE", null)));
    }
}
