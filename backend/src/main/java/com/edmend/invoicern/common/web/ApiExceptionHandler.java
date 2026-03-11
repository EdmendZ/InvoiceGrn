package com.edmend.invoicern.common.web;

import com.edmend.invoicern.common.response.ApiCode;
import com.edmend.invoicern.common.response.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/**
 * 全局 API 异常处理器。
 *
 * 优先按异常类型映射状态码，避免依赖 message 文本猜测。
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Object>> handleIllegalArgument(IllegalArgumentException ex) {
        return build(400, ApiCode.INVALID_ARGUMENT, safeMessage(ex), ex);
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<ApiResponse<Object>> handleValidation(Exception ex) {
        return build(400, ApiCode.INVALID_ARGUMENT, safeMessage(ex), ex);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Object>> handleResponseStatus(ResponseStatusException ex) {
        int status = ex.getStatus().value();
        return build(status, resolveCode(status), safeMessage(ex), ex);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Object>> handleAny(Exception ex) {
        int status = resolveFallbackStatus(ex);
        String message = status >= 500 ? "Internal server error" : safeMessage(ex);
        return build(status, resolveCode(status), message, ex);
    }

    private ResponseEntity<ApiResponse<Object>> build(int status, ApiCode code, String message, Exception ex) {
        ApiResponse<Object> body = ApiResponse.fail(code, message, ex == null ? "Exception" : ex.getClass().getSimpleName());
        return ResponseEntity.status(status).body(body);
    }

    private int resolveFallbackStatus(Exception ex) {
        String m = safeMessage(ex).toLowerCase();
        if (m.contains("timed out") || m.contains("timeout")) return 504;
        if (m.contains("quota") || m.contains("resource_exhausted")) return 429;
        return 500;
    }

    private ApiCode resolveCode(int status) {
        if (status == 400) return ApiCode.INVALID_ARGUMENT;
        if (status == 401) return ApiCode.UNAUTHORIZED;
        if (status == 403) return ApiCode.FORBIDDEN;
        if (status == 404) return ApiCode.NOT_FOUND;
        if (status == 409) return ApiCode.CONFLICT;
        if (status == 429) return ApiCode.TOO_MANY_REQUESTS;
        if (status == 502 || status == 503) return ApiCode.UPSTREAM_ERROR;
        if (status == 504) return ApiCode.TIMEOUT;
        return ApiCode.INTERNAL_ERROR;
    }

    private String safeMessage(Exception ex) {
        if (ex == null || ex.getMessage() == null || ex.getMessage().trim().isEmpty()) {
            return "Unexpected server error";
        }
        return ex.getMessage();
    }
}
