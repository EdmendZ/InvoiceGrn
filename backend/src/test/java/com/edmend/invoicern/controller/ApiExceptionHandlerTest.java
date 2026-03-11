package com.edmend.invoicern.controller;

import com.edmend.invoicern.common.response.ApiResponse;
import com.edmend.invoicern.common.web.ApiExceptionHandler;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

public class ApiExceptionHandlerTest {

    @Test
    void should_map_illegal_argument_to_400() {
        ApiExceptionHandler handler = new ApiExceptionHandler();
        ResponseEntity<ApiResponse<Object>> resp = handler.handleIllegalArgument(new IllegalArgumentException("bad input"));

        Assertions.assertEquals(400, resp.getStatusCodeValue());
        Assertions.assertNotNull(resp.getBody());
        Assertions.assertFalse(resp.getBody().ok);
        Assertions.assertEquals("INVALID_ARGUMENT", resp.getBody().code);
    }

    @Test
    void should_map_timeout_message_to_504() {
        ApiExceptionHandler handler = new ApiExceptionHandler();
        ResponseEntity<ApiResponse<Object>> resp = handler.handleAny(new RuntimeException("gateway timeout"));

        Assertions.assertEquals(504, resp.getStatusCodeValue());
        Assertions.assertNotNull(resp.getBody());
        Assertions.assertEquals("TIMEOUT", resp.getBody().code);
    }
}
