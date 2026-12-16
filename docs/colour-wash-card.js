// Colour Wash card: the settings of the Colour Wash background, as in the Android app's settings screen.
// It writes the Colour Wash helpers (input_text.colour_wash_colours, input_select.colour_wash_direction,
// input_number.colour_wash_speed / _detail / _waviness / _smoke / _smoke_opacity); the background follows them live.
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
  ["speed", "Speed", "Far left stops the wash"],
  ["detail", "Detail", "How many times the blend repeats across the screen"],
  ["waviness", "Waviness", "How much the blend bends and swirls"],
  ["smoke", "Smoke", "0 is off"],
  ["smoke_opacity", "Smoke opacity", ""],
];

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
    const sliders = root.getElementById("sliders");
    CW_SLIDERS.forEach(([name, label, note]) => {
      const div = document.createElement("div");
      div.className = "slider";
      div.innerHTML = `<label for="s_${name}">${label}</label><input type="range" min="0" max="100" step="1" id="s_${name}">
        <span class="v" id="v_${name}"></span>${note ? `<span class="note">${note}</span>` : ""}`;
      sliders.appendChild(div);
      const input = div.querySelector("input");
      input.addEventListener("input", () => {
        root.getElementById("v_" + name).textContent = input.value;
        this._later(name, () => this._call("input_number", "set_value", name, { value: +input.value }));
      });
    });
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
    root.getElementById("s_smoke_opacity").disabled = smokeOff;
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
