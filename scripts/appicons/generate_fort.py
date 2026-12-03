#!/usr/bin/env python3
"""Generate 16 custom FORT launcher icons (art + monochrome + adaptive mipmap XMLs),
update AppIconCatalog.kt, icons.json, and AndroidManifest.xml activity-aliases.

Uses only Python stdlib — zero external dependencies.
Every icon bakes the exact 60x60 superellipse squircle (n=4) centered on the 108x108
adaptive canvas, matching AppIcons.ART_SQUIRCLE_FRACTION = 60/108.
"""
import json
import math
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", ".."))
MAIN = os.path.join(REPO, "app", "src", "main")
DRAWABLE = os.path.join(MAIN, "res", "drawable")
MIPMAP = os.path.join(MAIN, "res", "mipmap-anydpi-v26")
MANIFEST = os.path.join(MAIN, "AndroidManifest.xml")
CATALOG_KT = os.path.join(MAIN, "java", "com", "the412banner", "bfe", "appicon", "AppIconCatalog.kt")
ICONS_JSON = os.path.join(HERE, "icons.json")

PACKAGE = "com.the412banner.bfe"


def fmt(v):
    s = f"{v:.2f}".rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def squircle_path(cx=54.0, cy=54.0, half=30.0, n=4.0, steps=64):
    pts = []
    for i in range(steps):
        t = 2.0 * math.pi * i / steps
        ct, st = math.cos(t), math.sin(t)
        x = cx + math.copysign(abs(ct) ** (2.0 / n), ct) * half
        y = cy + math.copysign(abs(st) ** (2.0 / n), st) * half
        pts.append((x, y))
    d = [f"M{fmt(pts[0][0])},{fmt(pts[0][1])}"]
    for x, y in pts[1:]:
        d.append(f"L{fmt(x)},{fmt(y)}")
    d.append("Z")
    return " ".join(d)


SQUIRCLE_60 = squircle_path(54.0, 54.0, 30.0, 4.0, 64)
SQUIRCLE_INNER = squircle_path(54.0, 54.0, 29.2, 4.0, 64)


def hex_a(color, alpha=1.0):
    a = max(0, min(255, round(alpha * 255)))
    return f"#{a:02X}{color.lstrip('#').upper()}"


def rr(x, y, w, h, r):
    return (
        f"M{fmt(x+r)},{fmt(y)} H{fmt(x+w-r)} "
        f"A{fmt(r)},{fmt(r)} 0 0 1 {fmt(x+w)},{fmt(y+r)} "
        f"V{fmt(y+h-r)} A{fmt(r)},{fmt(r)} 0 0 1 {fmt(x+w-r)},{fmt(y+h)} "
        f"H{fmt(x+r)} A{fmt(r)},{fmt(r)} 0 0 1 {fmt(x)},{fmt(y+h-r)} "
        f"V{fmt(y+r)} A{fmt(r)},{fmt(r)} 0 0 1 {fmt(x+r)},{fmt(y)} Z"
    )


def circ(cx, cy, r):
    return (
        f"M{fmt(cx-r)},{fmt(cy)} A{fmt(r)},{fmt(r)} 0 1 1 {fmt(cx+r)},{fmt(cy)} "
        f"A{fmt(r)},{fmt(r)} 0 1 1 {fmt(cx-r)},{fmt(cy)} Z"
    )


def hex_poly(cx, cy, r):
    pts = []
    for i in range(6):
        a = math.radians(60 * i - 90)
        pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return "M" + " L".join(f"{fmt(x)},{fmt(y)}" for x, y in pts) + " Z"


def path_xml(d, fill=None, fa=1.0, grad=None, stroke=None, sw=0.0, sa=1.0, cap="round", join="round"):
    lines = ["    <path", f'        android:pathData="{d}"']
    if grad is None and fill:
        lines.append(f'        android:fillColor="{hex_a(fill, 1.0)}"')
        if fa < 1.0:
            lines.append(f'        android:fillAlpha="{fmt(fa)}"')
    if stroke:
        lines.append(f'        android:strokeColor="{hex_a(stroke, 1.0)}"')
        lines.append(f'        android:strokeWidth="{fmt(sw)}"')
        lines.append(f'        android:strokeLineCap="{cap}"')
        lines.append(f'        android:strokeLineJoin="{join}"')
        if sa < 1.0:
            lines.append(f'        android:strokeAlpha="{fmt(sa)}"')
    if grad is None:
        lines[-1] += " />"
    else:
        lines[-1] += ">"
        x1, y1, x2, y2, stops = grad
        lines.append('        <aapt:attr name="android:fillColor">')
        lines.append(
            f'            <gradient android:type="linear" '
            f'android:startX="{fmt(x1)}" android:startY="{fmt(y1)}" '
            f'android:endX="{fmt(x2)}" android:endY="{fmt(y2)}">'
        )
        for off, col, al in stops:
            lines.append(f'                <item android:offset="{fmt(off)}" android:color="{hex_a(col, al)}" />')
        lines.append("            </gradient>")
        lines.append("        </aapt:attr>")
        lines.append("    </path>")
    return "\n".join(lines)


