// The public page at cairn-client.rexsystems.me: the live player count, nothing else to sell.
export default `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Cairn Client · players online</title>
<meta name="description" content="How many people play with Cairn Client right now.">
<style>
:root{color-scheme:dark;--bg:#0b0e13;--card:#141922;--edge:#232b37;--text:#f3f5f8;--muted:#9aa3b2;--faint:#6b7484;--accent:#ff6b4a}
*{box-sizing:border-box}body{margin:0;min-height:100vh;background:radial-gradient(1200px 600px at 20% -10%,#1a1f2a 0,transparent 60%),var(--bg);color:var(--text);font:15px/1.5 ui-sans-serif,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;display:flex;align-items:center;justify-content:center;padding:32px}
main{width:100%;max-width:720px}
header{display:flex;align-items:center;gap:12px;margin-bottom:28px}
.mark{width:34px;height:34px;position:relative}.mark i{position:absolute;left:50%;transform:translateX(-50%);border-radius:5px;display:block}
.mark i:nth-child(1){width:10px;height:9px;top:0;background:#fff}.mark i:nth-child(2){width:20px;height:10px;top:10px;background:#ffb4a3}.mark i:nth-child(3){width:30px;height:12px;top:21px;background:var(--accent)}
h1{font-size:18px;margin:0;font-weight:600}h1 span{color:var(--faint);font-weight:500}
.hero{background:var(--card);border:1px solid var(--edge);border-radius:16px;padding:32px}
.live{display:flex;align-items:center;gap:8px;color:var(--muted);font-size:14px}.dot{width:8px;height:8px;border-radius:50%;background:#4fd18b;box-shadow:0 0 0 4px #4fd18b22}
.big{font-size:72px;font-weight:700;letter-spacing:-2px;line-height:1;margin:14px 0 6px;font-variant-numeric:tabular-nums}
.sub{color:var(--muted)}
.grid{display:grid;grid-template-columns:repeat(3,1fr);gap:12px;margin-top:12px}
.stat{background:var(--card);border:1px solid var(--edge);border-radius:12px;padding:16px}
.stat b{display:block;font-size:24px;font-variant-numeric:tabular-nums}.stat span{color:var(--faint);font-size:13px}
footer{margin-top:20px;color:var(--faint);font-size:13px;display:flex;justify-content:space-between;flex-wrap:wrap;gap:8px}
@media (max-width:560px){.grid{grid-template-columns:1fr}.big{font-size:56px}}
</style></head><body><main>
<header><div class="mark"><i></i><i></i><i></i></div><h1>Cairn Client <span>· cloud</span></h1></header>
<section class="hero"><div class="live"><span class="dot"></span><span id="state">Live</span></div>
<div class="big" id="online">-</div><div class="sub">players in game with Cairn Client right now</div></section>
<div class="grid">
<div class="stat"><b id="total">-</b><span>players have signed in</span></div>
<div class="stat"><b id="today">-</b><span>played in the last 24 hours</span></div>
<div class="stat"><b id="peak">-</b><span>most online at once</span></div>
</div>
<footer><span>Cosmetics, friends and settings sync for Cairn Client.</span><span id="updated"></span></footer>
</main><script>
const fmt=n=>typeof n==="number"?n.toLocaleString("en-US"):"-";
async function load(){try{const r=await fetch("/v1/stats",{cache:"no-store"});const s=await r.json();
for(const k of ["online","total","today","peak"])document.getElementById(k).textContent=fmt(s[k]);
document.getElementById("state").textContent="Live";document.getElementById("updated").textContent="Updated "+new Date().toLocaleTimeString();}
catch(e){document.getElementById("state").textContent="Reconnecting...";}}
load();setInterval(load,30000);
</script></body></html>`;
