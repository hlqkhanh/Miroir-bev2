package com.miroir.domain.identity;

import static org.junit.jupiter.api.Assertions.*;
import com.miroir.domain.identity.model.*;
import com.miroir.domain.billing.model.*;
import com.miroir.domain.commerce.model.TransferOverdueNotice;
import com.miroir.domain.reporting.StrategyReportSchedule;
import com.miroir.domain.shared.DomainViolation;
import java.time.*;
import org.junit.jupiter.api.Test;

class MaintenancePolicyTest {
    @Test
    void mediaLeaseControlsClaimsAndRetryDelays() {
        var now = Instant.parse("2026-12-03T00:00:00Z");
        var job = MediaDeletionJob.pending("j", new MediaAsset("p", "u"), now);
        assertFalse(job.claim(now.minusMillis(1)));
        assertTrue(job.claim(now));
        assertEquals(1, job.attempts());
        assertEquals(now.plus(Duration.ofMinutes(5)), job.leaseUntil());
        assertFalse(job.claim(now.plusSeconds(1)));
        job.retain(now);
        assertEquals(now.plus(Duration.ofDays(1)), job.nextAttemptAt());
        assertEquals(true, job.retained());
        var retry = MediaDeletionJob.pending("r", new MediaAsset("p", "u"), now);
        assertThrows(IllegalStateException.class, retry::complete);
        assertTrue(retry.claim(now));
        retry.retry(now);
        assertEquals(now.plus(Duration.ofHours(1)), retry.nextAttemptAt());
    }

    @Test
    void anExpiredProcessingLeaseCanBeClaimedAgain() {
        var now = Instant.parse("2026-12-03T00:00:00Z");
        var job =
                new MediaDeletionJob(
                        new MediaDeletionJob.State(
                                "j",
                                new MediaAsset("p", "u"),
                                "processing",
                                4,
                                null,
                                now,
                                now.minusSeconds(300)));
        assertTrue(job.claim(now));
        assertEquals(5, job.attempts());
    }

    @Test
    void legacyMigrationKeepsTheOriginalExpiryAndProratesQuota() {
        var now = Instant.parse("2026-12-03T00:00:00Z");
        var expiry = now.plus(Duration.ofDays(14));
        var migration =
                new LegacySubscription("owner", "SHOP_OWNER_MONTHLY", null, "active", expiry)
                        .migrate(now)
                        .orElseThrow();
        assertEquals(expiry, migration.expiresAt());
        assertEquals(expiry.minus(Duration.ofDays(30)), migration.startsAt());
        assertEquals(28, migration.quota());
        assertEquals("legacy:owner:2026-12-17T00:00:00.000Z", migration.cycleId());
        assertTrue(
                new LegacySubscription("owner", "SHOP_OWNER_MONTHLY", "existing", "active", expiry)
                        .migrate(now)
                        .isEmpty());
        assertTrue(
                new LegacySubscription("owner", "SHOP_OWNER_MONTHLY", null, "active", now)
                        .migrate(now)
                        .isEmpty());
    }

    @Test
    void accountClosureDefinesTheRetainedShopAndRequiresConfirmation() {
        assertThrows(
                DomainViolation.class,
                () -> AccountClosure.validateOwnerRequest("a", "password", "delete"));
        assertThrows(DomainViolation.class, () -> new AccountClosure("a", "admin", "email"));
        var closure = new AccountClosure("owner", "shop", "email");
        var shop = closure.closeShop("shop", Instant.EPOCH);
        assertEquals("closed-shop", shop.slug());
        assertEquals("Closed boutique", shop.name());
        assertEquals("inactive", shop.status());
        assertThrows(
                DomainViolation.class,
                () -> new AccountClosure("u", "user", "").closeShop("shop", Instant.EPOCH));
    }

    @Test
    void administratorProvisioningCannotChangeAnotherRole() {
        assertThrows(
                DomainViolation.class,
                () -> Account.validateAdminProvisioning("admin@example.test", "short"));
        var account =
                Account.register("u", "user", "u@example.test", "User", "hash", Instant.EPOCH);
        assertThrows(
                DomainViolation.class,
                () -> account.provisionAdmin("Admin", "hash", Instant.EPOCH));
    }

    @Test
    void staleOrderCandidatesDoNotGenerateTransferNotices() {
        var now = Instant.EPOCH;
        assertTrue(
                new TransferOverdueNotice(
                                "o",
                                "owner",
                                "code",
                                "pending_confirmation",
                                "pending_verification",
                                now,
                                false)
                        .due(now));
        assertFalse(
                new TransferOverdueNotice("o", "owner", "code", "delivered", "paid", now, false)
                        .due(now));
        assertFalse(
                new TransferOverdueNotice(
                                "o",
                                "owner",
                                "code",
                                "pending_confirmation",
                                "pending_verification",
                                now,
                                true)
                        .due(now));
    }

    @Test
    void refundSyncAndStrategySchedulesOwnTheirEligibility() {
        assertThrows(
                DomainViolation.class,
                () -> new RefundBillingSync("r", "o", "requested", null).markSynced(Instant.EPOCH));
        assertEquals(
                Instant.EPOCH,
                new RefundBillingSync("r", "o", "refunded", null)
                        .markSynced(Instant.EPOCH)
                        .syncedAt());
        assertTrue(new StrategyReportSchedule("o", "c", "GROWTH", "open", false).due());
        assertFalse(new StrategyReportSchedule("o", "c", "GROWTH", "closed", false).due());
        assertFalse(new StrategyReportSchedule("o", "c", "GROWTH", "open", true).due());
    }
}
