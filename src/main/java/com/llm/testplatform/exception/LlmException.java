package com.llm.testplatform.exception;

/**
 * LLM 异常
 */
public class LlmException extends TestPlatformException {
    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
