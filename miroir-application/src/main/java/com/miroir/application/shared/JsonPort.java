package com.miroir.application.shared;

import java.util.Map;

public interface JsonPort {
    String encode(Object value);

    Map<String, Object> decode(String json);
}
