package com.miroir.application.shared;

import java.util.*;

public final class UseCaseRequest {
    private UseCaseRequest() {}

    public record Upload(String field, String filename, String contentType, byte[] bytes) {}
}