def wrap_vd(body_list, comment):
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        f"<!-- {comment} -->\n"
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    xmlns:aapt="http://schemas.android.com/aapt"\n'
        '    android:width="108dp"\n'
        '    android:height="108dp"\n'
        '    android:viewportWidth="108"\n'
        '    android:viewportHeight="108">\n'
        + "\n".join(body_list)
        + "\n</vector>\n"
    )


def bg_squircle(c1, c2, c_mid=None, rim="#FFFFFF", rim_a=0.16):
    stops = [(0.0, c1, 1.0), (0.52, c_mid, 1.0), (1.0, c2, 1.0)] if c_mid else [(0.0, c1, 1.0), (1.0, c2, 1.0)]
    out = [path_xml(SQUIRCLE_60, grad=(24, 24, 84, 84, stops))]
    if rim_a > 0:
        out.append(path_xml(SQUIRCLE_INNER, stroke=rim, sw=0.8, sa=rim_a))
    return out


# Shared clean FORT glyphs centered in [24..84, 24..84] (center 54,54)
F_BOLD = "M43,36 H68 V43 H51 V50 H64 V57 H51 V72 H43 Z"
F_COMPACT = "M46,45 H64 V50.5 H52 V55 H61.5 V60 H52 V67.5 H46 Z"
SHIELD = "M54,32 L73,39 V55 C73,66.5 64.5,74.2 54,78.5 C43.5,74.2 35,66.5 35,55 V39 Z"
FOLDER = (
    "M34,42 A3.5,3.5 0 0 1 37.5,38.5 H49 L53,43 H70.5 A3.5,3.5 0 0 1 74,46.5 "
    "V66.5 A3.5,3.5 0 0 1 70.5,70 H37.5 A3.5,3.5 0 0 1 34,66.5 Z"
)
CITADEL_F = "M39,35 H46 V40 H51 V35 H57 V40 H62 V35 H69 V45 H48.5 V52 H64 V59 H48.5 V73 H39 Z"

