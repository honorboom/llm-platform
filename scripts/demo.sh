#!/bin/bash

# LLM 测试平台完整演示脚本
# 使用说明：bash scripts/demo.sh

set -e

API_URL="http://localhost:8080"
PROJECT_NAME="Demo Project"
BASE_URL="https://demo.example.com"

echo "=========================================="
echo "LLM 测试平台完整演示"
echo "=========================================="
echo ""

# 检查 API 服务是否可用
echo "[1/5] 检查 API 服务..."
for i in {1..10}; do
    if curl -s "$API_URL/api/projects" > /dev/null 2>&1; then
        echo "✓ API 服务正常"
        break
    fi
    if [ $i -eq 10 ]; then
        echo "✗ API 服务不可用，请检查是否已启动"
        exit 1
    fi
    sleep 1
done

# 1. 创建项目
echo ""
echo "[2/5] 创建项目..."
PROJECT_RESPONSE=$(curl -s -X POST "$API_URL/api/projects" \
  -H "Content-Type: application/json" \
  -d '{
    "name": "'"$PROJECT_NAME"'",
    "baseUrl": "'"$BASE_URL"'",
    "allowedDomains": ["example.com", "api.example.com"]
  }')

PROJECT_ID=$(echo "$PROJECT_RESPONSE" | jq -r '.id // empty')
if [ -z "$PROJECT_ID" ]; then
    echo "✗ 创建项目失败"
    echo "$PROJECT_RESPONSE"
    exit 1
fi
echo "✓ 项目已创建: $PROJECT_ID"

# 2. 保存测试用例（从示例文件）
echo ""
echo "[3/5] 保存示例测试用例..."
if [ -f "examples/login_smoke.json" ]; then
    DSL_JSON=$(cat examples/login_smoke.json)
    TESTCASE_RESPONSE=$(curl -s -X POST "$API_URL/api/testcases" \
      -H "Content-Type: application/json" \
      -d '{
        "projectId": "'"$PROJECT_ID"'",
        "name": "Login Smoke Test",
        "dslJson": '"$(echo "$DSL_JSON" | jq -Rs .)"'
      }')
    TESTCASE_ID=$(echo "$TESTCASE_RESPONSE" | jq -r '.id // empty')
    if [ ! -z "$TESTCASE_ID" ]; then
        echo "✓ 测试用例已保存: $TESTCASE_ID"
    else
        echo "⚠ 测试用例保存失败，继续演示"
    fi
fi

# 3. 提交测试运行
echo ""
echo "[4/5] 提交测试运行..."

# 尝试基于保存的测试用例运行
if [ ! -z "$TESTCASE_ID" ]; then
    echo "  使用已保存的测试用例运行..."
    RUN_RESPONSE=$(curl -s -X POST "$API_URL/api/runs" \
      -H "Content-Type: application/json" \
      -d '{
        "projectId": "'"$PROJECT_ID"'",
        "testcaseId": "'"$TESTCASE_ID"'"
      }')
else
    # 基于意图文本运行（需要 LLM）
    echo "  基于意图文本生成 DSL..."
    RUN_RESPONSE=$(curl -s -X POST "$API_URL/api/runs" \
      -H "Content-Type: application/json" \
      -d '{
        "projectId": "'"$PROJECT_ID"'",
        "intentText": "请自动化测试登录页面是否正确加载，需要检查登录表单的可见性"
      }')
fi

RUN_ID=$(echo "$RUN_RESPONSE" | jq -r '.id // empty')
if [ -z "$RUN_ID" ]; then
    echo "✗ 提交运行失败"
    echo "$RUN_RESPONSE"
    exit 1
fi
echo "✓ 运行已提交: $RUN_ID"

# 4. 轮询查询状态
echo ""
echo "[5/5] 等待运行完成..."
echo ""

for i in {1..120}; do
    RUN_STATUS=$(curl -s "$API_URL/api/runs/$RUN_ID" 2>/dev/null)
    STATUS=$(echo "$RUN_STATUS" | jq -r '.status // "UNKNOWN"')
    RESULT=$(echo "$RUN_STATUS" | jq -r '.result // "PENDING"')

    # 显示进度
    if [ $((i % 10)) -eq 0 ] || [ "$STATUS" = "DONE" ] || [ "$STATUS" = "ERROR" ]; then
        echo "[$i/120] 状态: $STATUS, 结果: $RESULT"
    fi

    if [ "$STATUS" = "DONE" ] || [ "$STATUS" = "ERROR" ]; then
        break
    fi

    sleep 1
done

echo ""
echo "=========================================="
echo "演示完成"
echo "=========================================="
echo ""
echo "运行结果："
echo "$RUN_STATUS" | jq .
echo ""
echo "查询步骤结果："
curl -s "$API_URL/api/runs/$RUN_ID/steps" | jq .
echo ""
echo "打开浏览器查看详情："
echo "  http://localhost:8080/ui/runs/$RUN_ID"
echo ""
