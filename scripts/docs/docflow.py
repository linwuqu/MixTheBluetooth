#!/usr/bin/env python3
"""文档检查、提交、账本与记忆维护。

用法：
  python scripts/docs/docflow.py check
  python scripts/docs/docflow.py check --staged --strict
  python scripts/docs/docflow.py commit --staged -m "feat: ..."
  python scripts/docs/docflow.py ledger --seed 30 --write
  python scripts/docs/docflow.py memory card
  python scripts/docs/docflow.py memory index
  python scripts/docs/docflow.py memory confirm <id> --status confirmed
"""

from __future__ import annotations

import argparse
import fnmatch
import json
import re
import subprocess
import sys
from datetime import date
from pathlib import Path

ROOT = Path(
    subprocess.check_output(
        ["git", "rev-parse", "--show-toplevel"], text=True, encoding="utf-8"
    ).strip()
)
DOCS = ROOT / "docs"
MEMORY_DIR = DOCS / "04-审计与记忆" / "memory"
LEDGER = DOCS / "04-审计与记忆" / "LEDGER.md"
COMMITS_DIR = DOCS / "04-审计与记忆" / "commits"
TERMS_FILE = ROOT / "scripts" / "docs" / "terms.json"

TODAY = date.today().isoformat()
STATUS_ORDER = ["proposed", "confirmed", "implemented"]
STATUS_LABEL = {"proposed": "待确认", "confirmed": "已确认", "implemented": "已实现"}
TYPE_VALUES = {"fact", "decision", "constraint", "lesson"}
SCOPE_VALUES = {"auth", "connection", "cgm", "patch", "upload", "root", "build", "docs"}
CODE_SUFFIXES = {".kt", ".java", ".sq", ".sqm", ".gradle", ".kts", ".xml", ".json"}

LINK_RE = re.compile(r"(!?\[[^\]]*\]\()([^)]+)(\))")
INLINE_CODE_RE = re.compile(r"`[^`]*`")
URL_RE = re.compile(r"https?://\S+")
HEADING_RE = re.compile(r"^#{1,6}\s")
ATTR_RE = re.compile(r"\s+[\"'][^\"']*[\"']$")


def git(*args: str, check: bool = True) -> subprocess.CompletedProcess:
    return subprocess.run(
        ["git", "-c", "core.quotepath=false", *args],
        cwd=ROOT,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
        check=check,
    )


def rel(path: Path) -> str:
    return path.relative_to(ROOT).as_posix()


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8", newline="")


def staged_files() -> list[str]:
    out = git("diff", "--cached", "--name-only", "--diff-filter=ACMR").stdout
    return [line.strip() for line in out.splitlines() if line.strip()]


def lines_outside_fences(path: Path):
    in_fence = False
    for lineno, line in enumerate(read(path).splitlines(), 1):
        stripped = line.lstrip()
        if stripped.startswith("```") or stripped.startswith("~~~"):
            in_fence = not in_fence
            continue
        if not in_fence:
            yield lineno, line


def strip_inline_code(line: str) -> str:
    return INLINE_CODE_RE.sub(lambda m: " " * len(m.group(0)), line)


def strip_for_terms(line: str) -> str:
    # 术语检查看链接文字，不看链接地址。
    line = INLINE_CODE_RE.sub(lambda m: " " * len(m.group(0)), line)
    line = re.sub(r"\]\([^)]*\)", "]", line)
    line = URL_RE.sub(lambda m: " " * len(m.group(0)), line)
    return line


def parse_link_target(raw: str) -> tuple[str, str] | None:
    target = raw.strip()
    if target.startswith("<") and target.endswith(">"):
        target = target[1:-1].strip()
    target = ATTR_RE.sub("", target)
    if not target or target.startswith(("#", "http://", "https://", "mailto:", "data:", "tel:")):
        return None
    path_part, hash_mark, frag = target.partition("#")
    if not path_part:
        return None
    import urllib.parse

    return urllib.parse.unquote(path_part), hash_mark + frag


def resolve_target(md: Path, path_part: str) -> Path | None:
    p = Path(path_part)
    candidates: list[Path] = []
    if p.is_absolute():
        candidates.append(p.resolve())
    else:
        candidates.append((md.parent / p).resolve())
        candidates.append((ROOT / p).resolve())
        parts = [x for x in p.parts if x not in (".", "..")]
        if parts:
            candidates.append((ROOT / Path(*parts)).resolve())
    for cand in candidates:
        try:
            cand.relative_to(ROOT)
        except ValueError:
            continue
        if cand.exists():
            return cand
    return None


