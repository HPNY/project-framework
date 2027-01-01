#!/usr/bin/env bash
# 校验 JaCoCo 覆盖率门槛。
#
# 读取以下五个模块（Maven 构建后生成）的 target/site/jacoco/jacoco.csv：
#   framework-core
#   framework-spring-boot-starter
#   framework-test
#   application
#   examples/demo-app
#
# 门槛可用环境变量覆盖（百分比）：
#   CORE_LINE_THRESHOLD=90       framework-core 行覆盖率
#   CORE_BRANCH_THRESHOLD=80     framework-core 分支覆盖率
#   STARTER_LINE_THRESHOLD=85    framework-spring-boot-starter 行覆盖率
#   STARTER_BRANCH_THRESHOLD=75  framework-spring-boot-starter 分支覆盖率
#   APP_LINE_THRESHOLD=85        application 行覆盖率
#   APP_BRANCH_THRESHOLD=60      application 分支覆盖率
#   TOTAL_LINE_THRESHOLD=85      五个模块汇总行覆盖率
#   TOTAL_BRANCH_THRESHOLD=75    五个模块汇总分支覆盖率
#
# 任一门槛未达标或任一 CSV 缺失时以非 0 退出。

set -euo pipefail
export LC_ALL=C

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

CORE_LINE_THRESHOLD="${CORE_LINE_THRESHOLD:-90}"
CORE_BRANCH_THRESHOLD="${CORE_BRANCH_THRESHOLD:-80}"
STARTER_LINE_THRESHOLD="${STARTER_LINE_THRESHOLD:-85}"
STARTER_BRANCH_THRESHOLD="${STARTER_BRANCH_THRESHOLD:-75}"
APP_LINE_THRESHOLD="${APP_LINE_THRESHOLD:-85}"
APP_BRANCH_THRESHOLD="${APP_BRANCH_THRESHOLD:-60}"
TOTAL_LINE_THRESHOLD="${TOTAL_LINE_THRESHOLD:-85}"
TOTAL_BRANCH_THRESHOLD="${TOTAL_BRANCH_THRESHOLD:-75}"

MODULES=(
  "framework-core"
  "framework-spring-boot-starter"
  "framework-test"
  "application"
  "examples/demo-app"
)

validate_threshold() {
  local name="$1"
  local value="$2"
  if ! awk -v v="$value" 'BEGIN { exit !(v ~ /^[0-9]+(\.[0-9]+)?$/ && v >= 0 && v <= 100) }'; then
    echo "ERROR: $name 必须是 0-100 之间的数值，当前为: $value" >&2
    exit 2
  fi
}

percent() {
  awk -v covered="$1" -v missed="$2" 'BEGIN {
    total = covered + missed;
    if (total == 0) {
      printf "100.00";
    } else {
      printf "%.2f", covered * 100 / total;
    }
  }'
}

meets() {
  awk -v actual="$1" -v minimum="$2" 'BEGIN { exit !(actual + 0 >= minimum + 0) }'
}

read_module_stats() {
  # 列顺序：GROUP,PACKAGE,CLASS,INSTRUCTION_MISSED,INSTRUCTION_COVERED,
  #         BRANCH_MISSED,BRANCH_COVERED,LINE_MISSED,LINE_COVERED,COMPLEXITY_MISSED,...
  # 严格要求 13 列：JaCoCo 对含逗号的字段会加引号，简单 -F',' 会错列；
  # 此时显式报错退出，比“静默算错覆盖率”更安全。
  awk -F',' 'NR > 1 {
    if (NF != 13) {
      printf "ERROR: %s 第 %d 行 CSV 列数为 %d，期望 13（字段可能含逗号/引号）\n", FILENAME, NR, NF > "/dev/stderr";
      bad = 1; exit 2;
    }
    lineMissed += $8; lineCovered += $9;
    branchMissed += $6; branchCovered += $7;
  } END {
    if (bad) { exit 2 }
    printf "%d %d %d %d\n", lineMissed, lineCovered, branchMissed, branchCovered
  }' "$1"
}

validate_threshold "CORE_LINE_THRESHOLD" "$CORE_LINE_THRESHOLD"
validate_threshold "CORE_BRANCH_THRESHOLD" "$CORE_BRANCH_THRESHOLD"
validate_threshold "STARTER_LINE_THRESHOLD" "$STARTER_LINE_THRESHOLD"
validate_threshold "STARTER_BRANCH_THRESHOLD" "$STARTER_BRANCH_THRESHOLD"
validate_threshold "APP_LINE_THRESHOLD" "$APP_LINE_THRESHOLD"
validate_threshold "APP_BRANCH_THRESHOLD" "$APP_BRANCH_THRESHOLD"
validate_threshold "TOTAL_LINE_THRESHOLD" "$TOTAL_LINE_THRESHOLD"
validate_threshold "TOTAL_BRANCH_THRESHOLD" "$TOTAL_BRANCH_THRESHOLD"

