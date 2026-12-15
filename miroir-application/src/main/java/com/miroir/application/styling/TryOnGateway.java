package com.miroir.application.styling;

import java.util.Map;

public interface TryOnGateway {
    Map<String, Object> create(String type, int batchSize, Map<String, Object> images);

    Map<String, Object> status(String id);
}
