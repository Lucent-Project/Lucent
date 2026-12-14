import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, ".."))


def read(path):
    with open(os.path.join(REPO, path), encoding="utf-8") as handle:
        return handle.read()


def balanced_paren_block(text, open_paren_index):
    depth = 0
    in_str = False
    esc = False
    i = open_paren_index
    while i < len(text):
        ch = text[i]
        if in_str:
            if esc:
                esc = False
            elif ch == "\\":
                esc = True
            elif ch == '"':
                in_str = False
        else:
            if ch == '"':
                in_str = True
            elif ch == "(":
                depth += 1
            elif ch == ")":
                depth -= 1
                if depth == 0:
                    return text[open_paren_index + 1 : i], i
        i += 1
    raise ValueError("Unbalanced parenthesis in source")


def parse_android_entities(entities_src):
    entities = {}
    for m in re.finditer(r"@Entity\s*\(", entities_src):
        meta, end_meta = balanced_paren_block(entities_src, m.end() - 1)
        tmatch = re.search(r'tableName\s*=\s*"([^"]+)"', meta)
        if not tmatch:
            continue
        table = tmatch.group(1)
        rest = entities_src[end_meta + 1 :]
        cmatch = re.search(r"actual\s+(?:data\s+)?class\s+\w+\s+actual\s+constructor\s*\(", rest)
        if not cmatch:
            raise ValueError(f"Could not locate constructor for @Entity {table}")
        ctor_body, _ = balanced_paren_block(rest, cmatch.end() - 1)
        cols = re.findall(r"actual\s+val\s+(\w+)\s*:", ctor_body)
        entities[table] = set(cols)
    return entities


def parse_desktop_schema(db_src):
    start = db_src.index("private fun createSchema")
    end = db_src.find("\n        }\n", start)
    block = db_src[start:end]
    tables = {}
    for m in re.finditer(r'st\.executeUpdate\s*\(', block):
        call_body, _ = balanced_paren_block(block, m.end() - 1)
        joined = "".join(re.findall(r'"((?:[^"\\]|\\.)*)"', call_body))
        tmatch = re.match(r"\s*CREATE TABLE IF NOT EXISTS (\w+)\s*\(", joined)
        if not tmatch:
            continue
        table = tmatch.group(1)
        inner_start = joined.index("(") + 1
        inner = joined[inner_start:].rsplit(")", 1)[0]
        parts = []
        depth = 0
        cur = []
        in_q = False
        for ch in inner:
            if ch == "'":
                in_q = not in_q
                cur.append(ch)
            elif not in_q and ch == "(":
                depth += 1
                cur.append(ch)
            elif not in_q and ch == ")":
                depth -= 1
                cur.append(ch)
            elif not in_q and depth == 0 and ch == ",":
                parts.append("".join(cur).strip())
                cur = []
            else:
                cur.append(ch)
        if cur:
            parts.append("".join(cur).strip())
        cols = set()
        for part in parts:
            if not part:
                continue
            upper = part.upper()
            if re.match(r"^(?:PRIMARY\s+KEY\b|UNIQUE\b|FOREIGN\s+KEY\b|CHECK\s*\(|CONSTRAINT\b)", upper):
                continue
            cols.add(part.split()[0])
        tables[table] = cols
    return tables


def main():
    app_db = read("shared/src/androidMain/kotlin/com/lucent/app/data/AppDatabase.kt")
    entities_src = read("shared/src/androidMain/kotlin/com/lucent/app/data/Entities.kt")
    desktop_db = read("shared/src/desktopMain/kotlin/com/lucent/app/data/Db.kt")

    android_ver_m = re.search(r"@Database\b[\s\S]*?version\s*=\s*(\d+)", app_db)
    desktop_ver_m = re.search(r"const val SCHEMA_VERSION\s*=\s*(\d+)", desktop_db)
    if not android_ver_m or not desktop_ver_m:
        print("::error::Could not determine Android @Database version or Desktop SCHEMA_VERSION")
        return 1
    android_ver = int(android_ver_m.group(1))
    desktop_ver = int(desktop_ver_m.group(1))
    if android_ver != desktop_ver:
        print(f"::error::Schema version mismatch: Android={android_ver}, Desktop={desktop_ver}")
        return 1

    android_tables = parse_android_entities(entities_src)
    desktop_tables = parse_desktop_schema(desktop_db)

    missing_tables = set(android_tables.keys()) - set(desktop_tables.keys())
    extra_tables = set(desktop_tables.keys()) - set(android_tables.keys())
    if missing_tables or extra_tables:
        print(f"::error::Table set mismatch. Missing in Desktop: {sorted(missing_tables)}, extra in Desktop: {sorted(extra_tables)}")
        return 1

    ok = True
    for table in sorted(android_tables):
        a_cols = android_tables[table]
        d_cols = desktop_tables[table]
        only_android = sorted(a_cols - d_cols)
        only_desktop = sorted(d_cols - a_cols)
        if only_android or only_desktop:
            ok = False
            print(f"::error::Column mismatch in '{table}': only_android={only_android}, only_desktop={only_desktop}")

    if not ok:
        return 1

    print(f"Schema sync OK: version={android_ver}, tables={len(android_tables)} ({', '.join(sorted(android_tables))})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