missing=0
for module in "${MODULES[@]}"; do
  csv="$ROOT_DIR/$module/target/site/jacoco/jacoco.csv"
  if [ ! -f "$csv" ]; then
    echo "ERROR: 缺少 JaCoCo 报告: $csv" >&2
    missing=1
  fi
done
if [ "$missing" -ne 0 ]; then
  echo "请先执行带 JaCoCo 报告的 Maven 构建，再运行本脚本。" >&2
  exit 1
fi

echo "JaCoCo 覆盖率汇总（根目录: $ROOT_DIR）"
printf "%-32s %-22s %s\n" "MODULE" "LINES (covered/total)" "BRANCHES (covered/total)"
printf "%-32s %-22s %s\n" "------" "---------------------" "-----------------------"

total_line_missed=0
total_line_covered=0
total_branch_missed=0
total_branch_covered=0
line_pcts=()
branch_pcts=()

for i in "${!MODULES[@]}"; do
  module="${MODULES[$i]}"
  csv="$ROOT_DIR/$module/target/site/jacoco/jacoco.csv"
  read -r line_missed line_covered branch_missed branch_covered <<< "$(read_module_stats "$csv")"
  total_line_missed=$((total_line_missed + line_missed))
  total_line_covered=$((total_line_covered + line_covered))
  total_branch_missed=$((total_branch_missed + branch_missed))
  total_branch_covered=$((total_branch_covered + branch_covered))
  line_total=$((line_covered + line_missed))
  branch_total=$((branch_covered + branch_missed))
  if [ "$line_total" -eq 0 ]; then
    echo "ERROR: JaCoCo 报告没有有效行覆盖数据: $csv" >&2
    exit 1
  fi
  line_pct="$(percent "$line_covered" "$line_missed")"
  branch_pct="$(percent "$branch_covered" "$branch_missed")"
  line_pcts[$i]="$line_pct"
  branch_pcts[$i]="$branch_pct"
  printf "%-32s %6d/%-6d %6s%%   %6d/%-6d %6s%%\n" \
    "$module" "$line_covered" "$line_total" "$line_pct" \
    "$branch_covered" "$branch_total" "$branch_pct"
done

total_line_total=$((total_line_covered + total_line_missed))
total_branch_total=$((total_branch_covered + total_branch_missed))
total_line_pct="$(percent "$total_line_covered" "$total_line_missed")"
total_branch_pct="$(percent "$total_branch_covered" "$total_branch_missed")"
printf "%-32s %6d/%-6d %6s%%   %6d/%-6d %6s%%\n" \
  "TOTAL" "$total_line_covered" "$total_line_total" "$total_line_pct" \
  "$total_branch_covered" "$total_branch_total" "$total_branch_pct"

echo
echo "门槛校验:"
failures=0
check_threshold() {
  local label="$1"
  local actual="$2"
  local minimum="$3"
  if meets "$actual" "$minimum"; then
    printf "  [PASS] %-30s 实际 %6s%% >= 门槛 %s%%\n" "$label" "$actual" "$minimum"
  else
    printf "  [FAIL] %-30s 实际 %6s%% <  门槛 %s%%\n" "$label" "$actual" "$minimum"
    failures=$((failures + 1))
  fi
}

check_threshold "framework-core 行覆盖率" "${line_pcts[0]}" "$CORE_LINE_THRESHOLD"
check_threshold "framework-core 分支覆盖率" "${branch_pcts[0]}" "$CORE_BRANCH_THRESHOLD"
check_threshold "framework-spring-boot-starter 行覆盖率" "${line_pcts[1]}" "$STARTER_LINE_THRESHOLD"
check_threshold "framework-spring-boot-starter 分支覆盖率" "${branch_pcts[1]}" "$STARTER_BRANCH_THRESHOLD"
check_threshold "application 行覆盖率" "${line_pcts[3]}" "$APP_LINE_THRESHOLD"
check_threshold "application 分支覆盖率" "${branch_pcts[3]}" "$APP_BRANCH_THRESHOLD"
check_threshold "TOTAL 行覆盖率" "$total_line_pct" "$TOTAL_LINE_THRESHOLD"
check_threshold "TOTAL 分支覆盖率" "$total_branch_pct" "$TOTAL_BRANCH_THRESHOLD"

if [ "$failures" -gt 0 ]; then
  echo "覆盖率门槛未通过：$failures 项低于阈值。"
  exit 1
fi
echo "所有覆盖率门槛通过。"