# 16 FORT Icons — keeping existing aliases M1..M8 and O01..O08 (M5 = default!)
FORT_ICONS = [
    # ── Signature (8) ──
    {
        "id": "m5", "alias": "M5", "group": "MIXES", "name": "Shield Blue", "code": "F1", "default": True,
        "art": lambda: bg_squircle("#0F172A", "#1E3A8A") + [
            path_xml(SHIELD, grad=(35, 32, 73, 78, [(0, "#60A5FA", 0.30), (1, "#2563EB", 0.22)]), stroke="#60A5FA", sw=2.0, sa=0.95),
            path_xml("M45.5,42.5 H64 V48 H51.5 V53 H61.5 V58.5 H51.5 V68 H45.5 Z", fill="#F0F9FF"),
            path_xml(rr(58, 42.5, 6, 3.2, 1.0), fill="#38BDF8"),
        ],
        "mono": [SHIELD, "M45.5,42.5 H64 V48 H51.5 V53 H61.5 V58.5 H51.5 V68 H45.5 Z"],
    },
    {
        "id": "m1", "alias": "M1", "group": "MIXES", "name": "Aurora Folder", "code": "F2",
        "art": lambda: bg_squircle("#1E1B4B", "#0EA5E9", c_mid="#1D4ED8") + [
            path_xml(FOLDER, grad=(34, 38, 74, 70, [(0, "#FFFFFF", 0.36), (1, "#93C5FD", 0.16)]), stroke="#BAE6FD", sw=1.6, sa=0.80),
            path_xml(F_COMPACT, fill="#FFFFFF"),
        ],
        "mono": [FOLDER],
    },
    {
        "id": "m2", "alias": "M2", "group": "MIXES", "name": "Obsidian Cyan", "code": "F3",
        "art": lambda: bg_squircle("#1C1D22", "#090A0D", rim="#38BDF8", rim_a=0.22) + [
            path_xml(F_BOLD, grad=(43, 36, 68, 72, [(0, "#F8FAFC", 1.0), (1, "#94A3B8", 1.0)])),
            path_xml(rr(43, 36, 25, 3.2, 1.5), fill="#38BDF8"),
            path_xml(rr(59, 63, 9, 9, 2.5), fill="#38BDF8"),
        ],
        "mono": [F_BOLD, rr(59, 63, 9, 9, 2.5)],
    },
    {
        "id": "m3", "alias": "M3", "group": "MIXES", "name": "Citadel Gold", "code": "F4",
        "art": lambda: bg_squircle("#1F1A12", "#0C0A06", rim="#FCD34D", rim_a=0.24) + [
            path_xml(CITADEL_F, grad=(39, 35, 69, 73, [(0, "#FEF08A", 1.0), (0.5, "#F59E0B", 1.0), (1, "#B45309", 1.0)])),
        ],
        "mono": [CITADEL_F],
    },
    {
        "id": "m4", "alias": "M4", "group": "MIXES", "name": "Cyber Neon", "code": "F5",
        "art": lambda: bg_squircle("#061317", "#0A2530", rim="#38F2FF", rim_a=0.25) + [
            path_xml(rr(34, 34, 40, 40, 10), stroke="#38F2FF", sw=2.4, sa=0.92),
            path_xml("M45.5,42 H63.5 V47.5 H51.5 V52.5 H61 V58 H51.5 V67 H45.5 Z",
                     grad=(45, 42, 64, 67, [(0, "#38F2FF", 1.0), (1, "#10B981", 1.0)])),
        ],
        "mono": [F_BOLD],
    },
    {
        "id": "m6", "alias": "M6", "group": "MIXES", "name": "Crimson Folder", "code": "F6",
        "art": lambda: bg_squircle("#220A10", "#0E0508", rim="#FB7185", rim_a=0.22) + [
            path_xml(FOLDER, grad=(34, 38, 74, 70, [(0, "#FB7185", 1.0), (1, "#E11D48", 1.0)])),
            path_xml(F_COMPACT, fill="#FFF1F2"),
        ],
        "mono": [FOLDER],
    },
    {
        "id": "m7", "alias": "M7", "group": "MIXES", "name": "Amethyst Vault", "code": "F7",
        "art": lambda: bg_squircle("#1B0D33", "#4C1D95", c_mid="#2E1065") + [
            path_xml(hex_poly(54, 54, 21.5), grad=(34, 34, 74, 74, [(0, "#C4B5FD", 0.30), (1, "#7C3AED", 0.20)]), stroke="#C4B5FD", sw=2.0, sa=0.85),
            path_xml("M46,43 H63.5 V48.5 H52 V53.5 H61 V59 H52 V67 H46 Z", fill="#FAF5FF"),
        ],
        "mono": [F_BOLD],
    },
    {
        "id": "m8", "alias": "M8", "group": "MIXES", "name": "Titanium Plate", "code": "F8",
        "art": lambda: bg_squircle("#E2E8F0", "#94A3B8", c_mid="#CBD5E1", rim="#FFFFFF", rim_a=0.65) + [
            path_xml(SHIELD, grad=(35, 32, 73, 78, [(0, "#334155", 1.0), (1, "#0F172A", 1.0)])),
            path_xml("M45.5,42.5 H64 V48 H51.5 V53 H61.5 V58.5 H51.5 V68 H45.5 Z", fill="#F1F5F9"),
        ],
        "mono": [SHIELD],
    },
    # ── Editions (8) ──
    {
        "id": "o01", "alias": "O01", "group": "ORIGINALS", "name": "Emerald Vault", "code": "E1",
        "art": lambda: bg_squircle("#052016", "#0D4F36", rim="#6EE7B7", rim_a=0.22) + [
            path_xml(circ(54, 54, 20), stroke="#34D399", sw=2.4, sa=0.85),
            path_xml("M46,42.5 H64 V48 H52 V53 H61.5 V58.5 H52 V67.5 H46 Z", fill="#ECFDF5"),
        ],
        "mono": [F_BOLD],
    },
    {
        "id": "o02", "alias": "O02", "group": "ORIGINALS", "name": "Ember Forge", "code": "E2",
        "art": lambda: bg_squircle("#1E1008", "#3B1508", rim="#FB923C", rim_a=0.24) + [
            path_xml(F_BOLD, grad=(43, 36, 68, 72, [(0, "#FDE047", 1.0), (0.5, "#F97316", 1.0), (1, "#DC2626", 1.0)])),
            path_xml("M34,46 L34,36 L40,36", stroke="#FDBA74", sw=2.0, sa=0.75),
            path_xml("M74,62 L74,72 L68,72", stroke="#FDBA74", sw=2.0, sa=0.75),
        ],
        "mono": [F_BOLD],
    },
    {
        "id": "o03", "alias": "O03", "group": "ORIGINALS", "name": "Arctic Frost", "code": "E3",
        "art": lambda: bg_squircle("#F8FAFC", "#DBEAFE", c_mid="#EFF6FF", rim="#FFFFFF", rim_a=0.90) + [
            path_xml(FOLDER, grad=(34, 38, 74, 70, [(0, "#3B82F6", 1.0), (1, "#1D4ED8", 1.0)])),
            path_xml(F_COMPACT, fill="#FFFFFF"),
        ],
        "mono": [FOLDER],
    },
    {
        "id": "o04", "alias": "O04", "group": "ORIGINALS", "name": "Copper Bronze", "code": "E4",
        "art": lambda: bg_squircle("#1C130E", "#0E0906", rim="#F2A77A", rim_a=0.24) + [
            path_xml(FOLDER, grad=(34, 38, 74, 70, [(0, "#F2A77A", 1.0), (1, "#B45309", 1.0)])),
            path_xml(F_COMPACT, fill="#FFF7ED"),
        ],
        "mono": [FOLDER],
    },
    {
        "id": "o05", "alias": "O05", "group": "ORIGINALS", "name": "Rose Quartz", "code": "E5",
        "art": lambda: bg_squircle("#2B0D24", "#9D174D", c_mid="#6B21A8") + [
            path_xml(FOLDER, grad=(34, 38, 74, 70, [(0, "#FFFFFF", 0.34), (1, "#F9A8D4", 0.16)]), stroke="#FBCFE8", sw=1.6, sa=0.80),
            path_xml(F_COMPACT, fill="#FFFFFF"),
        ],
        "mono": [FOLDER],
    },
    {
        "id": "o06", "alias": "O06", "group": "ORIGINALS", "name": "Midnight Grid", "code": "E6",
        "art": lambda: bg_squircle("#070B14", "#0F172A", rim="#3B82F6", rim_a=0.28) + [
            path_xml("M36,42 H72 M36,54 H72 M36,66 H72 M42,36 V72 M54,36 V72 M66,36 V72", stroke="#3B82F6", sw=0.7, sa=0.28),
            path_xml(F_BOLD, grad=(43, 36, 68, 72, [(0, "#60A5FA", 1.0), (1, "#2563EB", 1.0)])),
        ],
        "mono": [F_BOLD],
    },
    {
        "id": "o07", "alias": "O07", "group": "ORIGINALS", "name": "Solar Flare", "code": "E7",
        "art": lambda: bg_squircle("#180C2E", "#3B0764", rim="#F59E0B", rim_a=0.24) + [
            path_xml(circ(54, 54, 20.5), stroke="#F59E0B", sw=2.6, sa=0.90),
            path_xml(circ(54, 54, 16.5), stroke="#EC4899", sw=1.2, sa=0.55),
            path_xml("M46,42.5 H64 V48 H52 V53 H61.5 V58.5 H52 V67.5 H46 Z", fill="#FFFBEB"),
        ],
        "mono": [F_BOLD],
    },
    {
        "id": "o08", "alias": "O08", "group": "ORIGINALS", "name": "Stealth Mono", "code": "E8",
        "art": lambda: bg_squircle("#141416", "#070708", rim="#FFFFFF", rim_a=0.22) + [
            path_xml(rr(33, 33, 42, 42, 10), stroke="#FFFFFF", sw=1.5, sa=0.35),
            path_xml("M45.5,41.5 H64.5 V47.5 H52 V52.5 H62 V58.5 H52 V68 H45.5 Z", fill="#FFFFFF"),
        ],
        "mono": [F_BOLD],
    },
]


