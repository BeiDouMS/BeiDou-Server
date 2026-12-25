"""Read-only Java SQL inventory. No SQL text, credentials or source snippets in output."""
import argparse
import collections
import json
from pathlib import Path
import re
import subprocess

SOURCE = Path(__file__).resolve().parents[3] / "gms-server/src/main/java/org/gms"
# Lex strings separately from Java comments, including Java 21 text blocks.
TOKEN = re.compile(
    r'(?P<comment>//[^\n]*|/\*.*?\*/)|(?P<string>"""(?:\\.|(?!""").)*?"""|"(?:\\.|[^"\\])*")'
    r"|(?P<char>'(?:\\.|[^'\\])*')", re.DOTALL,
)
SQL = re.compile(
    r"^\s*(?:<script>\s*)?(?:SELECT\s+(?!(?:a|an|the)\s+)|INSERT\s+(?:IGNORE\s+)?INTO\b|"
    r"UPDATE\s+(?:IGNORE\s+)?[`\w.]+\s+(?:[\w`]+\s+)?(?:(?:(?:LEFT|RIGHT|INNER)\s+)?JOIN\b|SET\b|$)|"
    r"DELETE\s+(?:[\w`]+\s+)?FROM\b|REPLACE\s+INTO\b|SHOW\s+(?:DATABASES|TABLES|COLUMNS)\b|"
    r"(?:CREATE|ALTER|DROP|TRUNCATE)\s+(?:TEMPORARY\s+)?(?:TABLE|DATABASE|INDEX)\b)", re.I,
)
CALLS = {
    "getConnection": r"\.\s*getConnection\s*\(",
    "prepared": r"\.\s*prepareStatement\s*\(",
    "statement": r"\.\s*createStatement\s*\(",
    "annotation": r"@(?:org\.apache\.ibatis\.annotations\.)?(?:Select|Insert|Update|Delete)\s*\(",
    "baseMapper": r"\bextends\s+(?:com\.mybatisflex\.core\.)?BaseMapper\s*<",
}
CALLS = {key: re.compile(pattern) for key, pattern in CALLS.items()}


def scan(source):
    hits = collections.defaultdict(list)
    literals = []
    fragments = []

    def redact(match):
        if match.lastgroup == "string":
            quote = 3 if match[0].startswith('"""') else 1
            if SQL.match(match[0][quote:-quote]):
                literals.append(match.start())
            elif re.search(r"[?=<>]|\b(?:like|is null|between|in\s*\()", match[0][quote:-quote], re.I):
                fragments.append(match.start())
            return "§" + " " * (len(match[0]) - 1)
        return " " * len(match[0])

    # Mask all Java literals and comments, preserving character offsets.
    code = TOKEN.sub(redact, source)
    for name, pattern in CALLS.items():
        for match in pattern.finditer(code):
            hits[name].append(source.count("\n", 0, match.start()) + 1)
    for offset in fragments:
        if re.search(r"\.(?:where|and|or|having|apply|setSql|inSql)\s*\(\s*$", code[max(0, offset - 120):offset]):
            hits["wrapperSql"].append(source.count("\n", 0, offset) + 1)
    for offset in literals:
        line = source.count("\n", 0, offset) + 1
        hits["sqlStart"].append(line)
        # Candidates for human review only. Ignore literal + literal concatenation.
        stmt = code[code.rfind(";", 0, offset) + 1:].partition(";")[0]
        if re.search(r"\+\s*(?!\s|§|\+)|\.\s*append\s*\(\s*(?!\s|§)|"
                     r"\bString\s*\.\s*format\s*\(|\.\s*formatted\s*\(", stmt):
            hits["assembly"].append(line)
    return dict(hits)


def group(key):
    if key.startswith("dao/mapper/"):
        return "dao/mapper"
    folder = key.split("/")[0]
    if folder in ("controller", "service", "dao", "net", "client", "server", "scripting"):
        return folder
    return "other"


def inventory(include_details, tracked_only=False):
    summary = collections.defaultdict(collections.Counter)
    files = {}
    if not SOURCE.is_dir():
        raise SystemExit("找不到服务端 Java 源码目录")
    if tracked_only:
        names = subprocess.check_output(["git", "ls-files", "-z", "--", "*.java"], cwd=SOURCE)
        paths = (SOURCE / name for name in names.decode("utf-8").split("\0") if name)
    else:
        paths = SOURCE.rglob("*.java")
    for path in sorted(paths):
        key = path.relative_to(SOURCE).as_posix()
        hits = scan(path.read_text(encoding="utf-8-sig"))
        if hits and include_details:
            files[key] = hits
        for scope in ("total", group(key)):
            count = summary[scope]
            count["javaFiles"] += 1
            if hits.keys() & {"getConnection", "prepared", "statement"}:
                count["jdbcFiles"] += 1
            for metric, lines in hits.items():
                count[metric + "Files"] += 1
                count[metric] += len(lines)
    report = {"summary": summary}
    if include_details:
        report["hits"] = files
    return report


def self_test():
    sample = '''// "DELETE FROM ignored"
        /* @Update("UPDATE ignored SET key=1") */
        @Select("select code " + "from entries") String read();
        String sample = "text .getConnection() @Insert(";
        String multiline = """
            insert into audit_table values (?)
            """;
        String text = "select code from entries " + condition;
        builder.append("update flags set flag = ").append(flag);
        con.prepareStatement(text); con.createStatement();
        String ignored = "select a world";
        interface DataMapper extends BaseMapper<Data> {}
    '''
    assert scan(sample) == {
        "prepared": [10], "statement": [10], "annotation": [3], "baseMapper": [12],
        "sqlStart": [3, 5, 8, 9], "assembly": [8, 9],
    }
    assert not scan('/* "SELECT foo FROM bar" */ // .getConnection()')
    assert scan('"SELECT a.itemid FROM catalog a"') == {"sqlStart": [1]}
    assert scan('"UPDATE sample t JOIN other o ON t.id=o.id"') == {"sqlStart": [1]}
    assert scan('"DELETE a FROM sample a"') == {"sqlStart": [1]}
    assert scan('"SELECT name " + "FROM x"') == {"sqlStart": [1]}
    assert scan('"SELECT name FROM x" + where') == {"sqlStart": [1], "assembly": [1]}
    assert scan('query.where("id=?", key).and("scope = ?", scope);') == {"wrapperSql": [1, 1]}
    assert not scan('query.where(Filter.eq("id", key)); // query.or("a = ?")')
    print("OK")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--details", action="store_true", help="包含命中文件路径及行号")
    parser.add_argument("--self-test", action="store_true", help="仅执行本机自测")
    parser.add_argument("--tracked-only", action="store_true", help="仅读取 Git 已跟踪路径的工作树内容")
    parser.add_argument("--check", action="store_true", help="发现语句、注解或条件字符串时返回非零状态")
    args = parser.parse_args()
    if args.self_test:
        self_test()
    else:
        report = inventory(args.details, args.tracked_only)
        print(json.dumps(report, ensure_ascii=True, sort_keys=True, indent=2))
        if args.check:
            counts = report["summary"]["total"]
            if not counts["javaFiles"] or any(counts[k] for k in ("sqlStart", "annotation", "wrapperSql")):
                raise SystemExit(1)
