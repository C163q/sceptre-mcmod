"""Verify complete frame histories as well as individual screenshots."""
from itertools import groupby
import json
from pathlib import Path
import sys

LABELS = {"beam": "信标照射", "blocked": "受阻停火", "offhand": "副手红石激光",
          "shot": "魔法弹射物出杖", "shot-flight": "魔法弹射物飞行", "charging": "TNT蓄力",
          "tnt": "TNT发射", "tnt-flight": "TNT飞行", "strike": "引雷", "tracking": "重新进入追踪范围",
          "rejoined": "断线重连", "switched": "切换物品",
          "obsidian-charge": "黑曜石蓄力", "obsidian": "黑曜石发射", "obsidian-flight": "组合方块飞行",
          "landed": "黑曜石落地", "bedrock-charge": "基岩蓄力", "bedrock": "基岩发射",
          "bedrock-flight": "基岩方块组飞行", "bedrock-landed": "基岩落地"}


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def history(run, role):
    with (run / role / "frames.jsonl").open() as stream:
        return [json.loads(line) for line in stream]


def check_continuity(role, frames):
    steady = [f for f in frames if f["scene"] == "continuous"]
    require(steady and steady[-1]["ms"] - steady[0]["ms"] >= 1000, f"{role}: short observation")
    gaps = sum("beam" not in f or f.get("hold") != 1 or f.get("fx") != "STARS" for f in steady)
    require(not gaps, f"{role}: {gaps} interrupted beam frames out of {len(steady)}")
    require(steady[-1]["beam"] > steady[0]["beam"], f"{role}: frozen beam")
    for name in ("tnt", "strike", "obsidian", "bedrock"):
        samples = [f for f in frames if f["scene"] == name]
        effects = [f.get("fx") for f in samples]
        charge = [f["charge"] for f in samples if f.get("fx") == "charge"]
        require(all(a <= b + 1e-5 for a, b in zip(charge, charge[1:])),
                f"{role}: {name} charge regressed with fixed aim")
        phases = [fx for fx, _ in groupby(effects) if fx in ("charge", "burst")]
        require(phases == ["charge", "burst"], f"{role}: {name} phases {phases}")
        require(None not in effects[effects.index("charge"):effects.index("burst")],
                f"{role}: {name} lost charge particles before launch")
    return len(steady)


