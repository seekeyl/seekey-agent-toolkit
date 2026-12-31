#!/bin/sh
# 最小示例检查脚本：文件非空且不含禁用词时返回 0，否则返回 1。
# 用法：scripts/check.sh <file>
set -eu
file="${1:-}"
if [ -z "$file" ] || [ ! -f "$file" ]; then
  echo "usage: check.sh <file>" >&2
  exit 2
fi
if [ ! -s "$file" ]; then
  echo "FAIL: file is empty: $file" >&2
  exit 1
fi
if grep -Eiq 'TODO|TBD|PLACEHOLDER|待填|待补充|待定' "$file"; then
  echo "FAIL: placeholder found in $file" >&2
  exit 1
fi
echo "PASS: $file"
