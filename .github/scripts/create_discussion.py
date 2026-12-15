#!/usr/bin/env python3
"""在 GitHub Discussions 发布版本公告。

同一标题的公告已存在时跳过；优先使用指定分类，
遇到权限限制（例如 Announcement 分类要求 maintain 权限）时回退到备用分类。
"""

import argparse
import json
import os
import sys
import urllib.error
import urllib.request
from pathlib import Path


API_URL = "https://api.github.com/graphql"

REPO_QUERY = """
query($owner: String!, $name: String!) {
  repository(owner: $owner, name: $name) {
    id
    discussionCategories(first: 25) {
      nodes { id name slug }
    }
    discussions(first: 100, orderBy: {field: CREATED_AT, direction: DESC}) {
      nodes { title url }
    }
  }
}
"""

CREATE_MUTATION = """
mutation($input: CreateDiscussionInput!) {
  createDiscussion(input: $input) {
    discussion { id title url }
  }
}
"""


def graphql(token: str, query: str, variables: dict) -> dict:
    payload = json.dumps({"query": query, "variables": variables}).encode("utf-8")
    request = urllib.request.Request(
        API_URL,
        data=payload,
        method="POST",
        headers={
            "Authorization": f"Bearer {token}",
            "Content-Type": "application/json",
            "Accept": "application/vnd.github+json",
        },
    )
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            body = json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"GitHub API {error.code}: {detail}") from error
    if body.get("errors"):
        messages = "; ".join(
            item.get("message", str(item)) for item in body["errors"]
        )
        raise RuntimeError(f"GraphQL 错误：{messages}")
    return body["data"]


def find_category(categories: list[dict], wanted: str | None) -> dict | None:
    if not wanted:
        return None
    target = wanted.strip().lower()
    for category in categories:
        if category["slug"].lower() == target or category["name"].lower() == target:
            return category
    return None


def main() -> None:
    parser = argparse.ArgumentParser(description="在 GitHub Discussions 发布版本公告")
    parser.add_argument("--repo", default=os.environ.get("GITHUB_REPOSITORY"))
    parser.add_argument("--category", default="Announcements")
    parser.add_argument("--fallback-category", default="General")
    parser.add_argument("--title", required=True)
    parser.add_argument("--body-file", required=True, type=Path)
    parser.add_argument("--token", default=os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN"))
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()

    if not args.repo or "/" not in args.repo:
        parser.error("--repo 需要 owner/repo 或设置 GITHUB_REPOSITORY")
    if not args.token:
        parser.error("缺少 GH_TOKEN 或 GITHUB_TOKEN")

    owner, name = args.repo.split("/", 1)
    body = args.body_file.read_text(encoding="utf-8")
    repo_data = graphql(args.token, REPO_QUERY, {"owner": owner, "name": name})["repository"]
    categories = repo_data["discussionCategories"]["nodes"]

    for discussion in repo_data["discussions"]["nodes"]:
        if discussion["title"] == args.title:
            print(f"公告已存在，跳过：{discussion['url']}")
            return

    wanted_categories = [args.category, args.fallback_category]
    candidates = []
    for wanted in wanted_categories:
        category = find_category(categories, wanted)
        if category and category not in candidates:
            candidates.append(category)
    if not candidates:
        raise RuntimeError(
            f"未找到分类 {wanted_categories}；可用分类："
            + ", ".join(item["name"] for item in categories)
        )

    if args.dry_run:
        print(
            f"试运行：将在 {owner}/{name} 创建讨论《{args.title}》，"
            f"候选分类：{', '.join(item['name'] for item in candidates)}"
        )
        return

    last_error: Exception | None = None
    for category in candidates:
        try:
            payload = {
                "input": {
                    "repositoryId": repo_data["id"],
                    "categoryId": category["id"],
                    "title": args.title,
                    "body": body,
                }
            }
            created = graphql(args.token, CREATE_MUTATION, payload)
            discussion = created["createDiscussion"]["discussion"]
            print(f"已创建公告：{discussion['url']}")
            return
        except RuntimeError as error:
            last_error = error
            print(
                f"::warning::在分类 {category['name']} 创建公告失败：{error}",
                file=sys.stderr,
            )

    if last_error:
        raise last_error


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(f"发布 Discussions 公告失败：{error}", file=sys.stderr)
        sys.exit(1)
