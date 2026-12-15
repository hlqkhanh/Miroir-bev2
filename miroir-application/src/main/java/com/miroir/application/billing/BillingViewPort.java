package com.miroir.application.billing;

import java.util.Map;

public interface BillingViewPort {
    Map<String, Object> invoice(String id);
}
