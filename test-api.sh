#!/bin/bash
# LLM 测试平台 API 测试脚本
# 这个脚本测试所有主要的后端 API 接口

API_BASE_URL="http://localhost:8081/api"
PROJECT_ID=""
TESTCASE_ID=""
RUN_ID=""

# 颜色定义
GREEN='\033[0;32m'
RED='\033[0;31m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

echo "======================================"
echo "LLM 测试平台 API 集成测试"
echo "======================================"

# 1. 创建项目
echo -e "\n${YELLOW}[1] 创建项目${NC}"
response=$(curl -s -X POST "$API_BASE_URL/projects" \
  -H "Content-Type: application/json" \
  -d '{
    "name": "E2E 测试套件",
    "baseUrl": "https://example.com",
    "allowedDomains": ["example.com", "api.example.com"],
    "environment": "test",
    "description": "自动化测试项目"
  }')

echo "响应: $response"
PROJECT_ID=$(echo "$response" | grep -o '"id":"[^"]*' | head -1 | cut -d'"' -f4)
if [ -n "$PROJECT_ID" ]; then
  echo -e "${GREEN}✓ 项目创建成功: $PROJECT_ID${NC}"
else
  echo -e "${RED}✗ 项目创建失败${NC}"
  exit 1
fi

# 2. 获取项目列表
echo -e "\n${YELLOW}[2] 获取项目列表${NC}"
curl -s -X GET "$API_BASE_URL/projects" \
  -H "Content-Type: application/json" | python3 -m json.tool

# 3. 获取单个项目详情
echo -e "\n${YELLOW}[3] 获取项目详情${NC}"
curl -s -X GET "$API_BASE_URL/projects/$PROJECT_ID" \
  -H "Content-Type: application/json" | python3 -m json.tool

# 4. 创建测试用例（使用 DSL）
echo -e "\n${YELLOW}[4] 创建测试用例${NC}"
response=$(curl -s -X POST "$API_BASE_URL/testcases" \
  -H "Content-Type: application/json" \
  -d "{
    \"projectId\": \"$PROJECT_ID\",
    \"name\": \"登录测试用例\",
    \"description\": \"测试用户登录功能\",
    \"tags\": [\"smoke\", \"critical\"],
    \"dslJson\": \"{\\\"meta\\\":{\\\"name\\\":\\\"登录测试\\\",\\\"version\\\":1},\\\"steps\\\":[{\\\"id\\\":\\\"s1\\\",\\\"type\\\":\\\"ui.goto\\\",\\\"params\\\":{\\\"url\\\":\\\"/login\\\"}}]}\"
  }")

echo "响应: $response"
TESTCASE_ID=$(echo "$response" | grep -o '"id":"[^"]*' | head -1 | cut -d'"' -f4)
if [ -n "$TESTCASE_ID" ]; then
  echo -e "${GREEN}✓ 测试用例创建成功: $TESTCASE_ID${NC}"
else
  echo -e "${RED}✗ 测试用例创建失败${NC}"
fi

# 5. 列表测试用例
echo -e "\n${YELLOW}[5] 列表测试用例${NC}"
curl -s -X GET "$API_BASE_URL/testcases?projectId=$PROJECT_ID" \
  -H "Content-Type: application/json" | python3 -m json.tool

# 6. 基于已保存的测试用例创建运行
echo -e "\n${YELLOW}[6] 基于测试用例创建运行${NC}"
response=$(curl -s -X POST "$API_BASE_URL/runs" \
  -H "Content-Type: application/json" \
  -d "{
    \"projectId\": \"$PROJECT_ID\",
    \"testcaseId\": \"$TESTCASE_ID\",
    \"triggeredBy\": \"manual\"
  }")

echo "响应: $response"
RUN_ID=$(echo "$response" | grep -o '"id":"[^"]*' | head -1 | cut -d'"' -f4)
if [ -n "$RUN_ID" ]; then
  echo -e "${GREEN}✓ 运行创建成功: $RUN_ID${NC}"
else
  echo -e "${RED}✗ 运行创建失败${NC}"
fi

# 7. 获取运行详情
echo -e "\n${YELLOW}[7] 获取运行详情 (需要等待 2-3 秒让 Worker 处理)${NC}"
sleep 2
curl -s -X GET "$API_BASE_URL/runs/$RUN_ID" \
  -H "Content-Type: application/json" | python3 -m json.tool

# 8. 获取运行的步骤
echo -e "\n${YELLOW}[8] 获取运行步骤详情${NC}"
curl -s -X GET "$API_BASE_URL/runs/$RUN_ID/steps" \
  -H "Content-Type: application/json" | python3 -m json.tool

# 9. 列表所有运行
echo -e "\n${YELLOW}[9] 列表所有运行${NC}"
curl -s -X GET "$API_BASE_URL/runs?projectId=$PROJECT_ID" \
  -H "Content-Type: application/json" | python3 -m json.tool

# 10. 测试连接
echo -e "\n${YELLOW}[10] 测试项目连接${NC}"
curl -s -X POST "$API_BASE_URL/projects/$PROJECT_ID/test-connectivity" \
  -H "Content-Type: application/json" | python3 -m json.tool

echo -e "\n${GREEN}====== 所有 API 测试完成 ======${NC}"