def line_ref_ok(target: Path, frag: str) -> tuple[bool, str]:
    if not frag.startswith("#L"):
        return True, ""
    m = re.match(r"^#L(\d+)(?:-L?(\d+))?$", frag)
    if not m:
        return True, ""
    if not target.is_file():
        return True, ""
    start = int(m.group(1))
    end = int(m.group(2) or start)
    total = len(read(target).splitlines())
    if start < 1 or end < start or end > total:
        return False, f"{rel(target)} 只有 {total} 行，引用为 L{start}-L{end}"
    return True, ""


# ── 链接检查 ────────────────────────────────────────────────


def markdown_files() -> list[Path]:
    files: list[Path] = []
    readme = ROOT / "README.md"
    if readme.exists():
        files.append(readme)
    files.extend(sorted(DOCS.rglob("*.md")))
    return files


def check_links(files: list[Path] | None = None) -> tuple[list[str], list[str]]:
    errors: list[str] = []
    warnings: list[str] = []
    for md in files or markdown_files():
        if not md.exists() or md.suffix != ".md":
            continue
        for lineno, line in lines_outside_fences(md):
            clean = strip_inline_code(line)
            for m in LINK_RE.finditer(clean):
                parsed = parse_link_target(m.group(2))
                if parsed is None:
                    continue
                path_part, frag = parsed
                target = resolve_target(md, path_part)
                if target is None:
                    errors.append(f"{rel(md)}:{lineno}: 链接目标不存在: {path_part}")
                    continue
                ok, msg = line_ref_ok(target, frag)
                if not ok:
                    errors.append(f"{rel(md)}:{lineno}: 行号越界: {msg}")
    return errors, warnings


# ── 术语检查 ────────────────────────────────────────────────


def load_terms() -> dict:
    return json.loads(read(TERMS_FILE))


def term_files() -> list[Path]:
    cfg = load_terms()
    files: list[Path] = []
    for pattern in cfg["include"]:
        for p in ROOT.glob(pattern):
            if p.is_file() and p.suffix == ".md":
                files.append(p)
    seen = set()
    out: list[Path] = []
    for p in sorted(files):
        r = rel(p)
        if r in seen:
            continue
        seen.add(r)
        if any(fnmatch.fnmatch(r, pat) for pat in cfg.get("exclude", [])):
            continue
        out.append(p)
    return out


def term_hits(files: list[Path] | None = None) -> tuple[list[str], list[str]]:
    cfg = load_terms()
    errors: list[str] = []
    warnings: list[str] = []
    for path in files or term_files():
        if not path.exists() or path.suffix != ".md":
            continue
        for lineno, line in enumerate(read(path).splitlines(), 1):
            text = strip_for_terms(line)
            for rule in cfg["rules"]:
                for _ in re.finditer(rule["pattern"], text):
                    msg = (
                        f"{rel(path)}:{lineno}: 「{rule['label']}」→「{rule['replacement']}」"
                    )
                    if rule["severity"] == "error":
                        errors.append(msg)
                    else:
                        warnings.append(msg)
    return errors, warnings


def fix_terms(files: list[Path] | None = None) -> int:
    cfg = load_terms()
    changed = 0
    token_re = re.compile(r"(`[^`]*`|\]\([^)]*\)|https?://\S+)")
    for path in files or term_files():
        if not path.exists() or path.suffix != ".md":
            continue
        text = read(path)
        out: list[str] = []
        for line in text.splitlines(keepends=True):
            parts = token_re.split(line)
            new_parts = list(parts)
            for i in range(0, len(parts), 2):
                segment = parts[i]
                for rule in cfg["rules"]:
                    if rule["severity"] != "error":
                        continue
                    segment, n = re.subn(rule["pattern"], rule["replacement"], segment)
                    changed += n
                new_parts[i] = segment
            out.append("".join(new_parts))
        new_text = "".join(out)
        if new_text != text:
            write(path, new_text)
    return changed


# ── 记忆 ────────────────────────────────────────────────────


def parse_scalar(value: str):
    value = value.strip()
    if not value:
        return []
    if value.startswith("[") and value.endswith("]"):
        inner = value[1:-1].strip()
        if not inner:
            return []
        return [x.strip().strip("\"'") for x in inner.split(",") if x.strip()]
    return value.strip("\"'")


