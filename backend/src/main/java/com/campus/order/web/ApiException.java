package com.campus.order.web;

/**
 * 业务异常：带 HTTP 状态码，由全局异常处理统一返回 {message}
 */
public class ApiException extends RuntimeException {

    private final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
