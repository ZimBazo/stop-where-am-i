"""Проверяет локальные ссылки, оглавление, журнал решений, каталог и очередь."""
from pathlib import Path
import re
from urllib.parse import unquote, urlsplit
from workflow import check

root = Path(__file__).resolve().parents[1]
notes = sorted((root / "docs").rglob("*.md"))
files = [*root.glob("*.md"), *notes, *root.glob("prototypes/*/BRIEF.md")]
journal = (root / "docs/decisions.md").read_text(encoding="utf-8")
numbers = re.findall(r"^\| (D-\d+) \|", journal, re.M)
errors = []
if not numbers or numbers != [f"D-{n:03d}" for n in range(1, len(numbers) + 1)]:
    errors.append("В журнале есть повтор, пропуск или нарушение порядка решений")

index = set()
links = 0
for page in files:
    body = page.read_text(encoding="utf-8")
    for code in set(re.findall(r"\bD-\d+\b", body)) - set(numbers):
        errors.append(f"{page.relative_to(root)} — неизвестное решение {code}")
    for href in re.findall(r"\]\(([^)\n]+)\)", body):
        url = urlsplit(href)
        if url.scheme or url.netloc or not url.path:
            continue
        links += 1
        target = (page.parent / unquote(url.path)).resolve()
        if not target.is_relative_to(root) or not target.exists():
            errors.append(f"{page.relative_to(root)} — недоступна ссылка {href}")
        if page == root / "README.md":
            index.add(target)

for page in set(files) - index - {root / "README.md"}:
    errors.append(f"В README.md нет ссылки на {page.relative_to(root)}")
try:
    levels, tasks = check(root)
except ValueError as error:
    errors.append(str(error))
if errors:
    raise SystemExit("\n".join(sorted(errors)))
print(f"Документов {len(files)}, локальных ссылок {links}, решений {len(numbers)}, "
      f"карточек {levels}, задач {len(tasks)}. Ошибок нет.")