def parse_frontmatter(path: Path) -> tuple[dict, str]:
    text = read(path)
    lines = text.splitlines()
    if not lines or lines[0].strip() != "---":
        raise ValueError("缺少 frontmatter（首行必须是 ---）")
    try:
        end = lines.index("---", 1)
    except ValueError:
        raise ValueError("frontmatter 没有闭合 ---")
    fm: dict = {}
    current: str | None = None
    for line in lines[1:end]:
        m = re.match(r"^(\s*)-\s+(.*)$", line)
        if m and current:
            fm.setdefault(current, [])
            if not isinstance(fm[current], list):
                fm[current] = [fm[current]]
            fm[current].append(m.group(2).strip().strip("\"'"))
            continue
        if ":" not in line:
            continue
        key, value = line.split(":", 1)
        key = key.strip()
        current = key
        parsed = parse_scalar(value)
        fm[key] = parsed
    body = "\n".join(lines[end + 1 :]).strip()
    return fm, body


def memory_files() -> list[Path]:
    if not MEMORY_DIR.exists():
        return []
    return sorted(p for p in MEMORY_DIR.glob("*.md") if p.name != "INDEX.md")


def parse_evidence(item: str) -> tuple[str, int | None, int | None]:
    path_part, _, frag = item.partition("#")
    start = end = None
    m = re.match(r"^L(\d+)(?:-L?(\d+))?$", frag)
    if m:
        start = int(m.group(1))
        end = int(m.group(2) or start)
    return path_part, start, end


def validate_memory(fm: dict, path: Path) -> list[str]:
    errors: list[str] = []
    required = ["id", "type", "scope", "status", "summary", "source_commits", "verified_at", "evidence"]
    for key in required:
        if key not in fm:
            errors.append(f"{rel(path)}: 缺少字段 {key}")
    if errors:
        return errors
    if fm["type"] not in TYPE_VALUES:
        errors.append(f"{rel(path)}: type={fm['type']} 不在 {sorted(TYPE_VALUES)}")
    if fm["scope"] not in SCOPE_VALUES:
        errors.append(f"{rel(path)}: scope={fm['scope']} 不在 {sorted(SCOPE_VALUES)}")
    if fm["status"] not in STATUS_ORDER:
        errors.append(f"{rel(path)}: status={fm['status']} 不在 {STATUS_ORDER}")
    if path.stem != fm["id"]:
        errors.append(f"{rel(path)}: 文件名 {path.stem} 与 id={fm['id']} 不一致")
    if not re.match(r"^\d{4}-\d{2}-\d{2}$", str(fm["verified_at"])):
        errors.append(f"{rel(path)}: verified_at 需为 YYYY-MM-DD")
    commits = fm["source_commits"]
    if isinstance(commits, str):
        commits = [commits]
    for c in commits:
        if not re.match(r"^[0-9a-f]{7,40}$", str(c)):
            errors.append(f"{rel(path)}: source_commits 含非法哈希 {c}")
            continue
        if git("cat-file", "-e", f"{c}^{{commit}}", check=False).returncode != 0:
            errors.append(f"{rel(path)}: source_commits 指向不存在的提交 {c}")
    evidence = fm["evidence"]
    if isinstance(evidence, str):
        evidence = [evidence]
    if fm["status"] == "implemented" and not evidence:
        errors.append(f"{rel(path)}: implemented 必须有证据")
    code_evidence = False
    for item in evidence:
        epath, start, end = parse_evidence(str(item))
        target = (ROOT / epath).resolve()
        if not target.exists():
            errors.append(f"{rel(path)}: evidence 文件不存在 {epath}")
            continue
        if target.suffix in CODE_SUFFIXES:
            code_evidence = True
        if start is not None:
            total = len(read(target).splitlines())
            if end is None or start < 1 or end < start or end > total:
                errors.append(f"{rel(path)}: evidence 行号越界 {item}（共 {total} 行）")
    if fm["status"] == "implemented" and evidence and not code_evidence:
        errors.append(f"{rel(path)}: implemented 的证据至少一条要指向代码文件")
    if fm["status"] in {"confirmed", "implemented"} and not commits:
        errors.append(f"{rel(path)}: {fm['status']} 至少关联一个提交")
    return errors


