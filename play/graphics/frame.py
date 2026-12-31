import sys, html
shot, title, sub, bg1, bg2, out = sys.argv[1:7]
print(f'''<!doctype html><html><head><meta charset="utf-8">
<link href="https://fonts.googleapis.com/css2?family=Inter:wght@600;800;900&display=swap" rel="stylesheet">
<style>
html,body{{margin:0;width:1080px;height:1920px;overflow:hidden;font-family:Inter,system-ui,sans-serif}}
body{{background:linear-gradient(160deg,{bg1},{bg2});color:#fff;position:relative}}
.badge{{position:absolute;top:56px;right:56px;background:#FFD54A;color:#3A2A00;border-radius:999px;padding:16px 30px;font-size:40px;font-weight:900;box-shadow:0 8px 24px rgba(0,0,0,.25)}}
h1{{position:absolute;top:140px;left:72px;right:72px;margin:0;font-size:92px;line-height:1.05;font-weight:900;letter-spacing:-2px}}
p{{position:absolute;top:385px;left:72px;right:72px;margin:0;font-size:44px;font-weight:600;opacity:.9}}
.phone{{position:absolute;left:50%;transform:translateX(-50%);top:540px;width:700px;border-radius:64px;overflow:hidden;border:14px solid #0b1f1a;box-shadow:0 40px 80px rgba(0,0,0,.4)}}
.phone img{{width:100%;display:block}}
</style></head><body>
<div class="badge">No ads</div>
<h1>{html.escape(title)}</h1><p>{html.escape(sub)}</p>
<div class="phone"><img src="../screenshots/{shot}"></div>
</body></html>''')
