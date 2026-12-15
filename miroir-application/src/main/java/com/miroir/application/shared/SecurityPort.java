package com.miroir.application.shared;

import java.util.Map;

public interface SecurityPort {
    String hash(String password);

    boolean matches(String password, String hash);

    String sign(Map<String, Object> claims, boolean admin);

    Map<String, Object> verify(String token, boolean admin);
}