def check_memory() -> tuple[list[str], list[str]]:
    errors: list[str] = []
    warnings: list[str] = []
    for path in memory_files():
        try:
            fm, _ = parse_frontmatter(path)
        except ValueError as e:
            errors.append(f"{rel(path)}: {e}")
            continue
        errors.extend(validate_memory(fm, path))
    expected = memory_index_text()
    index = MEMORY_DIR / "INDEX.md"
    if not index.exists():
        warnings.append("memory/INDEX.md 不存在，运行 memory index 生成")
    elif read(index).strip() != expected.strip():
        warnings.append("memory/INDEX.md 与条目不一致，运行 memory index 更新")
    return errors, warnings


def memory_index_text() -> str:
    rows: dict[str, list[tuple[str, str, str, str]]] = {s: [] for s in STATUS_ORDER}
    for path in memory_files():
        try:
            fm, _ = parse_frontmatter(path)
        except ValueError:
            continue
        status = str(fm.get("status", "proposed"))
        if status not in rows:
            rows[status] = []
        commits = fm.get("source_commits", [])
        if isinstance(commits, str):
            commits = [commits]
        rows[status].append(
            (
                f"[{fm.get('id', path.stem)}]({path.name})",
                str(fm.get("scope", "")),
                str(fm.get("summary", "")),
                ", ".join(f"`{c}`" for c in commits),
            )
        )
    out = [
        "# 记忆索引",
        "",
        "> 由 `python scripts/docs/docflow.py memory index` 生成，勿手改。",
        "",
    ]
    for status in STATUS_ORDER:
        out.append(f"## {STATUS_LABEL[status]}（{status}）")
        out.append("")
        if not rows[status]:
            out.append("（无）")
        else:
            out.append("| ID | 范围 | 摘要 | 来源提交 |")
            out.append("|---|---|---|---|")
            for r in sorted(rows[status]):
                out.append("| " + " | ".join(r) + " |")
        out.append("")
    return "\n".join(out).rstrip() + "\n"


def write_memory_index() -> None:
    write(MEMORY_DIR / "INDEX.md", memory_index_text())


def memory_card_text(
    scope: str | None = None,
    ids: list[str] | None = None,
    full: bool = False,
) -> str:
    proposed = []
    wanted = set(ids or [])
    for path in memory_files():
        try:
            fm, body = parse_frontmatter(path)
        except ValueError:
            continue
        if fm.get("status") != "proposed":
            continue
        if scope and fm.get("scope") != scope:
            continue
        if wanted and str(fm.get("id", path.stem)) not in wanted:
            continue
        proposed.append((fm, body, path))
    if not proposed:
        return "没有待确认记忆。\n"
    out = [
        "# 记忆确认卡",
        "",
        f"共 {len(proposed)} 条。回复：`确认 <id>` / `改 <id>：<新表述>` / `删除 <id>`",
        "",
    ]
    for fm, body, path in sorted(
        proposed, key=lambda x: (str(x[0].get("scope", "")), str(x[0].get("id", "")))
    ):
        commits = fm.get("source_commits", [])
        if isinstance(commits, str):
            commits = [commits]
        ev = fm.get("evidence", [])
        if isinstance(ev, str):
            ev = [ev]
        out.append(f"## {fm.get('id', path.stem)}")
        out.append("")
        out.append(f"- 类型：{fm.get('type', '')} / 范围：{fm.get('scope', '')}")
        out.append(f"- 结论：{fm.get('summary', '')}")
        if not full:
            impact = str(fm.get("impact", "")).strip() or first_paragraph(body)
            if impact:
                out.append(f"- 影响：{impact}")
        out.append(f"- 来源提交：{', '.join(f'`{c}`' for c in commits) or '（无）'}")
        out.append(f"- 证据：{', '.join(f'`{e}`' for e in ev) or '（无）'}")
        out.append("")
        if full:
            out.append(body or "（正文为空）")
            out.append("")
    return "\n".join(out).rstrip() + "\n"


def first_paragraph(body: str) -> str:
    for block in body.split("\n\n"):
        text = " ".join(line.strip() for line in block.splitlines() if line.strip())
        if text:
            return text[:180] + ("…" if len(text) > 180 else "")
    return ""


