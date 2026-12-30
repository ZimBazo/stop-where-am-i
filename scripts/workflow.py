"""Проверка каталога Backrooms и просмотр очереди без изменения файлов."""
from datetime import date
from graphlib import CycleError, TopologicalSorter
import json
from pathlib import Path
import re


ROOT = Path(__file__).resolve().parents[1]
PREPARATION = {"RESEARCHING", "REVIEW", "BLOCKED"}
ACTIVE = {"IN_PROGRESS", "TESTING"}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def unique_keys(pairs):
    data = {}
    for key, value in pairs:
        require(key not in data, f"повтор ключа {key}")
        data[key] = value
    return data


def text(value):
    return isinstance(value, str) and bool(value.strip())


def fields(obj, names):
    for name in names.split():
        require(isinstance(obj, dict) and text(obj.get(name)), f"нужно текстовое поле {name}")


def items(obj, key, strings=False):
    values = obj.get(key)
    require(isinstance(values, list), f"нужен список {key}")
    if strings:
        require(all(map(text, values)), f"в {key} допускаются только непустые строки")
    return values


def route(data):
    fields(data, "from to via certainty")
    require(data["certainty"] in ("possible", "guaranteed"), "неизвестное значение certainty")
    return data["from"], data["to"], data["via"], data["certainty"]


def card_info(card):
    fields(card, "scope")
    source = card["source"]
    fields(source, "url checked license license_url")
    match = re.fullmatch(r"https://backrooms\.fandom\.com/wiki/[^?#]+\?oldid=([1-9]\d*)", source["url"])
    require(match, "нужна ссылка на редакцию Backrooms Wiki на Fandom с oldid")
    date.fromisoformat(source["checked"])
    require(items(source, "authors", True), "не указаны авторы статьи")
    facts = items(card, "facts")
    require(facts, "нет сведений из статьи")
    for fact in facts:
        fields(fact, "section text")
    for ref in items(card, "references"):
        fields(ref, "url detail author license")
    items(card, "open", True)
    routes = set()
    for entry in items(card, "transitions"):
        fields(entry, "section condition")
        edge = route(entry)
        require(card["id"] in edge[:2], "переход не относится к этой карточке")
        require(edge not in routes, f"повтор перехода {edge}")
        routes.add(edge)
    return int(match[1]), routes


def task_info(task, cards, root):
    fields(task, "title status")
    status = task["status"]
    require(status in PREPARATION | ACTIVE | {"READY", "DONE"}, f"неизвестный статус {status}")
    require(type(task["priority"]) is int and task["priority"] >= 0, "неверный приоритет")
    require(items(task, "acceptance", True), "нет критериев проверки")
    items(task, "depends_on", True)
    if status in ACTIVE or "owner" in task:
        fields(task, "owner")
    if status in {"READY", "DONE", "BLOCKED"}:
        require("owner" not in task, "снимите назначение owner")
    if status == "BLOCKED":
        fields(task, "blocker")
    else:
        require("blocker" not in task, "осталась причина блокировки")
    if status == "DONE":
        fields(task, "evidence")
        require(not Path(task["evidence"]).is_absolute(), "нужен относительный путь к результату")
        path = (root / task["evidence"]).resolve()
        require(path.is_relative_to(root) and path.is_file(), "нет файла с результатом проверки")

    sources = task["sources"]
    require(isinstance(sources, dict), "sources должен связывать ID карточки с номером редакции")
    for level, revision in sources.items():
        require(level in cards and type(revision) is int and revision > 0, f"проверьте источник {level}")
        if status in ACTIVE | {"READY"}:
            require(cards[level][0] == revision, f"изменилась редакция {level}, нужна повторная сверка")
    for entry in items(task, "routes"):
        edge = route(entry)
        if status not in PREPARATION:
            for level in edge[:2]:
                require(level in sources, f"нет источника для стороны {level}")
                if cards[level][0] == sources[level]:
                    require(edge in cards[level][1], f"в карточке {level} не подтверждён путь {edge}")
    return task


def load(directory, validate):
    require(directory.is_dir(), f"нет каталога {directory.name}")
    records = {}
    for path in sorted(directory.glob("*.json")):
        try:
            obj = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique_keys)
            fields(obj, "id")
            require(obj["id"] == path.stem, "имя файла должно совпадать с id")
            require(type(obj["schema"]) is int and obj["schema"] == 1, "нужна версия schema 1")
            records[path.stem] = validate(obj)
        except (KeyError, ValueError, TypeError) as error:
            raise ValueError(f"{path.name} — {error}") from error
    return records


def check(root=ROOT):
    root = root.resolve()
    cards = load(root / "catalog/levels", card_info)
    tasks = load(root / "tasks", lambda task: task_info(task, cards, root))
    graph = TopologicalSorter()
    assigned = {}
    for key, task in tasks.items():
        if "owner" in task:
            owner = task["owner"]
            previous = assigned.setdefault(owner, key)
            require(previous == key, f"{owner} уже занят задачей {previous}, проверьте {key}")
        for parent in task["depends_on"]:
            require(parent in tasks, f"{key} — неизвестная зависимость {parent}")
            if task["status"] not in PREPARATION:
                require(tasks[parent]["status"] == "DONE", f"{key} — сначала завершите {parent}")
        graph.add(key, *task["depends_on"])
    try:
        graph.prepare()
    except CycleError as error:
        raise ValueError("Цикл зависимостей " + " → ".join(error.args[1])) from error
    return len(cards), sorted(tasks.values(), key=lambda task: (task["priority"], task["id"]))


if __name__ == "__main__":
    try:
        count, queue = check()
    except ValueError as problem:
        raise SystemExit(str(problem))
    print(f"Карточек {count}, задач {len(queue)}. Файлы не изменены.")
    for task in queue:
        if task["status"] != "DONE":
            print(f'{task["status"]}  {task["id"]} — {task["title"]}')
            detail = task.get("owner") or task.get("blocker")
            if detail:
                print(f"  {detail}")
    ready = next((task["id"] for task in queue if task["status"] == "READY"), None)
    print(f"К выдаче — tasks/{ready}.json" if ready else "Готовых к выдаче задач нет.")
