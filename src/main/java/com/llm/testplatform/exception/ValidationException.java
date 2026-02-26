package com.llm.testplatform.exception;

/**
 * 校验异常
 */
public class ValidationException extends TestPlatformException {
    public ValidationException(String message) {
        super(message);
    }

    public ValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
