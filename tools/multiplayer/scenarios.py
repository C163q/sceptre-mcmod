"""Match measurements from the two client render loops."""
import json
import time

ROLES = ("Caster", "Viewer")
VIEW = "tp Viewer -3.0 80 1.5 -110 5"


def latest(session, role):
    path = session.run / role / "frames.jsonl"
    if not path.exists():
        return {}
    with path.open("rb") as stream:
        stream.seek(max(0, path.stat().st_size - 4096))
        lines = stream.readlines()
    return next((json.loads(line) for line in reversed(lines) if line.endswith(b"\n")), {})


def both(session, label, predicate, timeout=12):
    session.wait(label, lambda: all(predicate(latest(session, r)) for r in ROLES), timeout)
    print("Checked", label, flush=True)


def scene(session, name, trigger=None):
    for role in ROLES:
        actions = [f"scene {name}"]
        if trigger:
            actions.append(f"capture {trigger}")
        session.action(role, *actions)
    both(session, name, lambda r: r.get("scene") == name)


def images(session, name):
    session.wait("screenshots " + name, lambda: all((session.run / r / f"{name}.png").exists() for r in ROLES))


def capture(session, name):
    scene(session, name, "now")
    images(session, name)


def equipment(session, block, *, loaded=True, left=False):
    staff = "sceptre:sceptre"
    if loaded:
        staff += f"[sceptre:socket={{id:{block}}}]"
    other = "air" if loaded else block
    main_item, off_item = (other, staff) if left else (staff, other)
    session.console("item replace entity Caster weapon.mainhand with " + main_item,
                    "item replace entity Caster weapon.offhand with " + off_item)
    main = f"minecraft:{block}" if loaded else staff
    off = f"minecraft:{other}"
    if left:
        main, off = off, main
    both(session, f"equipment {main} / {off}", lambda r: r.get("main") == main
         and r.get("off") == off and not r.get("cooldown"))
    time.sleep(0.4)  # Allow the vanilla hand equip animation to settle.


def idle(session):
    both(session, "lowered", lambda r: "main" in r and not r["using"] and "arm" not in r and "beam" not in r)


def beam(row):
    return "beam" in row and row.get("fx") == "STARS" and row.get("hold") == 1


def exercise(session, network):
    both(session, "join", bool, 155)
    session.console("time set 2000", "fill -10 79 -10 10 79 24 smooth_stone",
                    "fill -10 80 19 10 88 19 gray_concrete",
                    "tp Caster 0.65 80 -0.55 0 0", VIEW)
    both(session, "stage", lambda r: r.get("y") == 80 and "main" in r)
    equipment(session, "beacon", loaded=False)
    session.action("Caster", "tap")
    both(session, "load", lambda r: r.get("socket") and r["main"] == "minecraft:beacon" and r["off"] == "minecraft:air")
    time.sleep(0.5)
    session.action("Caster", "use")
    both(session, "beam visible", beam)
    capture(session, "beam")
    scene(session, "continuous")
    for _ in range(2):
        duration = network.stall("continuous")
        time.sleep(duration / 1000 + 0.7)
        both(session, "continued beam", beam)
    scene(session, "obstruction")
    # A block across the eye-to-socket segment hides the tip from the viewer.
    # Also stop on a close target just beyond it, where both clients can see the dark socket.
    for z in (0, 1):
        session.console(f"setblock 0 81 {z} stone")
        both(session, f"blocked at z={z}", lambda r: r.get("light", 1) < 0.41 and "beam" not in r and "fx" not in r)
        if z == 1:
            capture(session, "blocked")
        session.console(f"setblock 0 81 {z} air")
        both(session, "unblocked", beam)
    session.action("Caster", "release")
    idle(session)
    session.action("Caster", "unload")
    both(session, "unload", lambda r: r.get("main") == "sceptre:sceptre" and r.get("off") == "minecraft:beacon")

    equipment(session, "redstone_block", left=True)
    session.action("Caster", "use")
    both(session, "left beam", lambda r: "beam" in r and r.get("arm") == "LEFT" and r.get("fx") == "DUST")
    capture(session, "offhand")
    session.action("Caster", "release")
    idle(session)

    equipment(session, "stone")
    scene(session, "shot", "FRAGMENTS")
    session.action("Caster", "tap")
    images(session, "shot")
    images(session, "shot-flight")
    idle(session)

    equipment(session, "tnt")
    scene(session, "cancel")
    session.action("Caster", "use")
    both(session, "charging TNT", lambda r: r.get("charge", 0) > 0.25)
    capture(session, "charging")
    session.action("Caster", "release")
    idle(session)
    for block, name in [("tnt", "tnt"), ("lightning_rod", "strike")]:
        equipment(session, block)
        scene(session, name, "burst")
        session.action("Caster", "use")
        if network.profile == "stall":
            # Queue the final synchronization and entity spawn during the interruption.
            threshold = 0.87 if name == "tnt" else 0.82
            session.wait("near full charge", lambda: latest(session, "Caster").get("charge", 0) > threshold)
            network.stall(name)
        # End the input on the first successful cast even if its visual feedback is missing.
        session.wait("cast confirmation " + name, lambda: latest(session, "Caster").get("cooldown"))
        session.action("Caster", "release")
        images(session, name)
        idle(session)
        if name == "tnt":
            images(session, "tnt-flight")
            session.console("kill @e[type=tnt]")

    equipment(session, "beacon")
    session.action("Caster", "use")
    both(session, "casting before tracking change", beam)
    scene(session, "depart")
    session.console("tp Viewer 250.0 80 0")
    session.wait("out of range", lambda: "main" not in latest(session, "Viewer"))
    session.console(VIEW)
    both(session, "tracked again", beam)
    capture(session, "tracking")
    session.action("Viewer", "leave")
    server = session.run / "server/console.log"
    session.wait("disconnected", lambda: "Viewer left the game" in server.read_text(errors="replace"))
    session.action("Viewer", "join")
    session.wait("rejoin", lambda: not (session.run / "Viewer/input").exists(), 35)
    scene(session, "return")
    session.console(VIEW)
    both(session, "reconnected", beam, 35)
    capture(session, "rejoined")
    session.action("Caster", "slot 1")
    both(session, "slot changed", lambda r: r.get("main") == "minecraft:air")
    session.action("Caster", "release")
    idle(session)
    capture(session, "switched")

    # Hit the wall after falling far enough to snap to y=80, but before touching the floor.
    session.console("tp Caster 0.5 80 -0.5 0 0", "tp Viewer -8.5 80 8.5 -115 -6",
                    "fill -3 80 11 3 85 11 bedrock")
    equipment(session, "obsidian", loaded=False)
    session.action("Caster", "tap")
    both(session, "load obsidian", lambda r: r.get("socket") and r["main"] == "minecraft:obsidian"
         and r["off"] == "minecraft:air")
    time.sleep(0.5)
    session.console("attribute Caster minecraft:attack_damage get", "attribute Caster minecraft:attack_speed get")
    scene(session, "obsidian-charge")
    session.action("Caster", "use")
    both(session, "charging obsidian", lambda r: r.get("charge", 0) > 0.55)
    capture(session, "obsidian-charge")
    session.action("Caster", "release")
    idle(session)
    scene(session, "obsidian", "burst")
    session.action("Caster", "use")
    if network.profile == "stall":
        session.wait("obsidian near full charge", lambda: latest(session, "Caster").get("charge", 0) > 0.91)
        network.stall("obsidian")
    session.wait("obsidian cooldown", lambda: latest(session, "Caster").get("cooldown"))
    session.action("Caster", "release")
    images(session, "obsidian")
    images(session, "obsidian-flight")
    both(session, "settled", lambda r: "main" in r and "entity" not in r and "arm" not in r)
    time.sleep(0.5)
    capture(session, "landed")
    # Check every cell against a reference cube behind the wall.
    session.console("fill -1 80 15 1 82 17 obsidian",
                    "execute if blocks -1 80 8 1 82 10 -1 80 15 all run say cube-complete")
    session.wait("27 placed cells", lambda: "cube-complete" in server.read_text(errors="replace"))
    impact_checks(session, server)