def confirm_memory(ids: list[str], status: str) -> int:
    if status not in {"confirmed", "implemented"}:
        print("status 只能是 confirmed 或 implemented", file=sys.stderr)
        return 1
    changed = 0
    for mid in ids:
        path = MEMORY_DIR / f"{mid}.md"
        if not path.exists():
            print(f"找不到记忆：{mid}", file=sys.stderr)
            return 1
        fm, _ = parse_frontmatter(path)
        text = read(path)
        text2 = re.sub(r"^status:\s*\w+\s*$", f"status: {status}", text, count=1, flags=re.M)
        if text2 == text:
            print(f"{mid}: 未找到 status 字段", file=sys.stderr)
            return 1
        write(path, text2)
        fm2, _ = parse_frontmatter(path)
        errs = validate_memory(fm2, path)
        if errs:
            write(path, text)
            for e in errs:
                print(e, file=sys.stderr)
            print(f"{mid}: 校验失败，已回滚", file=sys.stderr)
            return 1
        changed += 1
    write_memory_index()
    print(f"已更新 {changed} 条记忆为 {status}，并刷新 INDEX.md")
    return 0


# ── 账本 ────────────────────────────────────────────────────


def subject_of(message: str) -> str:
    for line in message.splitlines():
        if line.strip():
            return line.strip()
    return ""


def type_of(subject: str) -> str:
    m = re.match(r"^([a-zA-Z]+)(?:\([^)]*\))?:", subject)
    if m:
        t = m.group(1).lower()
        if t in {"feat", "fix", "docs", "refactor", "test", "chore", "perf", "build", "ci", "style"}:
            return t
    return "change"


def slugify(text: str, limit: int = 40) -> str:
    text = re.sub(r"[\s/:：,，。；;!?！？（）()\[\]【】]+", "-", text).strip("-")
    return text[:limit].rstrip("-") or "commit"


def extract_trailer(message: str, key: str) -> str:
    out = git("log", "-1", "--format=%(trailers:key=%s,valueonly)" % key, check=False)
    # 这里仅作为后备，真正解析在下方 parse_trailers
    return out.stdout.strip()


def parse_trailers(message: str) -> dict[str, str]:
    trailers: dict[str, str] = {}
    for line in message.splitlines():
        m = re.match(r"^([A-Za-z-]+):\s*(.+)$", line)
        if m:
            trailers[m.group(1)] = m.group(2).strip()
    return trailers


def ensure_ledger() -> None:
    if LEDGER.exists():
        return
    write(
        LEDGER,
        "# 提交账本\n\n"
        "> 按月份分组，月内按提交顺序追加。`docs: 记账 <short>` 不入账。\n"
        "> 有决策、放弃项或约束的提交，另开 `commits/<short>-<slug>.md`。\n",
    )


def ledger_row(hash_: str, date_: str, subject: str, docs: str, memory: str, detail: Path | None) -> str:
    short = hash_[:7]
    commit_cell = (
        f"[`{short}`]({detail.relative_to(LEDGER.parent).as_posix()})"
        if detail
        else f"`{short}`"
    )
    subject = subject.replace("|", "\\|")
    return f"| {date_} | {commit_cell} | {type_of(subject)} | {subject} | {docs or '-'} | {memory or '-'} |"


def append_ledger_row(hash_: str, message: str, detail: Path | None = None) -> None:
    ensure_ledger()
    subject = subject_of(message)
    if subject.startswith("docs: 记账"):
        return
    date_ = git("show", "-s", "--format=%cs", hash_).stdout.strip()
    month = date_[:7]
    short = hash_[:7]
    text = read(LEDGER)
    if f"`{short}`" in text:
        return
    trailers = parse_trailers(message)
    docs = trailers.get("Docs", "")
    memory = trailers.get("Memory", "")
    row = ledger_row(hash_, date_, subject, docs, memory, detail)
    header = f"## {month}"
    if header in text:
        idx = text.index(header)
        nxt = text.find("\n## ", idx + len(header))
        block = text[idx : nxt if nxt != -1 else len(text)].rstrip()
        if "| 日期 | 提交 |" not in block:
            block += "\n\n| 日期 | 提交 | 类型 | 摘要 | 文档 | 记忆 |\n|---|---|---|---|---|---|"
        block += "\n" + row
        text = text[:idx] + block + ("\n\n" if nxt != -1 else "\n") + (text[nxt + 1 :] if nxt != -1 else "")
    else:
        block = (
            f"## {month}\n\n"
            "| 日期 | 提交 | 类型 | 摘要 | 文档 | 记忆 |\n"
            "|---|---|---|---|---|---|\n"
            f"{row}\n\n"
        )
        pos = text.find("\n## ")
        if pos == -1:
            text = text.rstrip() + "\n\n" + block
        else:
            text = text[:pos] + "\n\n" + block + text[pos + 1 :]
    write(LEDGER, text)


