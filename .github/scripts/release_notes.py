#!/usr/bin/env python3
"""根据 Git 提交记录生成发布说明、开发者贡献度与变更清单。

提交信息遵循 conventional commits；按类型归档到中文分组，
并按作者汇总提交次数、增删行数与具体变更。
"""

import argparse
import re
import subprocess
from collections import defaultdict
from pathlib import Path


TYPE_GROUPS = [
    ("feat", "新功能"),
    ("fix", "修复"),
    ("perf", "性能"),
    ("refactor", "重构"),
    ("docs", "文档"),
    ("test", "测试"),
    ("build", "构建与持续集成"),
    ("ci", "构建与持续集成"),
    ("style", "维护与其他"),
    ("chore", "维护与其他"),
    ("revert", "维护与其他"),
]
GROUP_ORDER = list(dict.fromkeys(group for _, group in TYPE_GROUPS)) + ["其他变更"]
TYPE_TO_GROUP = dict(TYPE_GROUPS)

TAG_RELEASE_RE = re.compile(r"^v(\d+\.\d+\.\d+)(-r)?$")
TAG_DEBUG_RE = re.compile(r"^v(\d+\.\d+\.\d+)-d$")
NOREPLY_EMAIL_RE = re.compile(
    r"^(?:\d+\+)?([A-Za-z0-9-]+)@users\.noreply\.github\.com$"
)
CONVENTIONAL_RE = re.compile(r"^([A-Za-z]+)(?:\([^)]*\))?!?:\s*(.+)$")


