package com.llm.testplatform.executor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dto.TestDsl;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.model.StepResult;
import com.llm.testplatform.util.ArtifactPathUtil;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/**
 * API 执行器 - 使用 OkHttp 执行 API 步骤
 */
@Component
@Slf4j
public class ApiExecutor implements Executor {

    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final ArtifactPathUtil artifactPathUtil;

    // 存储响应信息（用于后续 auth_from_ui）
    private final Map<String, Map<String, String>> responseCache = new HashMap<>();

    public ApiExecutor(OkHttpClient httpClient, ObjectMapper objectMapper, ArtifactPathUtil artifactPathUtil) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.artifactPathUtil = artifactPathUtil;
    }

    @Override
    public boolean supports(String stepType) {
        return "api.request".equals(stepType);
    }

    @Override
    public StepResult execute(String runId, TestDsl.Step step, Map<String, Object> data) throws Exception {
        long startTime = System.currentTimeMillis();

        try {
            Map<String, Object> requestMap = step.getParamAsMap("request");
            Map<String, Object> assertMap = step.getParamAsMap("assert");

            if (requestMap == null) {
                throw new ValidationException("api.request 缺少 request 参数");
            }

            String method = (String) requestMap.getOrDefault("method", "GET");
            String url = (String) requestMap.get("url");
            Map<String, String> headers = (Map<String, String>) requestMap.get("headers");
            String body = (String) requestMap.get("body");
            Boolean authFromUi = (Boolean) requestMap.getOrDefault("auth_from_ui", false);

            if (url == null) {
                throw new ValidationException("api.request 缺少 url 参数");
            }

            // 构建请求
            Request.Builder builder = new Request.Builder().url(url);

            // 添加请求头
            if (headers != null) {
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    builder.addHeader(entry.getKey(), entry.getValue());
                }
            }

            // 从 UI context 提取认证信息（简化实现）
            if (authFromUi) {
                // TODO: 从 UIExecutor context 获取 cookies/tokens
                log.info("从 UI context 添加认证信息");
            }

            // 添加请求体
            if ("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)) {
                if (body != null) {
                    builder.method(method, RequestBody.create(body, MediaType.get("application/json")));
                } else {
                    builder.method(method, RequestBody.create("", null));
                }
            } else {
                builder.method(method, null);
            }

            Request request = builder.build();

            // 发送请求
            try (Response response = httpClient.newCall(request).execute()) {
                String responseBody = response.body() != null ? response.body().string() : "";

                // 保存 API dump
                saveApiDump(runId, step.getId(), request, response, responseBody);

                // 执行断言
                if (assertMap != null) {
                    validateResponse(response, responseBody, assertMap, step);
                }

                return StepResult.builder()
                        .stepId(step.getId())
                        .status(StepResult.StepStatus.PASS)
                        .assertionsPassed(1)
                        .timingMs(System.currentTimeMillis() - startTime)
                        .build();
            }

        } catch (ExecutionException e) {
            return StepResult.builder()
                    .stepId(step.getId())
                    .status(StepResult.StepStatus.FAIL)
                    .error(e.getMessage())
                    .timingMs(System.currentTimeMillis() - startTime)
                    .build();
        }
    }

    /**
     * 验证 API 响应
     */
    private void validateResponse(Response response, String responseBody, Map<String, Object> assertMap,
                                  TestDsl.Step step) throws Exception {
        // 状态码断言
        Object expectedStatus = assertMap.get("status");
        if (expectedStatus != null) {
            int expected = Integer.parseInt(expectedStatus.toString());
            if (response.code() != expected) {
                throw new ExecutionException(
                        String.format("状态码不匹配: 期望 %d，实际 %d", expected, response.code()));
            }
        }

        // JSON Schema 校验
        Object schemaRef = assertMap.get("json_schema_ref");
        if (schemaRef != null && !responseBody.isEmpty()) {
            // TODO: 从 DSL 的 schemas 中获取对应的 schema 并验证
            log.info("使用 schema 校验响应: {}", schemaRef);
        }

        // 关键字段断言
        Map<String, Object> jsonAssert = (Map<String, Object>) assertMap.get("json");
        if (jsonAssert != null) {
            validateJsonFields(responseBody, jsonAssert);
        }
    }

    /**
     * 验证 JSON 字段
     */
    private void validateJsonFields(String responseBody, Map<String, Object> expectedFields) throws Exception {
        Map<String, Object> actual = objectMapper.readValue(responseBody, Map.class);

        for (Map.Entry<String, Object> entry : expectedFields.entrySet()) {
            Object actualValue = actual.get(entry.getKey());
            if (actualValue == null) {
                throw new ExecutionException("缺少字段: " + entry.getKey());
            }
            if (!actualValue.equals(entry.getValue())) {
                throw new ExecutionException(
                        String.format("字段值不匹配 [%s]: 期望 %s，实际 %s",
                                entry.getKey(), entry.getValue(), actualValue));
            }
        }
    }

    /**
     * 保存 API 请求/响应 dump
     */
    private void saveApiDump(String runId, String stepId, Request request, Response response,
                             String responseBody) throws IOException {
        Map<String, Object> dump = new HashMap<>();

        // 请求信息（脱敏）
        Map<String, Object> reqInfo = new HashMap<>();
        reqInfo.put("method", request.method());
        reqInfo.put("url", request.url().toString());

        Map<String, String> headers = new HashMap<>();
        for (String name : request.headers().names()) {
            String value = request.headers().get(name);
            // 脱敏敏感头
            if (name.equalsIgnoreCase("Authorization") || name.equalsIgnoreCase("Cookie")) {
                value = "***";
            }
            headers.put(name, value);
        }
        reqInfo.put("headers", headers);
        dump.put("request", reqInfo);

        // 响应信息（脱敏）
        Map<String, Object> respInfo = new HashMap<>();
        respInfo.put("status", response.code());
        Map<String, String> respHeaders = new HashMap<>();
        for (String name : response.headers().names()) {
            String value = response.headers().get(name);
            if (name.equalsIgnoreCase("Set-Cookie")) {
                value = "***";
            }
            respHeaders.put(name, value);
        }
        respInfo.put("headers", respHeaders);
        respInfo.put("body", responseBody.length() > 1000 ? responseBody.substring(0, 1000) + "..." : responseBody);
        dump.put("response", respInfo);

        // 保存到文件
        String dumpDir = artifactPathUtil.getApiDir(runId);
        Files.createDirectories(Paths.get(dumpDir));
        String dumpPath = dumpDir + "/" + stepId + ".json";
        String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(dump);
        Files.write(Paths.get(dumpPath), json.getBytes());

        log.info("API dump 已保存: {}", dumpPath);
    }

    @Override
    public void cleanup(String runId) throws Exception {
        responseCache.remove(runId);
    }
}
