package com.miroir.controller.shared.response;

public final class ResultUtil {
    private ResultUtil() {}

    public static <T> ResultMessage<T> data(T result) {
        return data(result, ResultCode.SUCCESS.code());
    }

    public static <T> ResultMessage<T> data(T result, int code) {
        return of(true, "success", code, result);
    }

    public static ResultMessage<Void> success() {
        return success("success");
    }

    public static ResultMessage<Void> success(String message) {
        return of(true, message, ResultCode.SUCCESS.code(), null);
    }

    public static ResultMessage<Void> success(ResultCode code) {
        return of(true, code.message(), code.code(), null);
    }

    public static <T> ResultMessage<T> error(int code, String message) {
        return error(code, message, null);
    }

    public static <T> ResultMessage<T> error(int code, String message, T result) {
        return of(false, message, code, result);
    }

    public static <T> ResultMessage<T> error(ResultCode code) {
        return error(code.code(), code.message());
    }

    public static <T> ResultMessage<T> of(boolean success, String message, int code, T result) {
        return new ResultMessage<>(success, message, code, result);
    }
}
