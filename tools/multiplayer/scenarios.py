"""Match measurements from the two client render loops."""
import json
import time

ROLES = ("Caster", "Viewer")


def rows(session, role):
    path = session.run / role / "frames.jsonl"
    if not path.exists():
        return []
    return [json.loads(line) for line in path.read_text().splitlines(keepends=True) if line.endswith("\n")]


def both(session, label, predicate, timeout=12):
    def ready():
        for role in ROLES:
            data = rows(session, role)
            if not data or not predicate(data[-1]):
                return False
        return True
    session.wait(label, ready, timeout)


def scene(session, name, trigger=None):
    for role in ROLES:
        actions = [f"scene {name}"]
        if trigger:
            actions.append(f"capture {trigger}")
        session.action(role, *actions)
    both(session, name, lambda r: r["scene"] == name)


def capture(session, name):
    scene(session, name, "now")
    session.wait(name, lambda: all((session.run / r / f"{name}.png").exists() for r in ROLES))
    print("Captured", name, flush=True)


def exercise(session):
    both(session, "join", lambda r: True, 155)
    print("Both clients connected", flush=True)
    session.console("time set 2000", "fill -10 79 -10 10 79 24 smooth_stone",
                    "fill -10 80 19 10 88 19 gray_concrete",
                    "tp Caster 0.65 80 -0.55 0 0", "tp Viewer -3.0 80 1.5 -110 5",
                    "item replace entity Caster weapon.mainhand with sceptre:sceptre[sceptre:socket={id:beacon}]")
    both(session, "equipment", lambda r: r.get("main") == "minecraft:beacon" and r["y"] == 80)
    time.sleep(1)
    session.action("Caster", "use")
    both(session, "beam visible", lambda r: "beam" in r and r.get("fx") == "STARS")
    capture(session, "beam")
    session.action("Caster", "release")
    both(session, "lowered", lambda r: not r.get("using") and "arm" not in r and "beam" not in r)