def impact_checks(session, server):
    # Run above the camera stage. Keep both the reference and test cells in loaded chunks.
    session.console("tick freeze", "fill 1 99 1 3 99 3 stone", "fill 1 100 1 3 102 3 obsidian")
    for x, speed in ((5, 0.675), (9, 0.676), (13, 3.0)):
        session.console(f"fill {x} 99 1 {x+2} 99 3 stone",
                        f"summon sceptre:obsidian_group {x+1}.5 100 2.5 {{Motion:[0d,-{speed}d,0d],NoGravity:1b}}")
    # Check both sides of the speed threshold for soft and zero-hardness floors.
    for x, block, cost in ((1, "moss_block", 0.045), (9, "slime_block", 0.0225)):
        for offset, speed in ((0, cost), (4, cost + 0.001)):
            start = x + offset
            session.console(f"fill {start} 99 6 {start+2} 99 8 {block}",
                            f"summon sceptre:obsidian_group {start+1}.5 100 7.5 {{Motion:[0d,-{speed}d,0d],NoGravity:1b}}")
    session.console("summon villager 6.5 105 2.5 {NoAI:1b,NoGravity:1b,Tags:[impact_target]}",
                    "summon sceptre:obsidian_group 6.5 105 2.5 {Motion:[0d,0d,1.5d],NoGravity:1b}",
                    "setblock 14 99 2 bedrock", "setblock 2 106 2 bedrock", "setblock 2 107 2 chest",
                    "summon sceptre:obsidian_group 2.5 105 2.5", "tick step 1")
    # A stepped tick may be scheduled after the console command batch.
    time.sleep(0.5)
    session.console("execute if entity @e[tag=impact_target,nbt={Health:4.0f}] run say launch-damage",
                    "execute if blocks 1 100 1 3 102 3 1 100 6 all if blocks 1 110 1 3 110 3 5 99 6 all run say moss-cost",
                    "execute if blocks 1 100 1 3 102 3 9 100 6 all if blocks 1 110 1 3 110 3 13 99 6 all run say slime-cost",
                    "execute if blocks 1 99 1 3 102 3 5 99 1 all run say cost-equal",
                    "execute if blocks 1 110 1 3 110 3 9 99 1 all if entity @e[type=sceptre:obsidian_group,x=10,y=100,z=2,distance=..1] run say pierced",
                    "setblock 2 99 2 bedrock",
                    "execute if blocks 1 99 1 3 102 3 13 99 1 all run say blocked-batch",
                    "setblock 2 101 2 bedrock", "setblock 2 102 2 chest",
                    "execute if blocks 1 100 1 3 102 3 1 105 1 all "
                    'if entity @e[type=item,nbt={Item:{id:"minecraft:obsidian",count:2}}] run say partial-placement')
    for marker in ("launch-damage", "moss-cost", "slime-cost", "cost-equal", "pierced", "blocked-batch", "partial-placement"):
        session.wait(marker, lambda: marker in server.read_text(errors="replace"))
    session.console("tick unfreeze")