def write_detail(hash_: str, message: str, decision: str, rejected: str, constraint: str) -> Path | None:
    if not any([decision, rejected, constraint]):
        return None
    short = hash_[:7]
    subject = subject_of(message)
    path = COMMITS_DIR / f"{short}-{slugify(subject)}.md"
    out = [f"# {short} {subject}", ""]
    out.append(f"- 日期：{git('show', '-s', '--format=%cs', hash_).stdout.strip()}")
    out.append(f"- 类型：{type_of(subject)}")
    out.append("")
    if decision:
        out += ["## 决策", "", decision.strip(), ""]
    if rejected:
        out += ["## 放弃", "", rejected.strip(), ""]
    if constraint:
        out += ["## 约束", "", constraint.strip(), ""]
    write(path, "\n".join(out).rstrip() + "\n")
    return path


def update_memory_commits(mid: str, short: str) -> bool:
    path = MEMORY_DIR / f"{mid}.md"
    if not path.exists():
        return False
    text = read(path)
    lines = text.splitlines()
    if not lines or lines[0].strip() != "---":
        return False
    try:
        end = lines.index("---", 1)
    except ValueError:
        return False
    changed = False
    for i in range(1, end):
        m = re.match(r"^source_commits:\s*(.*)$", lines[i])
        if not m:
            continue
        value = m.group(1).strip()
        if value.startswith("[") and value.endswith("]"):
            inner = value[1:-1].strip()
            items = [x.strip().strip("\"'") for x in inner.split(",") if x.strip()]
            if short not in items:
                items.append(short)
                lines[i] = "source_commits: [" + ", ".join(items) + "]"
                changed = True
        elif value == "":
            j = i + 1
            existing = []
            while j < end and re.match(r"^\s+-\s+", lines[j]):
                existing.append(lines[j].split("-", 1)[1].strip().strip("\"'"))
                j += 1
            if short not in existing:
                lines.insert(j, f"  - {short}")
                changed = True
        break
    if changed:
        write(path, "\n".join(lines) + "\n")
    return changed


def seed_ledger(limit: int, do_write: bool) -> list[str]:
    fmt = (
        "%H%x1f%cs%x1f%s%x1f"
        "%(trailers:key=Docs,valueonly,separator=%x2C)%x1f"
        "%(trailers:key=Memory,valueonly,separator=%x2C)%x1f"
        "%(trailers:key=Decision,valueonly,separator=%x2C)%x1f"
        "%(trailers:key=Rejected,valueonly,separator=%x2C)%x1f"
        "%(trailers:key=Constraint,valueonly,separator=%x2C)%x1e"
    )
    out = git("log", f"-n{limit}", f"--format={fmt}").stdout
    rows: list[str] = []
    records = [r.strip("\r\n") for r in out.split("\x1e") if r.strip("\r\n")]
    for record in reversed(records):
        parts = [p.strip() for p in record.split("\x1f")]
        if len(parts) < 8:
            continue
        hash_, date_, subject, docs, memory, decision, rejected, constraint = parts[:8]
        subject = subject.lstrip("﻿")
        if subject.startswith("docs: 记账"):
            continue
        short = hash_[:7]
        if do_write:
            text = read(LEDGER) if LEDGER.exists() else ""
            if f"`{short}`" in text:
                continue
            detail = None
            if decision or rejected or constraint:
                detail = write_detail(hash_, subject, decision, rejected, constraint)
            append_ledger_row(hash_, f"{subject}\n\nDocs: {docs}\nMemory: {memory}", detail)
        else:
            rows.append(f"{short} {date_} {subject}")
    return rows


# ── 检查入口 ────────────────────────────────────────────────


