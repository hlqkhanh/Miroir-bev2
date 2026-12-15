package com.miroir.controller.shared.response;

/** Shared JSON contract. HTTP status is set separately by Spring MVC. */
public record ResultMessage<T>(boolean success, String message, int code, T result) {}
