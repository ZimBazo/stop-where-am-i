"""Проверки на временной копии двух карточек. Рабочая очередь не меняется."""
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from workflow import ROOT, check


class WorkflowTest(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        (self.root / "tasks").mkdir()
        (self.root / "catalog/levels").mkdir(parents=True)
        self.task = dict(schema=1, id="a", title="Проверить путь", priority=1,
                         status="READY", sources={}, acceptance=["Сопоставить обе стороны"],
                         depends_on=[], routes=[])
        for level in ("0", "0.1"):
            name = f"catalog/levels/{level}.json"
            card = json.loads((ROOT / name).read_text(encoding="utf-8"))
            self.task["sources"][level] = int(card["source"]["url"].split("oldid=")[1])
            self.write(name, card)
        self.task["routes"].append({"from": "0", "to": "0.1", "via": "vent", "certainty": "possible"})
        self.write("tasks/a.json", self.task)

    def write(self, name, data):
        (self.root / name).write_text(json.dumps(data), encoding="utf-8")

    def test_order(self):
        self.write("tasks/b.json", dict(self.task, id="b", priority=0))
        self.assertEqual([task["id"] for task in check(self.root)[1]], ["b", "a"])

    def test_card_scope(self):
        name = "catalog/levels/0.json"
        card = json.loads((self.root / name).read_text(encoding="utf-8"))
        del card["scope"]
        self.write(name, card)
        with self.assertRaisesRegex(ValueError, "scope"):
            check(self.root)

    def test_one_side(self):
        self.task["routes"][0]["to"] = "0.66"
        del self.task["sources"]["0.1"]
        self.write("tasks/a.json", dict(self.task, status="BLOCKED", blocker="Не сверили вход"))
        check(self.root)
        self.write("tasks/a.json", self.task)
        with self.assertRaisesRegex(ValueError, "нет источника"):
            check(self.root)

    def test_wrong_route(self):
        for change in ({"from": "0.1", "to": "0"}, {"certainty": "guaranteed"}, {"via": "door"}):
            with self.subTest(change=change):
                route = dict(self.task["routes"][0], **change)
                self.write("tasks/a.json", dict(self.task, routes=[route]))
                with self.assertRaisesRegex(ValueError, "не подтверждён"):
                    check(self.root)

    def test_changed_revision(self):
        self.task["sources"]["0"] += 1
        self.write("tasks/a.json", self.task)
        with self.assertRaisesRegex(ValueError, "изменилась редакция"):
            check(self.root)

    def test_dependencies(self):
        self.write("tasks/b.json", dict(self.task, id="b", depends_on=["a"]))
        with self.assertRaisesRegex(ValueError, "сначала завершите"):
            check(self.root)
        for key, parent in (("a", "b"), ("b", "a")):
            self.write(f"tasks/{key}.json", dict(self.task, id=key, status="REVIEW", depends_on=[parent]))
        with self.assertRaisesRegex(ValueError, "Цикл"):
            check(self.root)

    def test_ownership(self):
        for key in ("a", "b"):
            self.write(f"tasks/{key}.json", dict(self.task, id=key, status="IN_PROGRESS", owner="dev"))
        with self.assertRaisesRegex(ValueError, "уже занят"):
            check(self.root)

    def test_done_needs_evidence(self):
        self.write("tasks/a.json", dict(self.task, status="DONE", evidence="missing.md"))
        with self.assertRaisesRegex(ValueError, "нет файла"):
            check(self.root)

    def test_portable_evidence(self):
        result = self.root / "report.md"
        result.write_text("Результат испытания", encoding="utf-8")
        done = dict(self.task, status="DONE", evidence=str(result))
        self.write("tasks/a.json", done)
        with self.assertRaisesRegex(ValueError, "относительный путь"):
            check(self.root)
        self.write("tasks/a.json", dict(done, evidence=result.name))
        check(self.root)


if __name__ == "__main__":
    unittest.main()
