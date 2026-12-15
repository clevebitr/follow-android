#!/usr/bin/env python3
"""滚动清理 GitHub Actions 缓存。

清理策略按优先级执行：
1. 按缓存键前缀分组，每组只保留最近使用的若干个条目；
2. 删除超过最长保留天数的条目；
3. 总量超过预算时，从最久未使用的条目开始删除。
"""

import argparse
import json
import os
import re
import sys
import urllib.request
from collections import defaultdict
from datetime import datetime, timezone
from pathlib import Path


API_ROOT = "https://api.github.com"
HASH_SUFFIX_RE = re.compile(r"-[0-9a-f]{7,}$")


def parse_time(value: str | None) -> datetime:
    if not value:
        return datetime.min.replace(tzinfo=timezone.utc)
    return datetime.fromisoformat(value.replace("Z", "+00:00"))


def group_key(key: str) -> str:
    return HASH_SUFFIX_RE.sub("", key)


def github_request(method: str, url: str, token: str) -> dict | list | None:
    request = urllib.request.Request(
        url,
        method=method,
        headers={
            "Authorization": f"Bearer {token}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
        },
    )
    with urllib.request.urlopen(request, timeout=60) as response:
        body = response.read()
    if not body:
        return None
    return json.loads(body)


def fetch_caches(repo: str, token: str) -> list[dict]:
    items: list[dict] = []
    page = 1
    while True:
        url = f"{API_ROOT}/repos/{repo}/actions/caches?per_page=100&page={page}"
        payload = github_request("GET", url, token) or {}
        caches = payload.get("actions_caches", []) if isinstance(payload, dict) else []
        if not caches:
            break
        items.extend(caches)
        if len(caches) < 100:
            break
        page += 1
    return items


def load_caches(path: Path) -> list[dict]:
    data = json.loads(path.read_text(encoding="utf-8"))
    if isinstance(data, dict):
        return data.get("actions_caches", [])
    return data


def normalize(items: list[dict]) -> list[dict]:
    caches = []
    for item in items:
        caches.append(
            {
                "id": int(item["id"]),
                "key": item.get("key", ""),
                "ref": item.get("ref", ""),
                "size": int(item.get("size_in_bytes") or 0),
                "created_at": parse_time(item.get("created_at")),
                "last_accessed_at": parse_time(
                    item.get("last_accessed_at") or item.get("created_at")
                ),
            }
        )
    return caches


def select_deletions(
    caches: list[dict],
    keep_per_group: int,
    max_age_days: int,
    max_total_gb: float,
) -> list[tuple[dict, str]]:
    now = datetime.now(timezone.utc)
    deletions: list[tuple[dict, str]] = []
    deleted_ids: set[int] = set()

    # 第一轮：每个前缀组只保留最近使用的 N 个。
    groups: dict[str, list[dict]] = defaultdict(list)
    for cache in caches:
        groups[group_key(cache["key"])].append(cache)
    for group in groups.values():
        group.sort(key=lambda item: item["last_accessed_at"], reverse=True)
        for cache in group[keep_per_group:]:
            deletions.append((cache, "超出每组保留数量"))
            deleted_ids.add(cache["id"])

    # 第二轮：清理长期未使用的条目。
    for cache in caches:
        if cache["id"] in deleted_ids:
            continue
        age_days = (now - cache["last_accessed_at"]).total_seconds() / 86400
        if age_days > max_age_days:
            deletions.append((cache, f"超过 {max_age_days} 天未使用"))
            deleted_ids.add(cache["id"])

    # 第三轮：总量超预算时按最近使用时间从旧到新删除。
    budget = int(max_total_gb * 1024 * 1024 * 1024)
    remaining = [item for item in caches if item["id"] not in deleted_ids]
    total = sum(item["size"] for item in remaining)
    remaining.sort(key=lambda item: item["last_accessed_at"])
    for cache in remaining:
        if total <= budget:
            break
        deletions.append((cache, "总量超过预算"))
        deleted_ids.add(cache["id"])
        total -= cache["size"]

    return deletions


def main() -> None:
    parser = argparse.ArgumentParser(description="滚动清理 GitHub Actions 缓存")
    parser.add_argument("--repo", help="owner/repo，在线模式必填")
    parser.add_argument("--token", default=os.environ.get("GH_TOKEN"))
    parser.add_argument("--input", type=Path, help="离线缓存列表 JSON，用于试跑")
    parser.add_argument("--keep-per-group", type=int, default=3)
    parser.add_argument("--max-age-days", type=int, default=30)
    parser.add_argument("--max-total-gb", type=float, default=8.0)
    parser.add_argument("--apply", action="store_true", help="真正调用 API 删除")
    parser.add_argument("--dry-run", action="store_true", help="只打印待删除条目")
    args = parser.parse_args()

    if args.input:
        items = load_caches(args.input)
    else:
        if not args.repo or not args.token:
            parser.error("在线模式需要 --repo 与 --token 或 GH_TOKEN")
        items = fetch_caches(args.repo, args.token)

    caches = normalize(items)
    deletions = select_deletions(
        caches,
        keep_per_group=args.keep_per_group,
        max_age_days=args.max_age_days,
        max_total_gb=args.max_total_gb,
    )

    total_before = sum(item["size"] for item in caches)
    print(
        f"缓存条目 {len(caches)} 个，共 {total_before / 1024 / 1024:.1f} MiB；"
        f"待清理 {len(deletions)} 个"
    )
    for cache, reason in deletions:
        print(f"  - #{cache['id']} {cache['key']} ({reason})")

    if args.dry_run or not args.apply:
        return
    if not args.repo:
        parser.error("--apply 需要提供 --repo")

    for cache, _ in deletions:
        url = f"{API_ROOT}/repos/{args.repo}/actions/caches/{cache['id']}"
        github_request("DELETE", url, args.token)
    deleted_size = sum(item["size"] for item, _ in deletions)
    print(
        f"已删除 {len(deletions)} 个条目，释放 {deleted_size / 1024 / 1024:.1f} MiB"
    )


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(f"清理缓存失败：{error}", file=sys.stderr)
        sys.exit(1)
