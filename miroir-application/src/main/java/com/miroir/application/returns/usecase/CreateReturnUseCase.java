package com.miroir.application.returns.usecase;

import com.miroir.application.returns.ReturnDetailsPort;
import com.miroir.application.returns.ReturnPlacement;
import com.miroir.application.shared.DomainFailures;
import com.miroir.domain.returns.model.*;

import java.util.Map;

public class CreateReturnUseCase {

    private final ReturnDetailsPort details;

    public CreateReturnUseCase(ReturnDetailsPort details) {
        this.details = details;
    }

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public Map<String, Object> execute(ReturnDraft draft, ReturnPlacement placement) {
        return DomainFailures.translate(
                () -> details.insert(ReturnRequest.create(draft), placement));
    }
}
