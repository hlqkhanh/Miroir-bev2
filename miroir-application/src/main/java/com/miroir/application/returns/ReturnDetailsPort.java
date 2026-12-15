package com.miroir.application.returns;

import com.miroir.domain.returns.model.ReturnRequest;

import java.util.Map;

public interface ReturnDetailsPort {
    Map<String, Object> insert(ReturnRequest root, ReturnPlacement placement);

    void apply(String id, ReturnDetails details);
}