def git(*args: str) -> str:
    result = subprocess.run(
        ["git", *args],
        check=True,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    return result.stdout


def tag_version(tag: str, pattern: re.Pattern[str]) -> tuple[int, int, int] | None:
    match = pattern.match(tag)
    if match is None:
        return None
    return tuple(int(part) for part in match.group(1).split("."))


def previous_tag(tag: str, kind: str) -> str | None:
    """按版本号取低于当前标签的最近同类型标签，调试版没有历史时退回正式标签。"""
    current_pattern = TAG_DEBUG_RE if kind == "debug" else TAG_RELEASE_RE
    current_version = tag_version(tag, current_pattern)
    if current_version is None:
        return None

    tags = [line.strip() for line in git("tag", "--list").splitlines() if line.strip()]

    def latest_before(pattern: re.Pattern[str]) -> str | None:
        candidates: list[tuple[tuple[int, int, int], str]] = []
        for item in tags:
            version = tag_version(item, pattern)
            if version is None or version >= current_version:
                continue
            candidates.append((version, item))
        if not candidates:
            return None
        candidates.sort(key=lambda candidate: (candidate[0], candidate[1]))
        return candidates[-1][1]

    if kind == "debug":
        debug_tag = latest_before(TAG_DEBUG_RE)
        if debug_tag is not None:
            return debug_tag
    return latest_before(TAG_RELEASE_RE)


def collect_commits(rev_range: str) -> list[dict]:
    """读取提交与 numstat，归集每个提交的增删行数。"""
    output = git(
        "log",
        "--no-merges",
        "--pretty=format:%H\x1f%an\x1f%ae\x1f%s",
        "--numstat",
        rev_range,
    )
    commits: list[dict] = []
    current: dict | None = None
    for line in output.splitlines():
        if "\x1f" in line:
            sha, author, email, subject = line.split("\x1f", 3)
            current = {
                "sha": sha,
                "author": author,
                "email": email,
                "subject": subject,
                "added": 0,
                "deleted": 0,
                "files": set(),
            }
            commits.append(current)
            continue
        if not line.strip() or current is None:
            continue
        parts = line.split("\t")
        if len(parts) < 3:
            continue
        added, deleted, path = parts[0], parts[1], parts[2]
        if added.isdigit():
            current["added"] += int(added)
        if deleted.isdigit():
            current["deleted"] += int(deleted)
        current["files"].add(path)
    return commits


def github_login(email: str) -> str | None:
    match = NOREPLY_EMAIL_RE.match(email.strip())
    return match.group(1) if match else None


def classify(subject: str) -> tuple[str, str]:
    """返回提交所属分组与去掉类型前缀后的标题。"""
    match = CONVENTIONAL_RE.match(subject)
    if not match:
        return "其他变更", subject
    group = TYPE_TO_GROUP.get(match.group(1).lower(), "其他变更")
    return group, match.group(2)


def build_notes(tag: str, kind: str, owner: str | None, manual_file: Path) -> str:
    prev = previous_tag(tag, kind)
    rev_range = f"{prev}..{tag}" if prev else tag
    commits = collect_commits(rev_range)

    grouped: dict[str, list[dict]] = defaultdict(list)
    for commit in commits:
        commit["group"], commit["title"] = classify(commit["subject"])
        grouped[commit["group"]].append(commit)

    authors: dict[str, dict] = {}
    for commit in commits:
        login = github_login(commit["email"])
        key = login.lower() if login else commit["author"].lower()
        if key not in authors:
            authors[key] = {
                "name": commit["author"],
                "login": login,
                "commits": [],
                "added": 0,
                "deleted": 0,
                "files": set(),
            }
        author = authors[key]
        if login and not author["login"]:
            author["login"] = login
        author["commits"].append(commit)
        author["added"] += commit["added"]
        author["deleted"] += commit["deleted"]
        author["files"].update(commit["files"])

    total_added = sum(item["added"] for item in authors.values())
    total_deleted = sum(item["deleted"] for item in authors.values())
    total_commits = len(commits)

    lines: list[str] = []
    if kind == "debug":
        lines.append("> 调试版构建，仅用于测试验证，签名与正式版不通用。")
        lines.append("")
    lines.append(
        f"> 标签 `{tag}`，对比上一版本 `{prev}`；共 {total_commits} 次提交，"
        f"{len(authors)} 位贡献者。"
    )
    if owner:
        lines.append(f"> 发布通知：@{owner} 新版本已发布，请查看版本说明。")
    lines.append("")

    if manual_file.is_file():
        manual = manual_file.read_text(encoding="utf-8").strip()
        if manual:
            lines.append("## 版本说明")
            lines.append("")
            lines.append(manual)
            lines.append("")

    lines.append("## 变更内容")
    lines.append("")
    if not commits:
        lines.append("- 本次发布没有新增提交。")
        lines.append("")
    for group in GROUP_ORDER:
        items = grouped.get(group)
        if not items:
            continue
        lines.append(f"### {group}")
        lines.append("")
        for commit in items:
            sha = commit["sha"][:7]
            lines.append(f"- {commit['title']}（`{sha}`）")
        lines.append("")

    lines.append("## 贡献者与变更统计")
    lines.append("")
    if not authors:
        lines.append("- 本次发布没有可统计的提交。")
        return "\n".join(lines).rstrip() + "\n"

    lines.append(
        f"合计新增 {total_added} 行、删除 {total_deleted} 行，"
        f"按提交次数排序如下。"
    )
    lines.append("")
    sorted_authors = sorted(
        authors.values(),
        key=lambda item: (-len(item["commits"]), item["name"].lower()),
    )
    for author in sorted_authors:
        count = len(author["commits"])
        share = (count / total_commits * 100) if total_commits else 0
        display = f"@{author['login']}" if author["login"] else author["name"]
        lines.append(f"### {display}")
        lines.append("")
        lines.append(
            f"- 贡献度：提交 {count} 次（占 {share:.1f}%），"
            f"新增 {author['added']} 行，删除 {author['deleted']} 行，"
            f"涉及 {len(author['files'])} 个文件"
        )
        lines.append("- 变更：")
        for commit in author["commits"]:
            sha = commit["sha"][:7]
            lines.append(f"  - `{sha}` {commit['title']}")
        lines.append("")
    return "\n".join(lines).rstrip() + "\n"


def main() -> None:
    parser = argparse.ArgumentParser(description="生成发布说明与贡献者统计")
    parser.add_argument("--tag", required=True, help="当前标签名")
    parser.add_argument("--kind", choices=["release", "debug"], required=True)
    parser.add_argument("--owner", help="仓库所有者，用于发布通知 @")
    parser.add_argument("--manual", help="人工版本说明文件路径")
    parser.add_argument("--output", required=True, help="输出 Markdown 路径")
    args = parser.parse_args()

    manual_file = (
        Path(args.manual)
        if args.manual
        else Path("docs/releases") / f"{args.tag}.md"
    )
    notes = build_notes(args.tag, args.kind, args.owner, manual_file)
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(notes, encoding="utf-8")
    print(notes)


if __name__ == "__main__":
    main()
