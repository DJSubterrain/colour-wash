// Colour Wash card: the settings of the Colour Wash background, as in the Android app's settings screen.
// It writes the Colour Wash helpers (input_text.colour_wash_colours, input_select.colour_wash_direction,
// input_number.colour_wash_speed / _detail / _waviness / _smoke / _smoke_opacity / _smoke_reach / _smoke_softness,
// input_select.colour_wash_smoke_fade, input_text.colour_wash_smoke_line); the background follows them live.
// Card options: prefix (default "colour_wash"), title (default "Colour Wash").

const CW_DIRECTIONS = ["Horizontal \u2013 left to right", "Horizontal \u2013 right to left", "Vertical \u2013 bottom to top",
  "Vertical \u2013 top to bottom", "Diagonal \u2013 towards top right", "Diagonal \u2013 towards bottom left",
  "Diagonal \u2013 towards bottom right", "Diagonal \u2013 towards top left", "Circular \u2013 clockwise",
  "Circular \u2013 counter-clockwise", "Radial \u2013 inside out", "Radial \u2013 outside in"];
// colours are listed corners first, then bottom middle, then top middle (the order the app adds them in)
const CW_NAMES = ["Top left", "Top right", "Bottom right", "Bottom left", "Bottom middle", "Top middle"];
const CW_ORDER = { 2: [0, 3], 3: [0, 2, 3], 4: [0, 2, 3, 5], 5: [0, 2, 3, 5, 4], 6: [0, 2, 3, 5, 4, 1] };
const CW_PRESETS = [
  { name: "Original", colours: ["#E2F200", "#D928F9", "#077CEA", "#CDEFCE"] },
  { name: "Sunset", colours: ["#FF5F6D", "#FFC371", "#7B2FF7", "#F72585"] },
  { name: "Ocean", colours: ["#0B3D91", "#00C2A8", "#48CAE4", "#023E8A"] },
  { name: "Aurora", colours: ["#00F5A0", "#00D9F5", "#7B2FF7", "#0B132B"] },
  { name: "Neon", colours: ["#FF0066", "#00CCFF", "#7A00FF", "#FFB300"] },
  { name: "Forest", colours: ["#1B4332", "#95D5B2", "#D8F3DC", "#40916C"] },
];
const CW_SLIDERS = [
  ["speed", "Speed", "Far left stops the wash", "sliders"],
  ["detail", "Detail", "How many times the blend repeats across the screen", "sliders"],
  ["waviness", "Waviness", "How much the blend bends and swirls", "sliders"],
  ["smoke", "Smoke", "0 is off", "smoke"],
  ["smoke_opacity", "Opacity", "", "smoke"],
  ["smoke_reach", "Reach", "How far in from that side the smoke comes", "reach"],
  ["smoke_softness", "Softness", "How gently the smoke fades out", "soft"],
];
const CW_WHERE = ["Everywhere", "Along the bottom", "Along the top", "Down the left", "Down the right",
  "Bottom left corner", "Bottom right corner", "Top left corner", "Top right corner", "Drawn line"];
const CW_DEFAULT_LINE = [0.15, 0.6, 0.85, 0.6, 0.5, 0.6, 60, 1];

class ColourWashCard extends HTMLElement {
  setConfig(config) {
    this._config = { prefix: "colour_wash", title: "Colour Wash", ...config };
    this._p = this._config.prefix;
    this._timers = {};
    if (!this.shadowRoot) {
      this.attachShadow({ mode: "open" });
    }
    this._built = false;
  }

  getCardSize() {
    return 8;
  }

  getGridOptions() {
    return { columns: 12, min_columns: 6 };
  }

  set hass(hass) {
    this._hass = hass;
    if (!this._built) {
      this._build();
    }
    this._sync();
  }

  _id(kind, name) {
    return kind + "." + this._p + "_" + name;
  }

  _state(kind, name) {
    const s = this._hass && this._hass.states[this._id(kind, name)];
    return s && s.state !== "unknown" && s.state !== "unavailable" ? s.state : null;
  }

