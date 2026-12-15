package com.miroir.domain.returns.repository;

import com.miroir.domain.returns.model.ReturnRequest;
import java.util.Optional;

public interface ReturnRepository {
    Optional<ReturnRequest> findById(String id);

    void save(ReturnRequest request);
}