def run_check(staged: bool = False, strict: bool = False, fix: bool = False, which: set[str] | None = None) -> int:
    which = which or {"links", "terms", "memory"}
    files: list[Path] | None = None
    term_scope: list[Path] | None = None
    if staged:
        files = [ROOT / p for p in staged_files() if (ROOT / p).suffix == ".md"]
        term_scope = [p for p in files if p.resolve() in {q.resolve() for q in term_files()}]
    if fix and "terms" in which:
        n = fix_terms(term_scope)
        if n:
            print(f"术语已替换 {n} 处")
    errors: list[str] = []
    warnings: list[str] = []
    if "links" in which:
        e, w = check_links(files)
        errors += e
        warnings += w
    if "terms" in which:
        e, w = term_hits(term_scope)
        errors += e
        warnings += w
    if "memory" in which:
        e, w = check_memory()
        errors += e
        warnings += w
    for msg in errors:
        print(f"ERROR {msg}")
    for msg in warnings:
        print(f"WARN  {msg}")
    if strict:
        errors += warnings
        warnings = []
    print(f"检查完成：{len(errors)} 个错误，{len(warnings)} 个警告")
    return 1 if errors else 0


# ── 提交 ────────────────────────────────────────────────────


def commit(args: argparse.Namespace) -> int:
    staged = staged_files()
    if not staged:
        print("暂存区为空；先 git add 需要提交的文件", file=sys.stderr)
        return 1
    if not args.allow_code:
        allowed = ("docs/", "scripts/")
        bad = [p for p in staged if not (p.startswith(allowed) or p == "README.md")]
        if bad:
            print("拒绝提交：暂存区含代码/其他文件。确认要一起提交时加 --allow-code：", file=sys.stderr)
            for p in bad:
                print(f"  {p}", file=sys.stderr)
            return 1
    rc = run_check(staged=True, strict=True, which={"links", "terms", "memory"})
    if rc:
        print("检查未通过，提交中止", file=sys.stderr)
        return rc

    docs = args.docs
    if docs is None:
        docs_list = [
            p
            for p in staged
            if p.endswith(".md")
            and not p.startswith("docs/04-审计与记忆/memory/")
            and not p.startswith("docs/04-审计与记忆/commits/")
            and p != "docs/04-审计与记忆/LEDGER.md"
        ]
        docs = ", ".join(docs_list)
    memory = args.memory
    if memory is None:
        ids = []
        for p in staged:
            if p.startswith("docs/04-审计与记忆/memory/") and p.endswith(".md"):
                try:
                    fm, _ = parse_frontmatter(ROOT / p)
                    if fm.get("id"):
                        ids.append(str(fm["id"]))
                except ValueError:
                    pass
        memory = ", ".join(ids)

    trailers = []
    if docs:
        trailers.append(f"Docs: {docs}")
    if memory:
        trailers.append(f"Memory: {memory}")
    if args.verified:
        trailers.append(f"Verified: {args.verified}")
    if args.rejected:
        trailers.append(f"Rejected: {args.rejected}")
    if args.constraint:
        trailers.append(f"Constraint: {args.constraint}")
    if args.decision:
        trailers.append(f"Decision: {args.decision}")

    message = args.message.rstrip()
    parts = [message]
    if trailers:
        parts.append("\n".join(trailers))
    if "Co-Authored-By:" not in message:
        parts.append("Co-Authored-By: Claude Code <noreply@anthropic.com>")
    full = "\n\n".join(parts) + "\n"
    proc = subprocess.run(
        ["git", "commit", "-F", "-"],
        cwd=ROOT,
        input=full,
        text=True,
        encoding="utf-8",
        capture_output=True,
    )
    if proc.returncode != 0:
        print(proc.stdout, file=sys.stderr)
        print(proc.stderr, file=sys.stderr)
        return 1
    hash_ = git("rev-parse", "HEAD").stdout.strip()
    short = hash_[:7]
    print(f"提交 {short}: {subject_of(message)}")

    if args.no_ledger:
        return 0
    detail = write_detail(hash_, full, args.decision, args.rejected, args.constraint)
    append_ledger_row(hash_, full, detail)
    touched = []
    if detail:
        touched.append(detail)
    if memory:
        for mid in [x.strip() for x in memory.split(",") if x.strip()]:
            if update_memory_commits(mid, short):
                touched.append(MEMORY_DIR / f"{mid}.md")
    if memory:
        write_memory_index()
        touched.append(MEMORY_DIR / "INDEX.md")
    if LEDGER.exists():
        touched.append(LEDGER)
    touched = [p for p in touched if p and p.exists()]
    if not touched:
        return 0
    git("add", *[rel(p) for p in touched])
    proc2 = subprocess.run(
        ["git", "commit", "-m", f"docs: 记账 {short}\n\nCo-Authored-By: Claude Code <noreply@anthropic.com>"],
        cwd=ROOT,
        text=True,
        encoding="utf-8",
        capture_output=True,
    )
    if proc2.returncode != 0:
        print("记账提交失败（主提交已完成）：", file=sys.stderr)
        print(proc2.stdout, file=sys.stderr)
        print(proc2.stderr, file=sys.stderr)
        return 1
    print(f"记账提交 {git('rev-parse', '--short', 'HEAD').stdout.strip()}")
    return 0