  _colours() {
    const v = this._state("input_text", "colours");
    const list = (v || "").split(",").map(c => c.trim()).filter(c => /^#[0-9a-fA-F]{6}$/.test(c));
    return list.length >= 2 ? list.slice(0, 6) : ["#E2F200", "#D928F9", "#077CEA", "#CDEFCE"];
  }

  _missing() {
    const need = [this._id("input_text", "colours"), this._id("input_select", "direction")]
      .concat(CW_SLIDERS.map(([n]) => this._id("input_number", n)));
    return need.filter(id => !this._hass.states[id]);
  }

  _build() {
    this._built = true;
    const root = this.shadowRoot;
    root.innerHTML = `
      <style>
        ha-card { padding: 16px; }
        h2 { margin: 0 0 12px; font-size: 1.2em; font-weight: 500; }
        h3 { margin: 16px 0 8px; font-size: 1em; font-weight: 500; color: var(--secondary-text-color); }
        .row { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; }
        .swatch { display: flex; flex-direction: column; align-items: center; gap: 4px; font-size: 0.75em;
          color: var(--secondary-text-color); width: 64px; text-align: center; }
        input[type=color] { width: 48px; height: 48px; border: 2px solid var(--divider-color); border-radius: 50%;
          padding: 0; background: none; cursor: pointer; }
        input[type=color]::-webkit-color-swatch-wrapper { padding: 0; }
        input[type=color]::-webkit-color-swatch { border: none; border-radius: 50%; }
        input[type=color]::-moz-color-swatch { border: none; border-radius: 50%; }
        button { font: inherit; padding: 6px 12px; border-radius: 18px; border: 1px solid var(--divider-color);
          background: var(--secondary-background-color); color: var(--primary-text-color); cursor: pointer; }
        button:disabled { opacity: 0.4; cursor: default; }
        button.round { width: 36px; height: 36px; padding: 0; font-size: 1.2em; }
        .preset { display: flex; align-items: center; gap: 6px; }
        .dots { display: inline-flex; }
        .dots i { width: 10px; height: 10px; border-radius: 50%; display: inline-block; margin-right: -3px;
          border: 1px solid rgba(0,0,0,0.2); }
        select, input[type=text] { font: inherit; padding: 8px; border-radius: 8px; border: 1px solid var(--divider-color);
          background: var(--card-background-color); color: var(--primary-text-color); width: 100%; box-sizing: border-box; }
        .slider { display: grid; grid-template-columns: 110px 1fr 40px; align-items: center; gap: 8px; margin: 6px 0; }
        .slider input { width: 100%; accent-color: var(--primary-color); }
        .slider .v { text-align: right; font-variant-numeric: tabular-nums; }
        .note { font-size: 0.8em; color: var(--secondary-text-color); grid-column: 2 / 4; margin-top: -6px; }
        .msg { font-size: 0.85em; margin-top: 6px; min-height: 1.2em; }
        .warn { color: var(--error-color); }
        .code { display: flex; gap: 8px; }
        .box { position: relative; margin-top: 8px; touch-action: none; cursor: crosshair; }
        .box canvas { border-radius: 12px; border: 1px solid var(--divider-color); }
        .box canvas { display: block; }
        .hint { font-size: 0.8em; color: var(--secondary-text-color); margin: 4px 0 8px; }
      </style>
      <ha-card>
        <h2>${this._config.title}</h2>
        <div class="warn" id="missing" hidden></div>
        <h3>Colours</h3>
        <div class="row" id="swatches"></div>
        <div class="row" style="margin-top:8px">
          <button class="round" id="less" title="One colour fewer">&minus;</button>
          <button class="round" id="more" title="One colour more">+</button>
          <button id="random">Random</button>
        </div>
        <h3>Presets</h3>
        <div class="row" id="presets"></div>
        <h3>Pattern and direction</h3>
        <select id="direction">${CW_DIRECTIONS.map((d, i) => `<option value="${i}">${d}</option>`).join("")}</select>
        <h3>Movement</h3>
        <div id="sliders"></div>
        <h3>Smoke</h3>
        <div id="smoke"></div>
        <div id="whereRow">
          <select id="where">${CW_WHERE.map(w => `<option>${w}</option>`).join("")}</select>
          <div id="reach"></div>
          <div id="drawn" hidden>
            <div class="box" id="box"><canvas id="pad"></canvas></div>
            <div class="hint">Drag across the box to draw where the smoke fades. Drag the round ends to move the line,
              and the diamond to bend it. The smoke stays on the shaded side.</div>
            <div class="slider"><label for="bend">Bend</label><input type="range" min="0" max="100" step="1" id="bend">
              <span class="v" id="v_bend"></span></div>
            <button id="swap">Swap side</button>
          </div>
          <div id="soft"></div>
        </div>
        <h3>Look code from the app</h3>
        <div class="code">
          <input type="text" id="code" placeholder="Paste a look code (starts with CW1:)">
          <button id="use">Use</button>
        </div>
        <div class="msg" id="msg"></div>
      </ha-card>`;

    root.getElementById("less").addEventListener("click", () => {
      const c = this._colours();
      if (c.length > 2) this._setColours(c.slice(0, -1));
    });
    root.getElementById("more").addEventListener("click", () => {
      const c = this._colours();
      if (c.length < 6) this._setColours(c.concat([this._randomColour()]));
    });
    root.getElementById("random").addEventListener("click", () => {
      this._setColours(this._colours().map(() => this._randomColour()));
    });
    const presets = root.getElementById("presets");
    CW_PRESETS.forEach(p => {
      const b = document.createElement("button");
      b.className = "preset";
      b.innerHTML = `<span class="dots">${p.colours.map(c => `<i style="background:${c}"></i>`).join("")}</span>${p.name}`;
      b.addEventListener("click", () => this._setColours(p.colours));
      presets.appendChild(b);
    });
    root.getElementById("direction").addEventListener("change", e => {
      this._call("input_select", "select_option", "direction", { option: CW_DIRECTIONS[+e.target.value] });
    });
    CW_SLIDERS.forEach(([name, label, note, where]) => {
      const sliders = root.getElementById(where);
      const div = document.createElement("div");
      div.className = "slider";
      div.innerHTML = `<label for="s_${name}">${label}</label><input type="range" min="0" max="100" step="1" id="s_${name}">
        <span class="v" id="v_${name}"></span>${note ? `<span class="note">${note}</span>` : ""}`;
      sliders.appendChild(div);
      const input = div.querySelector("input");
      input.addEventListener("input", () => {
        root.getElementById("v_" + name).textContent = input.value;
        if (name === "smoke_softness" || name === "smoke_opacity") this._drawPad();
        this._later(name, () => this._call("input_number", "set_value", name, { value: +input.value }));
      });
    });
    root.getElementById("where").addEventListener("change", e => {
      this._call("input_select", "select_option", "smoke_fade", { option: e.target.value });
    });
    root.getElementById("bend").addEventListener("input", e => {
      root.getElementById("v_bend").textContent = e.target.value;
      this._line[6] = +e.target.value;
      this._drawPad();
      this._later("line", () => this._saveLine());
    });
    root.getElementById("swap").addEventListener("click", () => {
      this._line[7] = this._line[7] ? 0 : 1;
      this._drawPad();
      this._saveLine();
    });
    this._setupPad();
    root.getElementById("use").addEventListener("click", () => this._useCode());
    root.getElementById("code").addEventListener("keydown", e => { if (e.key === "Enter") this._useCode(); });
  }

  _sync() {
    const root = this.shadowRoot;
    const missing = this._missing();
    const warn = root.getElementById("missing");
    warn.hidden = missing.length === 0;
    warn.textContent = missing.length ? "Missing helpers: " + missing.join(", ") : "";

    const colours = this._colours();
    const sw = root.getElementById("swatches");
    if (!sw.contains(root.activeElement) && sw.dataset.v !== colours.join(",")) {
      sw.dataset.v = colours.join(",");
      sw.innerHTML = "";
      colours.forEach((c, i) => {
        const d = document.createElement("label");
        d.className = "swatch";
        d.innerHTML = `<input type="color" value="${c.toLowerCase()}"><span>${CW_NAMES[i]}</span>`;
        const input = d.querySelector("input");
        input.addEventListener("input", () => {
          const list = this._colours();
          list[i] = input.value.toUpperCase();
          sw.dataset.v = list.join(",");
          this._later("colours", () => this._setColours(list));
        });
        sw.appendChild(d);
      });
    }
    root.getElementById("less").disabled = colours.length <= 2;
    root.getElementById("more").disabled = colours.length >= 6;

    const dir = this._state("input_select", "direction");
    const sel = root.getElementById("direction");
    if (dir && root.activeElement !== sel) sel.value = String(Math.max(0, CW_DIRECTIONS.indexOf(dir)));

    CW_SLIDERS.forEach(([name]) => {
      const v = this._state("input_number", name);
      const input = root.getElementById("s_" + name);
      if (v !== null && root.activeElement !== input && !this._timers[name]) {
        input.value = Math.round(parseFloat(v));
        root.getElementById("v_" + name).textContent = input.value;
      }
    });
    const smokeOff = +root.getElementById("s_smoke").value === 0;
    root.getElementById("whereRow").style.opacity = smokeOff ? "0.45" : "1";
    root.getElementById("s_smoke_opacity").disabled = smokeOff;
    const where = this._state("input_select", "smoke_fade") || "Everywhere";
    const whereSel = root.getElementById("where");
    if (root.activeElement !== whereSel) whereSel.value = where;
    const edge = where !== "Everywhere" && where !== "Drawn line";
    root.getElementById("reach").hidden = !edge;
    root.getElementById("soft").hidden = where === "Everywhere";
    root.getElementById("drawn").hidden = where !== "Drawn line";
    if (!this._dragging && !this._timers.line) {
      const v = (this._state("input_text", "smoke_line") || "").split(",").map(Number);
      this._line = v.length >= 8 && v.every(n => isFinite(n)) ? v.slice(0, 8) : CW_DEFAULT_LINE.slice();
      root.getElementById("bend").value = this._line[6];
      root.getElementById("v_bend").textContent = Math.round(this._line[6]);
    }
    if (where === "Drawn line") this._drawPad();
  }

  // ---- the drawing box: the screen in miniature, with the smoke's line on it ----
  _aspect() {
    return Math.max(0.5, Math.min(2.4, (window.innerWidth || 16) / (window.innerHeight || 9)));
  }

  _setupPad() {
    const box = this.shadowRoot.getElementById("box");
    const pad = this.shadowRoot.getElementById("pad");
    const pos = e => {
      const r = pad.getBoundingClientRect();
      return [Math.max(0, Math.min(1, (e.clientX - r.left) / r.width)), Math.max(0, Math.min(1, (e.clientY - r.top) / r.height))];
    };
    box.addEventListener("pointerdown", e => {
      const [x, y] = pos(e);
      const r = pad.getBoundingClientRect();
      const near = (px, py) => Math.hypot((px - x) * r.width, (py - y) * r.height) < 16;
      const L = this._line;
      const pull = this._pullPoint();
      this._dragging = near(L[0], L[1]) ? "a" : near(L[2], L[3]) ? "b" : near(pull[0], pull[1]) ? "p" : "new";
      if (this._dragging === "new") {
        L[0] = L[2] = x; L[1] = L[3] = y;
        L[4] = x; L[5] = y;
      }
      box.setPointerCapture(e.pointerId);
      e.preventDefault();
    });
    box.addEventListener("pointermove", e => {
      if (!this._dragging) return;
      const [x, y] = pos(e);
      const L = this._line;
      if (this._dragging === "a") { L[0] = x; L[1] = y; }
      else if (this._dragging === "b" || this._dragging === "new") { L[2] = x; L[3] = y; }
      else if (this._dragging === "p") { L[4] = x; L[5] = y; }
      if (this._dragging === "new") { L[4] = (L[0] + L[2]) / 2; L[5] = (L[1] + L[3]) / 2; }
      this._drawPad();
    });
    const end = () => {
      if (!this._dragging) return;
      const L = this._line;
      if (this._dragging === "new" && Math.hypot(L[2] - L[0], L[3] - L[1]) < 0.05) {
        // a tap, not a line: put it back as it was
        this._dragging = null;
        this._sync();
        return;
      }
      this._dragging = null;
      this._saveLine();
    };
    box.addEventListener("pointerup", end);
    box.addEventListener("pointercancel", end);
  }

  _pullPoint() {
    return [this._line[4], this._line[5]];
  }

  _saveLine() {
    const L = this._line.map((v, i) => i < 6 ? Math.round(v * 1000) / 1000 : Math.round(v));
    return this._call("input_text", "set_value", "smoke_line", { value: L.join(",") });
  }

  // the same maths as the app's FadeLine and the background's shader: 1 where the smoke shows
  _frame(aspect) {
    const L = this._line;
    const soft = (+this.shadowRoot.getElementById("s_smoke_softness").value || 0) / 100;
    const ax = L[0] * aspect, ay = 1 - L[1];
    const dx = L[2] * aspect - ax, dy = (1 - L[3]) - ay, len = Math.hypot(dx, dy);
    if (len < 0.02) return null;
    const tx = dx / len, ty = dy / len, sg = L[7] ? -1 : 1, nx = -ty * sg, ny = tx * sg;
    const rx = L[4] * aspect - ax, ry = (1 - L[5]) - ay;
    const h = rx * nx + ry * ny;
    return { ax, ay, tx, ty, nx, ny, tp: rx * tx + ry * ty, shift: L[6] / 100 * h, sigma: 0.2 + 0.6 * Math.abs(h),
      width: 0.004 + 0.6 * soft * soft };
  }

  _mask(f, x, y, aspect) {
    if (!f) return 1;
    const rx = x * aspect - f.ax, ry = (1 - y) - f.ay;
    const k = (rx * f.tx + ry * f.ty - f.tp) / f.sigma;
    const v = rx * f.nx + ry * f.ny - f.shift * Math.exp(-k * k);
    const t = Math.max(0, Math.min(1, (v + f.width) / (2 * f.width)));
    return t * t * (3 - 2 * t);
  }

  _drawPad() {
    const pad = this.shadowRoot.getElementById("pad");
    if (!pad || this.shadowRoot.getElementById("drawn").hidden) return;
    const aspect = this._aspect();
    // the screen's shape, no taller than 240 pixels
    pad.style.width = "min(100%, " + Math.round(240 * aspect) + "px)";
    pad.style.margin = "0 auto";
    const W = Math.max(120, Math.round(pad.clientWidth || 400));
    const H = Math.round(W / aspect);
    if (pad.width !== W || pad.height !== H) { pad.width = W; pad.height = H; }
    const g = pad.getContext("2d");
    // the colours, blended from the corners (a sketch of the wash), at low resolution and smoothed
    const cols = this._colours().map(c => [1, 3, 5].map(i => parseInt(c.substr(i, 2), 16)));
    const corner = [cols[0], cols[1] || cols[0], cols[2] || cols[1] || cols[0], cols[3] || cols[0]];   // TL TR BR BL
    if (cols.length === 2) { corner[1] = corner[3] = cols[0].map((v, i) => (v + cols[1][i]) / 2); corner[2] = cols[1]; }
    if (cols.length === 3) { corner[3] = cols[0].map((v, i) => (v + cols[2][i]) / 2); }
    const sw = 48, sh = Math.max(8, Math.round(48 / aspect));
    const small = document.createElement("canvas");
    small.width = sw; small.height = sh;
    const sg = small.getContext("2d");
    const img = sg.createImageData(sw, sh);
    const f = this._frame(aspect);
    const opacity = (+this.shadowRoot.getElementById("s_smoke_opacity").value || 45) / 100;
    for (let j = 0; j < sh; j++) {
      for (let i = 0; i < sw; i++) {
        const u = i / (sw - 1), v = j / (sh - 1);
        const m = this._mask(f, (i + 0.5) / sw, (j + 0.5) / sh, aspect) * (0.45 + 0.35 * opacity);
        for (let c = 0; c < 3; c++) {
          const top = corner[0][c] * (1 - u) + corner[1][c] * u, bot = corner[3][c] * (1 - u) + corner[2][c] * u;
          const base = top * (1 - v) + bot * v;
          img.data[(j * sw + i) * 4 + c] = base * (1 - m) + [150, 152, 160][c] * m;
        }
        img.data[(j * sw + i) * 4 + 3] = 255;
      }
    }
    sg.putImageData(img, 0, 0);
    g.imageSmoothingEnabled = true;
    g.drawImage(small, 0, 0, W, H);
    // the line (bent like the fade's edge) and its handles
    const L = this._line;
    if (f) {
      g.strokeStyle = "rgba(255,255,255,0.95)";
      g.lineWidth = 2;
      g.setLineDash([6, 4]);
      g.beginPath();
      const len = Math.hypot((L[2] - L[0]) * aspect, L[3] - L[1]);
      for (let s = 0; s <= 40; s++) {
        const t = -0.6 + (len + 1.2) * s / 40;
        const k = (t - f.tp) / f.sigma, shift = f.shift * Math.exp(-k * k);
        const X = (f.ax + f.tx * t + f.nx * shift) / aspect, Y = 1 - (f.ay + f.ty * t + f.ny * shift);
        s ? g.lineTo(X * W, Y * H) : g.moveTo(X * W, Y * H);
      }
      g.stroke();
      g.setLineDash([]);
    }
    const dot = (x, y, diamond) => {
      g.fillStyle = "#fff";
      g.strokeStyle = "rgba(0,0,0,0.5)";
      g.lineWidth = 1.5;
      g.beginPath();
      if (diamond) {
        g.moveTo(x * W, y * H - 8); g.lineTo(x * W + 8, y * H); g.lineTo(x * W, y * H + 8); g.lineTo(x * W - 8, y * H);
        g.closePath();
      } else {
        g.arc(x * W, y * H, 7, 0, Math.PI * 2);
      }
      g.fill();
      g.stroke();
    };
    dot(L[0], L[1]);
    dot(L[2], L[3]);
    dot(L[4], L[5], true);
    if (f) {
      // a label on the smoke's side of the bend
      const k = 0.16;
      const lx = (L[4] + f.nx * k / aspect) * W, ly = (L[5] - f.ny * k) * H;
      g.font = "600 13px sans-serif";
      g.textAlign = "center";
      g.textBaseline = "middle";
      g.fillStyle = "rgba(255,255,255,0.95)";
      g.shadowColor = "rgba(0,0,0,0.6)";
      g.shadowBlur = 4;
      g.fillText("smoke", Math.max(30, Math.min(W - 30, lx)), Math.max(12, Math.min(H - 12, ly)));
      g.shadowBlur = 0;
    }
  }

  // sliders and colour pickers send their value a moment after they stop moving
  _later(key, fn) {
    clearTimeout(this._timers[key]);
    this._timers[key] = setTimeout(() => {
      delete this._timers[key];
      fn();
    }, 250);
  }

  _call(domain, service, name, data) {
    return this._hass.callService(domain, service, { entity_id: this._id(domain, name), ...data });
  }

  _setColours(list) {
    return this._call("input_text", "set_value", "colours", { value: list.join(",") });
  }

  _randomColour() {
    const h = Math.random() * 360, s = 0.55 + Math.random() * 0.45, l = 0.4 + Math.random() * 0.25;
    const k = n => (n + h / 30) % 12, a = s * Math.min(l, 1 - l);
    const f = n => Math.round(255 * (l - a * Math.max(-1, Math.min(k(n) - 3, Math.min(9 - k(n), 1)))));
    return "#" + [f(0), f(8), f(4)].map(v => v.toString(16).padStart(2, "0")).join("").toUpperCase();
  }

  async _useCode() {
    const msg = this.shadowRoot.getElementById("msg");
    const text = this.shadowRoot.getElementById("code").value;
    const m = /CW1:[A-Za-z0-9_-]+/.exec(text);
    if (!m) {
      msg.textContent = "That does not contain a Colour Wash look code (it starts with CW1:).";
      return;
    }
    let look;
    try {
      let b64 = m[0].slice(4).replace(/-/g, "+").replace(/_/g, "/");
      while (b64.length % 4) b64 += "=";
      const bytes = Uint8Array.from(atob(b64), ch => ch.charCodeAt(0));
      const stream = new Blob([bytes]).stream().pipeThrough(new DecompressionStream("deflate-raw"));
      look = JSON.parse(await new Response(stream).text());
    } catch (e) {
      msg.textContent = "That look code is damaged. Check that all of it was copied.";
      return;
    }
    const calls = [];
    if (Array.isArray(look.colours)) {
      const count = Math.max(2, Math.min(6, look.colourCount || 4));
      calls.push(this._setColours(CW_ORDER[count].map(slot => look.colours[slot])));
    }
    if (Number.isInteger(look.direction) && CW_DIRECTIONS[look.direction]) {
      calls.push(this._call("input_select", "select_option", "direction", { option: CW_DIRECTIONS[look.direction] }));
    }
    for (const [key, name] of [["speed", "speed"], ["detail", "detail"], ["waviness", "waviness"]]) {
      if (typeof look[key] === "number") calls.push(this._call("input_number", "set_value", name, { value: look[key] }));
    }
    const smoke = look.overlay === 12 ? (look.smokeThickness ?? 50) : 0;
    calls.push(this._call("input_number", "set_value", "smoke", { value: Math.max(0, Math.min(100, smoke)) }));
    if (typeof look.overlayOpacity === "number") {
      calls.push(this._call("input_number", "set_value", "smoke_opacity", { value: look.overlayOpacity }));
    }
    // the app's fade line becomes a drawn line here
    const fd = look.fade;
    if (fd && fd.on && [fd.lineStartX, fd.lineStartY, fd.lineEndX, fd.lineEndY].every(n => typeof n === "number")) {
      const line = [fd.lineStartX, fd.lineStartY, fd.lineEndX, fd.lineEndY,
        fd.pullPointX ?? (fd.lineStartX + fd.lineEndX) / 2, fd.pullPointY ?? (fd.lineStartY + fd.lineEndY) / 2,
        fd.gravity ?? 60, fd.swapSides ? 1 : 0].map((v, i) => i < 6 ? Math.round(v * 1000) / 1000 : Math.round(v));
      calls.push(this._call("input_text", "set_value", "smoke_line", { value: line.join(",") }));
      calls.push(this._call("input_select", "select_option", "smoke_fade", { option: "Drawn line" }));
      if (typeof fd.softness === "number") {
        calls.push(this._call("input_number", "set_value", "smoke_softness", { value: fd.softness }));
      }
    } else {
      calls.push(this._call("input_select", "select_option", "smoke_fade", { option: "Everywhere" }));
    }
    try {
      await Promise.all(calls);
      const other = look.overlay && look.overlay !== 12
        ? " Its overlay is not used here: only smoke is offered on the dashboard." : "";
      msg.textContent = "Look applied." + other;
      this.shadowRoot.getElementById("code").value = "";
    } catch (e) {
      msg.textContent = "Home Assistant did not accept it: " + (e.message || e);
    }
  }
}

if (!customElements.get("colour-wash-card")) {
  customElements.define("colour-wash-card", ColourWashCard);
}
window.customCards = window.customCards || [];
window.customCards.push({
  type: "colour-wash-card",
  name: "Colour Wash",
  description: "Colours, pattern, movement and smoke of the Colour Wash background, as in the Android app.",
});