def main():
    # 1. Remove old unused ic_appicon_* files first
    keep_ids = {ic["id"] for ic in FORT_ICONS}
    for folder, pat in ((DRAWABLE, r"^ic_appicon_([a-z0-9]+)_(art|mono)\.xml$"),
                        (MIPMAP, r"^ic_appicon_([a-z0-9]+)\.xml$")):
        for fn in os.listdir(folder):
            m = re.match(pat, fn)
            if m and m.group(1) not in keep_ids:
                os.remove(os.path.join(folder, fn))

    # 2. Write art, mono, and adaptive mipmap XMLs
    for ic in FORT_ICONS:
        iid = ic["id"]
        art_xml = wrap_vd(ic["art"](), f"FORT launcher icon ({iid}: {ic['name']}), 60x60 squircle on 108x108 canvas.")
        with open(os.path.join(DRAWABLE, f"ic_appicon_{iid}_art.xml"), "w") as f:
            f.write(art_xml)

        mono_paths = [path_xml(d, fill="#000000") for d in ic["mono"]]
        mono_xml = wrap_vd(mono_paths, f"FORT monochrome icon ({iid}: {ic['name']}).")
        with open(os.path.join(DRAWABLE, f"ic_appicon_{iid}_mono.xml"), "w") as f:
            f.write(mono_xml)

        mipmap_xml = (
            '<?xml version="1.0" encoding="utf-8"?>\n'
            '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@android:color/transparent" />\n'
            f'    <foreground android:drawable="@drawable/ic_appicon_{iid}_art" />\n'
            f'    <monochrome android:drawable="@drawable/ic_appicon_{iid}_mono" />\n'
            '</adaptive-icon>\n'
        )
        with open(os.path.join(MIPMAP, f"ic_appicon_{iid}.xml"), "w") as f:
            f.write(mipmap_xml)

    # 3. Update AppIconCatalog.kt
    cat_lines = [
        "// Generated by scripts/appicons/generate_fort.py. Do not edit by hand.",
        "package com.the412banner.bfe.appicon",
        "",
        "import com.the412banner.bfe.R",
        "",
        "/** Every FORT launcher icon, in picker order; see [AppIcons]. */",
        "internal val APP_ICON_CATALOG: List<AppIcon> = listOf(",
    ]
    for ic in FORT_ICONS:
        iid = ic["id"]
        is_def = "true" if ic.get("default") else "false"
        cat_lines.append(
            f'    AppIcon("{iid}", "{ic["name"]}", "{ic["code"]}", AppIcon.Group.{ic["group"]}, '
            f'"{PACKAGE}.icon.{ic["alias"]}", R.drawable.ic_appicon_{iid}_art, '
            f'R.drawable.ic_appicon_{iid}_mono, isDefault = {is_def}),'
        )
    cat_lines.append(")")
    with open(CATALOG_KT, "w") as f:
        f.write("\n".join(cat_lines) + "\n")

    # 4. Update AndroidManifest.xml between BEGIN/END app-icon markers
    with open(MANIFEST, "r") as f:
        manifest = f.read()
    alias_blocks = []
    for ic in FORT_ICONS:
        enabled = "true" if ic.get("default") else "false"
        iid = ic["id"]
        alias_blocks.append(
            f'        <activity-alias\n'
            f'            android:name=".icon.{ic["alias"]}"\n'
            f'            android:enabled="{enabled}"\n'
            f'            android:exported="true"\n'
            f'            android:icon="@mipmap/ic_appicon_{iid}"\n'
            f'            android:roundIcon="@mipmap/ic_appicon_{iid}"\n'
            f'            android:targetActivity=".MainActivity">\n'
            f'            <intent-filter>\n'
            f'                <action android:name="android.intent.action.MAIN" />\n'
            f'                <category android:name="android.intent.category.LAUNCHER" />\n'
            f'            </intent-filter>\n'
            f'        </activity-alias>'
        )
    new_block = "\n".join(alias_blocks)
    pattern = r"(<!-- BEGIN app-icon aliases.*?-->\n).*?(\n\s*<!-- END app-icon aliases -->)"
    updated, count = re.subn(pattern, r"\1" + new_block + r"\2", manifest, flags=re.S)
    assert count == 1, f"Expected 1 app-icon alias block in AndroidManifest.xml, found {count}"
    with open(MANIFEST, "w") as f:
        f.write(updated)

    # 5. Update icons.json
    meta = {
        "_comment": "FORT launcher icons (16 variants), generated by scripts/appicons/generate_fort.py.",
        "icons": [
            {
                "id": ic["id"],
                "alias": ic["alias"],
                "group": ic["group"],
                "name": ic["name"],
                "code": ic["code"],
                **({"default": True} if ic.get("default") else {}),
            }
            for ic in FORT_ICONS
        ],
    }
    with open(ICONS_JSON, "w") as f:
        json.dump(meta, f, indent=2)
        f.write("\n")

    print(f"Generated {len(FORT_ICONS)} FORT launcher icons, updated AppIconCatalog.kt, AndroidManifest.xml, and icons.json.")


if __name__ == "__main__":
    main()
