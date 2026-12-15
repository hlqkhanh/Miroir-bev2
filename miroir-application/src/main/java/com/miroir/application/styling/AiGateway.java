package com.miroir.application.styling;

import java.util.*;

public interface AiGateway {
    List<Object> embed(String text);

    Map<String, Object> recommend(Map<String, Object> payload);

    Map<String, Object> recommend(com.miroir.application.styling.model.OutfitGenerationInput input);

    String generate(String prompt, boolean json, int timeoutSeconds);
}
