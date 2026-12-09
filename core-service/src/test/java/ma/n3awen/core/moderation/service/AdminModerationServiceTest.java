package ma.n3awen.core.moderation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.moderation.model.ReportDecision;
import ma.n3awen.core.moderation.model.ReportStatus;
import ma.n3awen.core.moderation.repository.AdminReportRepository;
import ma.n3awen.core.moderation.repository.AdminReportRepository.LockedReport;
import ma.n3awen.core.moderation.repository.AdminReportRepository.ResolvedReport;
import ma.n3awen.core.moderation.repository.DonationModerationRepository;
import ma.n3awen.core.moderation.repository.DonationModerationRepository.ModeratedDonation;
import ma.n3awen.core.moderation.repository.ReportRepository;
import ma.n3awen.core.shared.audit.AdminActionLog;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.DonationEvents.DonationCreated;
import ma.n3awen.core.shared.event.ModerationEvents.DonationModerated;
import ma.n3awen.core.shared.event.ModerationEvents.ReportDecided;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.model.UserType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AdminModerationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    private final AdminReportRepository reports = mock(AdminReportRepository.class);
    private final ReportRepository openReports = mock(ReportRepository.class);
    private final DonationModerationRepository donations = mock(DonationModerationRepository.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final AdminActionLog adminLog = mock(AdminActionLog.class);
    private final AdminModerationService service = new AdminModerationService(reports, openReports, donations, outbox, adminLog,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID admin = UUID.randomUUID();
    private final UUID donor = UUID.randomUUID();
    private final UUID donation = UUID.randomUUID();
    private final UUID report = UUID.randomUUID();
    private final UUID reporter = UUID.randomUUID();

    private void donation(DonationStatus status, Instant expireAt) {
        when(donations.lock(donation)).thenReturn(Optional.of(new ModeratedDonation(donor, status, "Couscous", "PLAT",
                new BigDecimal("5"), expireAt, 31.63, -8.0)));
    }

    private void report(ReportStatus status, UserType reporterType) {
        when(reports.lockReport(report))
                .thenReturn(Optional.of(new LockedReport(status, donation, "Couscous", reporter, reporterType)));
    }

    private void assertRefused(ErrorCode code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test
    void the_queue_defaults_to_open_reports_and_computes_pages() {
        when(reports.count(ReportStatus.OPEN)).thenReturn(45L);
        when(reports.search(ReportStatus.OPEN, 20, 20L)).thenReturn(List.of());

        var page = service.list(null, 1, 20);

        assertThat(page.page()).isEqualTo(1);
        assertThat(page.totalElements()).isEqualTo(45);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    @Test
    void the_page_size_is_capped() {
        when(reports.count(ReportStatus.ACCEPTED)).thenReturn(0L);

        var page = service.list(ReportStatus.ACCEPTED, -3, 500);

        assertThat(page.size()).isEqualTo(AdminModerationService.MAX_PAGE_SIZE);
        assertThat(page.page()).isZero();
    }

    @Test
    void accepting_an_open_report_is_recorded_without_touching_the_donation() {
        report(ReportStatus.OPEN, UserType.ASSOCIATION);

        service.decide(admin, report, ReportDecision.ACCEPTED, "  Produit périmé confirmé ");

        verify(reports).setStatus(report, ReportStatus.ACCEPTED);
        verify(adminLog).record(admin, "REPORT_ACCEPTED", "REPORT", report, "Produit périmé confirmé");
        verifyNoInteractions(donations);
        verify(outbox).publish(eq(Topics.REPORT_DECIDED), eq(donation),
                eq(new ReportDecided(report, donation, "Couscous", reporter, "ACCEPTED")));
    }

    @Test
    void rejecting_a_report_needs_no_reason() {
        report(ReportStatus.OPEN, UserType.ASSOCIATION);

        service.decide(admin, report, ReportDecision.REJECTED, " ");

        verify(reports).setStatus(report, ReportStatus.REJECTED);
        verify(adminLog).record(admin, "REPORT_REJECTED", "REPORT", report, null);
    }

    @Test
    void rejecting_the_last_reports_of_a_hidden_donation_brings_it_back() {
        report(ReportStatus.OPEN, UserType.ASSOCIATION);
        donation(DonationStatus.HIDDEN, NOW.plusSeconds(3600));
        when(openReports.countOpenByAssociations(donation)).thenReturn(2);

        service.decide(admin, report, ReportDecision.REJECTED, null);

        verify(donations).setStatus(donation, DonationStatus.AVAILABLE, NOW);
        verify(adminLog).record(eq(admin), eq("DONATION_RESTORED"), eq("DONATION"), eq(donation), any());
        verify(outbox).publish(eq(Topics.DONATION_CREATED), eq(donation), any(DonationCreated.class));
        verify(outbox).publish(eq(Topics.DONATION_MODERATED), eq(donation),
                eq(new DonationModerated(donation, "Couscous", donor, "RESTORED", "ADMIN", List.of())));
    }

    @Test
    void a_rejection_that_leaves_three_open_reports_keeps_the_donation_hidden() {
        report(ReportStatus.OPEN, UserType.ASSOCIATION);
        donation(DonationStatus.HIDDEN, NOW.plusSeconds(3600));
        when(openReports.countOpenByAssociations(donation)).thenReturn(3);

        service.decide(admin, report, ReportDecision.REJECTED, null);

        verify(donations, never()).setStatus(any(), any(), any());
    }

    @Test
    void rejecting_a_donors_report_never_brings_a_hidden_donation_back() {
        report(ReportStatus.OPEN, UserType.DONOR);

        service.decide(admin, report, ReportDecision.REJECTED, null);

        verifyNoInteractions(donations);
    }

    @Test
    void rejecting_a_report_on_a_donation_still_online_changes_nothing_on_the_donation() {
        report(ReportStatus.OPEN, UserType.ASSOCIATION);
        donation(DonationStatus.AVAILABLE, NOW.plusSeconds(3600));

        service.decide(admin, report, ReportDecision.REJECTED, null);

        verify(donations, never()).setStatus(any(), any(), any());
        verify(outbox, never()).publish(eq(Topics.DONATION_CREATED), any(), any());
    }

    @Test
    void a_report_already_decided_cannot_be_decided_again() {
        report(ReportStatus.REJECTED, UserType.ASSOCIATION);

        assertRefused(ErrorCode.INVALID_STATUS_TRANSITION,
                () -> service.decide(admin, report, ReportDecision.ACCEPTED, null));

        verify(reports, never()).setStatus(any(), any());
        verifyNoInteractions(adminLog);
    }

    @Test
    void an_unknown_report_is_not_found() {
        when(reports.lockReport(report)).thenReturn(Optional.empty());

        assertRefused(ErrorCode.REPORT_NOT_FOUND, () -> service.decide(admin, report, ReportDecision.ACCEPTED, null));
    }

    @Test
    void hiding_an_available_donation_removes_its_pin_and_accepts_the_open_reports() {
        donation(DonationStatus.AVAILABLE, NOW.plusSeconds(3600));
        when(reports.resolveOpenForDonation(donation, ReportStatus.ACCEPTED))
                .thenReturn(List.of(new ResolvedReport(report, reporter)));

        service.changeVisibility(admin, donation, true, false, "Photo trompeuse");

        verify(donations).setStatus(donation, DonationStatus.HIDDEN, NOW);
        verify(reports).resolveOpenForDonation(donation, ReportStatus.ACCEPTED);
        verify(outbox).publish(eq(Topics.REPORT_DECIDED), eq(donation),
                eq(new ReportDecided(report, donation, "Couscous", reporter, "ACCEPTED")));
        verify(outbox).publish(eq(Topics.DONATION_MODERATED), eq(donation),
                eq(new DonationModerated(donation, "Couscous", donor, "HIDDEN", "ADMIN", List.of())));
        verify(adminLog).record(admin, "DONATION_HIDDEN", "DONATION", donation, "Photo trompeuse");
        var event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_CANCELLED), eq(donation), event.capture());
        assertThat(event.getValue()).isEqualTo(new DonationCancelled(donation, donor, null, "DONOR", null));
    }

    @Test
    void hiding_needs_a_reason() {
        assertRefused(ErrorCode.VALIDATION_ERROR, () -> service.changeVisibility(admin, donation, true, false, "  "));

        verifyNoInteractions(donations, outbox, adminLog);
    }

    @Test
    void only_an_available_donation_can_be_hidden() {
        for (var status : List.of(DonationStatus.RESERVED, DonationStatus.HIDDEN, DonationStatus.COLLECTED,
                DonationStatus.CANCELLED, DonationStatus.EXPIRED)) {
            donation(status, NOW.plusSeconds(3600));

            assertRefused(ErrorCode.INVALID_STATUS_TRANSITION,
                    () -> service.changeVisibility(admin, donation, true, false, "motif"));
        }
        verify(donations, never()).setStatus(any(), any(), any());
        verifyNoInteractions(outbox, adminLog);
    }

    @Test
    void restoring_a_hidden_donation_puts_its_pin_back_without_notifying_anyone() {
        donation(DonationStatus.HIDDEN, NOW.plusSeconds(3600));

        service.changeVisibility(admin, donation, false, false, null);

        verify(donations).setStatus(donation, DonationStatus.AVAILABLE, NOW);
        verify(reports).resolveOpenForDonation(donation, ReportStatus.REJECTED);
        verify(adminLog).record(admin, "DONATION_RESTORED", "DONATION", donation, null);
        var event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_CREATED), eq(donation), event.capture());
        var created = (DonationCreated) event.getValue();
        assertThat(created.donationId()).isEqualTo(donation);
        assertThat(created.title()).isEqualTo("Couscous");
        assertThat(created.lat()).isEqualTo(31.63);
        assertThat(created.lng()).isEqualTo(-8.0);
        assertThat(created.recipientIds()).isEmpty();
        assertThat(created.recipients()).isEmpty();
    }

    @Test
    void a_donation_whose_deadline_passed_while_hidden_comes_back_expired_and_without_a_pin() {
        donation(DonationStatus.HIDDEN, NOW.minusSeconds(60));

        service.changeVisibility(admin, donation, false, false, null);

        verify(donations).setStatus(donation, DonationStatus.EXPIRED, NOW);
        verify(reports).resolveOpenForDonation(donation, ReportStatus.REJECTED);
        verify(outbox, never()).publish(eq(Topics.DONATION_CREATED), any(), any()); // pas de pin
        verify(outbox).publish(eq(Topics.DONATION_MODERATED), eq(donation),
                eq(new DonationModerated(donation, "Couscous", donor, "RESTORED", "ADMIN", List.of())));
    }

    @Test
    void only_a_hidden_donation_can_be_restored() {
        donation(DonationStatus.AVAILABLE, NOW.plusSeconds(3600));

        assertRefused(ErrorCode.INVALID_STATUS_TRANSITION,
                () -> service.changeVisibility(admin, donation, false, false, null));

        verifyNoInteractions(outbox, adminLog);
    }

    @Test
    void deleting_a_hidden_donation_cancels_it_without_a_second_pin_removal() {
        donation(DonationStatus.HIDDEN, NOW.plusSeconds(3600));

        service.changeVisibility(admin, donation, true, true, "Contenu inapproprié");

        verify(donations).setStatus(donation, DonationStatus.CANCELLED, NOW);
        verify(reports).resolveOpenForDonation(donation, ReportStatus.ACCEPTED);
        verify(adminLog).record(admin, "DONATION_DELETED", "DONATION", donation, "Contenu inapproprié");
        verify(outbox, never()).publish(eq(Topics.DONATION_CANCELLED), any(), any()); // le pin est déjà retiré
        verify(outbox).publish(eq(Topics.DONATION_MODERATED), eq(donation),
                eq(new DonationModerated(donation, "Couscous", donor, "DELETED", "ADMIN", List.of())));
    }

    @Test
    void deleting_an_available_donation_removes_its_pin() {
        donation(DonationStatus.AVAILABLE, NOW.plusSeconds(3600));

        service.changeVisibility(admin, donation, true, true, "Contenu inapproprié");

        verify(donations).setStatus(donation, DonationStatus.CANCELLED, NOW);
        verify(outbox).publish(eq(Topics.DONATION_CANCELLED), eq(donation), any(DonationCancelled.class));
    }

    @Test
    void a_reserved_donation_cannot_be_deleted() {
        donation(DonationStatus.RESERVED, NOW.plusSeconds(3600));

        assertRefused(ErrorCode.INVALID_STATUS_TRANSITION,
                () -> service.changeVisibility(admin, donation, true, true, "motif"));
    }

    @Test
    void delete_without_hidden_is_a_validation_error() {
        assertRefused(ErrorCode.VALIDATION_ERROR, () -> service.changeVisibility(admin, donation, false, true, "motif"));
    }

    @Test
    void an_unknown_donation_is_not_found() {
        when(donations.lock(donation)).thenReturn(Optional.empty());

        assertRefused(ErrorCode.DONATION_NOT_FOUND, () -> service.changeVisibility(admin, donation, true, false, "motif"));
    }
}