def report(run):
    logs = {r: history(run, r) for r in ("Caster", "Viewer")}
    timing = json.loads((run / "network.json").read_text())
    counts = {role: check_continuity(role, frames) for role, frames in logs.items()}
    if timing["profile"] == "stall":
        require([event["scene"] for event in timing["stalls"]] == ["continuous", "continuous", "tnt", "strike", "obsidian", "bedrock"],
                "Missing network stall")
        for event in timing["stalls"]:
            # Both clients and the relay use the same host wall clock.
            start = event["time"]
            stop = start + event["ms"]
            scene = event["scene"]
            for role, frames in logs.items():
                during = [f for f in frames if start <= f["ms"] < stop]
                require(during and all(f["scene"] == scene for f in during),
                        f"{role}: stall missed {scene}")
                if scene != "continuous":
                    require(all(f.get("fx") == "charge" for f in during),
                            f"{role}: {scene} ended during stall")
                    require(any(f["ms"] >= stop and f["scene"] == scene and f.get("fx") == "burst"
                                for f in frames), f"{role}: {scene} missing burst after recovery")
        for direction in ("up", "down"):
            require(sum(s["held"] > 0 for s in timing["streams"] if s["direction"] == direction) >= 2,
                    f"No queued traffic on both clients: {direction}")
    server = (run / "server/console.log").read_text(errors="replace")
    for name, value, count in (("Damage", 10, 1), ("Damage", 22, 1), ("Speed", 1, 2)):
        require(server.count(f"attribute Attack {name} for entity Caster is {value}.0") == count,
                f"group attack {name} {value}")
    require("cube-complete" in server, "missing obsidian blocks at impact")
    require("bedrock-complete" in server, "incorrect bedrock shape at impact")
    pictures = {}
    for role, frames in logs.items():
        pictures[role] = {Path(f["image"]).stem: f for f in frames if "image" in f}
        pics = pictures[role]
        for name in LABELS:
            require(name in pics and (run / role / pics[name]["image"]).stat().st_size > 0, f"{role}: {name}")
        for name in ("beam", "offhand", "tracking", "rejoined"):
            r = pics[name]
            arm, fx = ("LEFT", "DUST") if name == "offhand" else ("RIGHT", "STARS")
            require(r.get("arm") == arm and r.get("fx") == fx and "beam" in r, f"{role}: {name} pose")
        require(pics["blocked"].get("light", 1) < .41 and "beam" not in pics["blocked"], f"{role}: dark")
        require("arm" not in pics["switched"] and "beam" not in pics["switched"], f"{role}: stale pose")
        cancel = [f for f in frames if f["scene"] in ("cancel", "charging", "obsidian-charge", "bedrock-charge")]
        require(any(f.get("fx") == "charge" for f in cancel)
                and all("entity" not in f and f.get("fx") != "burst" for f in cancel), f"{role}: cancel")
        require("beam" in pics["strike"] and pics["strike"].get("fx") == "burst", f"{role}: lightning")
        require(pics["shot"].get("fx") == "FRAGMENTS" and pics["tnt"].get("fx") == "burst",
                f"{role}: launch particles")
        require(any(f.get("offset", 0) > 0 for f in frames), f"{role}: projectile muzzle offset not sampled")
        for block, cells, landed in (("obsidian", 27, "landed"), ("bedrock", 81, "bedrock-landed")):
            sounds = [f["launchSound"] for f in frames if f["scene"] == block and "launchSound" in f]
            require(sounds == ["minecraft:entity.wither.shoot"], f"{role}: {block} sounds {sounds}")
            require(pics[block + "-charge"].get("fx") == "charge" and pics[block].get("fx") == "burst",
                    f"{role}: {block} particles")
            require(pics[block + "-flight"].get("cells") == cells, f"{role}: {block} size")
            require(pics[landed].get("main") == f"minecraft:{block}" and "entity" not in pics[landed],
                    f"{role}: {block} landing")
        for name in ("shot", "tnt", "obsidian", "bedrock"):
            require(pics[name + "-flight"].get("type") == name, f"{role}: flight screenshot")
            flight = [f for f in frames if f["scene"] == name and f.get("type") == name]
            require(flight and max(f["z"] for f in flight) - min(f["z"] for f in flight) > .5,
                    f"{role}: {name} travel")
    for name in ("shot", "tnt", "obsidian", "bedrock"):
        ids = [{f["entity"] for f in frames if f["scene"] == name and f.get("type") == name}
               for frames in logs.values()]
        require(len(ids[0]) == 1 and ids[0] == ids[1], f"{name}: different or duplicate entities")
    rays = [{(f["beam"], f["start"], f["end"]) for f in frames if "beam" in f} for frames in logs.values()]
    shared = rays[0] & rays[1]
    require(shared, "No shared server beam sample")
    gallery = ["""<!doctype html><html lang="zh-CN"><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>权杖 · 多人实机对照</title>
<style>
body{background:#121920;color:#e8eef4;font:16px system-ui;margin:2vw}
section{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(440px,100%),1fr));gap:1vw}
h1{font-size:23px}h2{font-size:19px;margin-top:2em}figure{margin:0}figcaption,p{color:#b0c5ce}
img{width:100%;border-radius:6px;margin-top:8px}a{color:#80d7e4}
</style><h1>权杖 · 多人实机对照</h1>
<p>按事件匹配两端画面。世界刻由客户端分别记录，光束使用刻来自服务端。点击截图查看原图。</p>"""]
    mode = {"light": "轻度抖动", "heavy": "重度抖动", "stall": "短暂停顿",
            "fixed": "固定延迟", "direct": "本机直连"}[timing["profile"]]
    ranges = [s for s in timing["streams"] if s["chunks"]]
    if timing["stalls"]:
        mode += " · 停顿时长 " + "、".join(str(s["ms"]) for s in timing["stalls"]) + " 毫秒"
    elif ranges:
        mode += f" · 单向目标延迟 {min(s['min_ms'] for s in ranges)}～{max(s['max_ms'] for s in ranges)} 毫秒"
    gallery.append(f"<p>{mode} · 施法者连续照射 {counts['Caster']} 帧，旁观者 {counts['Viewer']} 帧，均未中断。</p>")
    for name, title in LABELS.items():
        gallery.append(f'<a href="#{name}">{title}</a>　')
    for name, title in LABELS.items():
        gallery.append(f'<h2 id="{name}">{title}</h2><section>')
        for role, label in (("Caster", "施法者"), ("Viewer", "旁观者")):
            row = pictures[role][name]
            stamp = f"世界刻 {row['tick']}"
            if "beam" in row:
                stamp += f" · 光束使用刻 {row['beam']}"
            path = f"{role}/{name}.png"
            gallery.append(f'<figure><figcaption>{label} · {stamp}</figcaption>'
                           f'<a href="{path}"><img src="{path}" alt="{title} · {label}"></a></figure>')
        gallery.append("</section>")
    (run / "index.html").write_text("\n".join(gallery))
    print(f"Matched {len(shared)} beam samples and all four moving entity IDs", flush=True)


if __name__ == "__main__":
    report(Path(sys.argv[1]))
