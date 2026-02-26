#!/bin/bash

# 创建单独的异常类文件
cat > "D:\project\mock_dsp_demo\llm-platform\src\main\java\com\llm\testplatform\exception\ValidationException.java" << 'EXCEP'
package com.llm.testplatform.exception;

public class ValidationException extends TestPlatformException {
    public ValidationException(String message) {
        super(message);
    }
    public ValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
EXCEP

cat > "D:\project\mock_dsp_demo\llm-platform\src\main\java\com\llm\testplatform\exception\ExecutionException.java" << 'EXCEP'
package com.llm.testplatform.exception;

public class ExecutionException extends TestPlatformException {
    public ExecutionException(String message) {
        super(message);
    }
    public ExecutionException(String message, Throwable cause) {
        super(message, cause);
    }
}
EXCEP

cat > "D:\project\mock_dsp_demo\llm-platform\src\main\java\com\llm\testplatform\exception\LlmException.java" << 'EXCEP'
package com.llm.testplatform.exception;

public class LlmException extends TestPlatformException {
    public LlmException(String message) {
        super(message);
    }
    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
EXCEP

echo "异常类拆分完成"
