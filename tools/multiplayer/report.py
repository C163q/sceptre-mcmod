"""Verify complete frame histories as well as individual screenshots."""
import json
from pathlib import Path
import sys

LABELS = {"beam": "信标照射", "blocked": "受阻停火", "offhand": "副手红石激光",
          "shot": "魔法弹射物出杖", "shot-flight": "魔法弹射物飞行", "charging": "TNT蓄力",
          "tnt": "TNT发射", "tnt-flight": "TNT飞行", "strike": "引雷", "tracking": "重新进入追踪范围",
          "rejoined": "断线重连", "switched": "切换物品"}


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def history(run, role):
    with (run / role / "frames.jsonl").open() as stream:
        return [json.loads(line) for line in stream]


def report(run):
    logs = {r: history(run, r) for r in ("Caster", "Viewer")}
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
        cancel = [f for f in frames if f["scene"] in ("cancel", "charging")]
        require(any(f.get("fx") == "charge" for f in cancel)
                and all("entity" not in f and f.get("fx") != "burst" for f in cancel), f"{role}: cancel")
        require("beam" in pics["strike"] and pics["strike"].get("fx") == "burst", f"{role}: lightning")
        require(pics["shot"].get("fx") == "FRAGMENTS" and pics["tnt"].get("fx") == "burst",
                f"{role}: launch particles")
        require(any(f.get("offset", 0) > 0 for f in frames), f"{role}: projectile muzzle offset not sampled")
        for name in ("shot", "tnt"):
            require(pics[name + "-flight"].get("type") == name, f"{role}: flight screenshot")
            flight = [f for f in frames if f.get("type") == name]
            require(flight and max(f["z"] for f in flight) - min(f["z"] for f in flight) > .5,
                    f"{role}: {name} travel")
    for name in ("shot", "tnt"):
        ids = [{f["entity"] for f in frames if f.get("type") == name} for frames in logs.values()]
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
    print(f"Matched {len(shared)} beam samples and both projectile IDs", flush=True)


if __name__ == "__main__":
    report(Path(sys.argv[1]))
