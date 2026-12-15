package com.miroir.infrastructure.mongo.identity;

import static com.miroir.domain.shared.Values.*;
import com.miroir.domain.identity.repository.ResetChallengeRepository;
import com.miroir.domain.identity.model.ResetChallenge;
import com.miroir.application.shared.Store;
import java.time.Instant;
import java.util.*;

public final class MongoResetChallengeRepository implements ResetChallengeRepository {
    private final Store store;

    public MongoResetChallengeRepository(Store store) {
        this.store = store;
    }

    private String collection(String type) {
        return "shop_owner".equals(type) ? "shop_owners" : "users";
    }

    public Optional<ResetAccount> activeAccount(String email, String type) {
        var row = store.one(collection(type), m("email", email));
        return row != null && "active".equals(row.get("status"))
                ? Optional.of(new ResetAccount(text(row, "id"), email, type))
                : Optional.empty();
    }

    public Optional<ResetChallenge> latest(String email, String type, Instant now) {
        var rows =
                store.find(
                        "password_reset_otps",
                        m(
                                "email",
                                email,
                                "accountType",
                                type,
                                "usedAt",
                                null,
                                "expiresAt",
                                m("$gt", Date.from(now))),
                        m("createdAt", -1),
                        0,
                        1);
        if (rows.isEmpty()) return Optional.empty();
        var r = rows.getFirst();
        return Optional.of(
                new ResetChallenge(
                        new ResetChallenge.State(
                                text(r, "id"),
                                email,
                                type,
                                text(r, "otpHash"),
                                number(r.get("attempts")),
                                ((Date) r.get("expiresAt")).toInstant(),
                                ((Date) r.get("createdAt")).toInstant(),
                                null)));
    }

    public void serializeAccount(ResetAccount account, Instant now) {
        var row = store.one(collection(account.type()), m("id", account.id(), "status", "active"));
        if (row == null) return;
        long previous = row.get("updatedAt") instanceof Date d ? d.getTime() : Long.MIN_VALUE;
        var at =
                new Date(
                        Math.max(
                                now.toEpochMilli(),
                                previous == Long.MIN_VALUE ? now.toEpochMilli() : previous + 1));
        store.update(
                collection(account.type()),
                m("id", account.id(), "status", "active"),
                m("$set", m("updatedAt", at)),
                false,
                false);
    }

    public void issue(ResetChallenge c, Instant now) {
        var s = c.state();
        var at = Date.from(now);
        store.update(
                "password_reset_otps",
                m("email", s.email(), "accountType", s.accountType(), "usedAt", null),
                m("$set", m("usedAt", at, "updatedAt", at)),
                true,
                false);
        store.insert(
                "password_reset_otps",
                m(
                        "id",
                        s.id(),
                        "email",
                        s.email(),
                        "accountType",
                        s.accountType(),
                        "otpHash",
                        s.hash(),
                        "attempts",
                        0,
                        "maxAttempts",
                        5,
                        "expiresAt",
                        Date.from(s.expiresAt()),
                        "usedAt",
                        null,
                        "createdAt",
                        at,
                        "updatedAt",
                        at));
    }

    public void failedAttempt(ResetChallenge c, Instant now) {
        store.update(
                "password_reset_otps",
                m("id", c.state().id()),
                m("$inc", m("attempts", 1), "$set", m("updatedAt", Date.from(now))),
                false,
                false);
    }

    public boolean consume(ResetChallenge c, Instant now) {
        return store.update(
                        "password_reset_otps",
                        m(
                                "id",
                                c.state().id(),
                                "usedAt",
                                null,
                                "attempts",
                                m("$lt", 5),
                                "expiresAt",
                                m("$gt", Date.from(now))),
                        m("$set", m("usedAt", Date.from(now), "updatedAt", Date.from(now))),
                        false,
                        false)
                > 0;
    }

    public void changePassword(ResetAccount a, String hash, Instant now) {
        store.update(
                collection(a.type()),
                m("id", a.id(), "status", "active"),
                m("$set", m("passwordHash", hash, "updatedAt", Date.from(now))),
                false,
                false);
    }
}
