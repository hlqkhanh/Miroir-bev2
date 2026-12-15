package com.miroir.application.identity.usecase;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.conversation.RealtimePort;
import com.miroir.application.shared.*;

import java.util.*;

public final class DeleteShopOwnerAccountUseCase {

    private final com.miroir.domain.identity.repository.AccountRepository accounts;

    private final com.miroir.domain.identity.repository.AccountMaintenanceRepository maintenance;

    private final com.miroir.domain.identity.repository.MediaDeletionRepository mediaJobs;

    private final SecurityPort security;

    private final RealtimePort realtime;

    public DeleteShopOwnerAccountUseCase(
            com.miroir.domain.identity.repository.AccountRepository accounts,
            com.miroir.domain.identity.repository.AccountMaintenanceRepository maintenance,
            com.miroir.domain.identity.repository.MediaDeletionRepository mediaJobs,
            SecurityPort p,
            RealtimePort r,
            CloseShopOwnerAccountUseCase closeShopOwnerAccountUseCase) {
        this.accounts = accounts;
        this.maintenance = maintenance;
        this.mediaJobs = mediaJobs;
        security = p;
        realtime = r;
        this.closeShopOwnerAccountUseCase = closeShopOwnerAccountUseCase;
    }

    public Map<String, Object> execute(
            com.miroir.application.identity.command.OwnerDeletionCommand inputCommand) {
        String email = str(inputCommand.email()).trim().toLowerCase(Locale.ROOT),
                password = str(inputCommand.password());
        var removed =
                DomainFailures.translate(
                        () -> {
                            com.miroir.domain.identity.model.AccountClosure.validateOwnerRequest(
                                    email, password, str(inputCommand.confirmation()));
                            return closeShopOwnerAccountUseCase.execute(email, password);
                        });
        for (var id : removed)
            try {
                realtime.disconnect("shop:" + id);
            } catch (RuntimeException e) {
                System.getLogger(getClass().getName())
                        .log(
                                System.Logger.Level.ERROR,
                                "Unable to disconnect a closed shop socket.");
            }
        return m(
                "success",
                true,
                "message",
                "Shop owner account deleted. Your boutique is closed and its catalog removed."
                    + " Order, payment, return and conversation records are retained for"
                    + " transaction support and applicable obligations.");
    }

    private final CloseShopOwnerAccountUseCase closeShopOwnerAccountUseCase;
}
