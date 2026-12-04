#!/usr/bin/env python3
"""Render the simulated phone's screens to one PNG so a human can judge fidelity to the real device."""
import html, sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).parent))
from phone import Phone

CSS = """
body{margin:0;background:#e9e9ee;font-family:Roboto,Arial,sans-serif}
.sheet{display:flex;flex-wrap:wrap;gap:24px;padding:24px;width:1500px}
.ph{width:340px;height:700px;background:#f6f6f6;border-radius:28px;border:6px solid #111;overflow:hidden;display:flex;flex-direction:column;position:relative}
.cap{font:600 14px Arial;margin:0 0 6px 6px;color:#222}
.wrap{display:flex;flex-direction:column}
.sb{height:22px;font-size:11px;padding:4px 14px;display:flex;justify-content:space-between;color:#222}
.title{font-size:26px;padding:14px 18px 6px;color:#111}
.body{flex:1;overflow:hidden;padding:0 10px}
.row{background:#fff;border-radius:16px;padding:11px 14px;margin:5px 0;display:flex;justify-content:space-between;align-items:center}
.row b{font-weight:500;font-size:15px;color:#111;display:block}.row i{font-style:normal;font-size:12px;color:#6a6a74}
.pill{background:#e3e9ff;color:#1f3fa8;border-radius:14px;padding:3px 10px;font-size:12px}
.sw{background:#cfe9d0;color:#1d6b27}.off{background:#ddd;color:#555}
.slider{height:6px;background:#ccc;border-radius:3px;width:130px;position:relative}.slider span{position:absolute;left:0;top:0;height:6px;background:#3b6cf6;border-radius:3px}
.btn{background:#3b6cf6;color:#fff;border-radius:20px;padding:9px 16px;margin:5px 4px;display:inline-block;font-size:14px}
.gest{border:2px dashed #888;border-radius:14px;padding:9px 12px;margin:8px 4px;font-size:12px;color:#444;background:#fffbe8}
.grid{display:flex;flex-wrap:wrap;gap:14px 12px;padding:10px 6px}.app{width:72px;text-align:center;font-size:11px}
.ic{width:52px;height:52px;border-radius:16px;margin:0 auto 4px;background:#7c8cff;color:#fff;font-size:22px;line-height:52px}
.nav{height:44px;background:#111;display:flex;justify-content:space-around;align-items:center;color:#ddd;font-size:18px}
.tag{font-size:10px;color:#c33;padding:0 18px}
"""

def icon(label): 
    return f'<div class="app"><div class="ic">{html.escape(label[0])}</div>{html.escape(label)}</div>'

def render(p: Phone) -> str:
    obs = p.observe()
    rows, grid, gest, btns, nav = [], [], [], [], []
    for c in obs["controls"]:
        l, hint, k = html.escape(c["label"].split(", ")[0]), html.escape(c["hint"]), c["kind"]
        val = c["label"].split(", ")[1] if ", " in c["label"] else ""
        if k == "nav": nav.append(l); continue
        if k == "gesture": gest.append(f'<div class="gest">{"⇡" if "up" in l.lower() else "⇣"} {l}<br><small>{hint}</small></div>'); continue
        if obs["surface"] in ("Home screen", "All apps list") and k in ("button", "item") and not hint.startswith("opens"):
            grid.append(icon(c["label"])); continue
        if k == "button": btns.append(f'<span class="btn">{l}{" · "+hint if hint else ""}</span>'); continue
        if k == "slider":
            lv = int(val.split()[1]) if val.startswith("level") else 3; mx = int(val.split()[-1]) if val.startswith("level") else 7
            right = f'<div class="slider"><span style="width:{100*lv//mx}%"></span></div>'
        elif k == "switch": right = f'<span class="pill {"sw" if val in ("On","Sound") else "off"}">{html.escape(val)}</span>'
        else: right = ""
        rows.append(f'<div class="row"><div><b>{l}</b>{"<i>"+hint+"</i>" if hint else ""}</div>{right}</div>')
    body = (f'<div class="grid">{"".join(grid)}</div>' if grid else "") + "".join(rows) + "".join(btns) + "".join(gest)
    navbar = '<div class="nav"><span>◁</span><span>○</span><span>▥</span></div>'
    return f'<div class="wrap"><div class="cap">{html.escape(obs["surface"])}</div><div class="ph"><div class="sb"><span>12:30</span><span>▂▄▆ 87%</span></div><div class="title">{html.escape(obs["surface"].split(" > ")[-1])}</div><div class="body">{body}</div>{navbar}</div></div>'

def main():
    shots = [Phone("home"), Phone("drawer"), Phone("quick"), Phone("settings"), Phone("display"), Phone("font"), Phone("camera"), Phone("contacts")]
    p1 = Phone("settings"); p1.s["settings_page"] = 1; shots.insert(4, p1)
    page = f"<html><head><style>{CSS}</style></head><body><div class='sheet'>{''.join(render(p) for p in shots)}</div></body></html>"
    out = Path(sys.argv[1] if len(sys.argv) > 1 else "screens.png")
    Path(out.with_suffix(".html")).write_text(page)
    from playwright.sync_api import sync_playwright
    with sync_playwright() as pw:
        b = pw.chromium.launch(); pg = b.new_page(viewport={"width": 1548, "height": 1560}, device_scale_factor=1)
        pg.goto(f"file://{out.with_suffix('.html').resolve()}"); pg.screenshot(path=str(out), full_page=True); b.close()
    print(out)

if __name__ == "__main__":
    main()
