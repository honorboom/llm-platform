package com.llm.testplatform.exception;

/**
 * 执行异常
 */
public class ExecutionException extends TestPlatformException {
    public ExecutionException(String message) {
        super(message);
    }

    public ExecutionException(String message, Throwable cause) {
        super(message, cause);
    }
}