# ── CLI ─────────────────────────────────────────────────────


def main() -> int:
    parser = argparse.ArgumentParser(description="文档检查、提交、账本与记忆维护")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_check = sub.add_parser("check", help="检查链接、术语、记忆 schema")
    p_check.add_argument("--staged", action="store_true", help="只检查暂存的 Markdown")
    p_check.add_argument("--strict", action="store_true", help="警告也当错误")
    p_check.add_argument("--fix", action="store_true", help="自动替换确定性的术语错误")
    p_check.add_argument("--links", action="store_true")
    p_check.add_argument("--terms", action="store_true")
    p_check.add_argument("--memory", action="store_true")

    p_commit = sub.add_parser("commit", help="检查后提交，并更新账本/记忆")
    p_commit.add_argument("--staged", action="store_true", required=True, help="只提交暂存区")
    p_commit.add_argument("-m", "--message", required=True)
    p_commit.add_argument("--docs", help="Docs trailer；默认从暂存文档自动收集")
    p_commit.add_argument("--memory", help="Memory trailer；默认从暂存记忆自动收集")
    p_commit.add_argument("--verified", help="Verified trailer")
    p_commit.add_argument("--decision", help="决策详情，写入 commits/")
    p_commit.add_argument("--rejected", help="放弃项详情")
    p_commit.add_argument("--constraint", help="约束详情")
    p_commit.add_argument("--allow-code", action="store_true", help="允许暂存区含代码")
    p_commit.add_argument("--no-ledger", action="store_true", help="不写账本/记忆记账提交")

    p_ledger = sub.add_parser("ledger", help="账本")
    p_ledger.add_argument("--seed", type=int, metavar="N", help="从最近 N 个提交补行")
    p_ledger.add_argument("--write", action="store_true", help="真的写入")

    p_mem = sub.add_parser("memory", help="记忆")
    mem_sub = p_mem.add_subparsers(dest="mem_cmd", required=True)
    p_card = mem_sub.add_parser("card", help="输出待确认记忆卡")
    p_card.add_argument("--out", help="写入文件，默认打印")
    p_card.add_argument("--scope", help="只显示某个业务域")
    p_card.add_argument("--ids", help="逗号分隔的记忆 id")
    p_card.add_argument("--full", action="store_true", help="显示完整正文")
    mem_sub.add_parser("index", help="重建 INDEX.md")
    p_confirm = mem_sub.add_parser("confirm", help="确认记忆")
    p_confirm.add_argument("ids", nargs="+")
    p_confirm.add_argument("--status", default="confirmed", choices=["confirmed", "implemented"])

    args = parser.parse_args()
    if args.cmd == "check":
        which = set()
        if args.links:
            which.add("links")
        if args.terms:
            which.add("terms")
        if args.memory:
            which.add("memory")
        return run_check(args.staged, args.strict, args.fix, which or None)
    if args.cmd == "commit":
        return commit(args)
    if args.cmd == "ledger":
        if not args.seed:
            parser.error("ledger 需要 --seed N")
        rows = seed_ledger(args.seed, args.write)
        if not args.write:
            for r in rows:
                print(r)
            print(f"（预览 {len(rows)} 行；加 --write 写入）")
        else:
            print("账本已更新")
        return 0
    if args.cmd == "memory":
        if args.mem_cmd == "card":
            ids = [x.strip() for x in args.ids.split(",") if x.strip()] if args.ids else None
            text = memory_card_text(args.scope, ids, args.full)
            if args.out:
                write(ROOT / args.out, text)
                print(f"写入 {args.out}")
            else:
                print(text, end="")
            return 0
        if args.mem_cmd == "index":
            write_memory_index()
            print("INDEX.md 已刷新")
            return 0
        if args.mem_cmd == "confirm":
            return confirm_memory(args.ids, args.status)
    return 1


if __name__ == "__main__":
    sys.exit(main())
