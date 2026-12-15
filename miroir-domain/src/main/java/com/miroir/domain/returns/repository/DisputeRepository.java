package com.miroir.domain.returns.repository;

import com.miroir.domain.returns.model.Dispute;
import java.util.Optional;

public interface DisputeRepository {
    Optional<Dispute> findById(String id);

    void save(Dispute dispute);
}
