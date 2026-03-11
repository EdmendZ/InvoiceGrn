package com.edmend.invoicern.common.response;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

public class ApiResponse<T> {
    public boolean ok;
    public String code;
    public String message;
    public T data;
    public ApiError error;
    public ApiMeta meta;

    public static <T> ApiResponse<T> success(T data) {
        ApiResponse<T> resp = new ApiResponse<T>();
        resp.ok = true;
        resp.code = ApiCode.OK.name();
        resp.message = "success";
        resp.data = data;
        resp.meta = ApiMeta.now();
        return resp;
    }

    public static <T> ApiResponse<T> fail(ApiCode code, String message, String errorType) {
        ApiResponse<T> resp = new ApiResponse<T>();
        resp.ok = false;
        resp.code = code == null ? ApiCode.INTERNAL_ERROR.name() : code.name();
        resp.message = message == null || message.trim().isEmpty() ? "error" : message;
        resp.error = new ApiError(errorType, null);
        resp.meta = ApiMeta.now();
        return resp;
    }

    public static class ApiError {
        public String type;
        public Object details;

        public ApiError(String type, Object details) {
            this.type = type;
            this.details = details;
        }
    }

    public static class ApiMeta {
        public String traceId;
        public String timestamp;

        public static ApiMeta now() {
            ApiMeta meta = new ApiMeta();
            meta.traceId = UUID.randomUUID().toString().replace("-", "");
            meta.timestamp = OffsetDateTime.now(ZoneId.of("Asia/Hong_Kong")).toString();
            return meta;
        }
    }
}
