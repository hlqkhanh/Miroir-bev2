package com.miroir.config;

import com.miroir.application.billing.BillingSupport;
import com.miroir.application.returns.ReturnSupport;
import com.miroir.application.returns.usecase.RefundReturnUseCase;

import org.springframework.context.annotation.*;

@Configuration
public class ReturnWorkflowConfig {
    @Bean
    public RefundReturnUseCase refundReturn(ReturnSupport r, BillingSupport b) {
        return new RefundReturnUseCase(r, b);
    }
}
