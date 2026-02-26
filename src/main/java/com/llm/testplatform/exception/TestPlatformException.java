package com.llm.testplatform.exception;

/**
 * 平台通用异常
 */
public class TestPlatformException extends RuntimeException {
    public TestPlatformException(String message) {
        super(message);
    }

    public TestPlatformException(String message, Throwable cause) {
        super(message, cause);
    }
}
