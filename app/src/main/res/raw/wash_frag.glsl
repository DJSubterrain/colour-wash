#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

// Colour wash fragment shader (OpenGL ES 2.0 / GLSL ES 1.00).
//
// The picture is a six-point blend: u_c0 top-left, u_c1 top-middle, u_c2 top-right,
// u_c3 bottom-right, u_c4 bottom-middle, u_c5 bottom-left, mixed smoothly across the screen.
// (When fewer than six colours are in use, the app fills the unused points with blends of their
// neighbours before they get here.) Each flow option moves the sampling position through that blend:
//   kind 0  slide it (horizontal / vertical / diagonal), reflecting smoothly at the edges
//   kind 1  rotate it about the centre, so the colours orbit
//   kind 2  send soft rings of colour outwards / inwards over it
// A semi-transparent overlay (frosted glass, water or a mosaic of shapes) can then be laid on top.

uniform vec2 u_res;
uniform vec3 u_c0;
uniform vec3 u_c1;
uniform vec3 u_c2;
uniform vec3 u_c3;
uniform vec3 u_c4;
uniform vec3 u_c5;
uniform float u_kind;
uniform vec2 u_dir;
uniform float u_sign;
uniform float u_scale;
uniform float u_phase;
uniform float u_warp;
uniform float u_wtime;
uniform float u_overlay;   // 0 none, 1 frosted, 2 water, 3 trees, 4 pumpkins, 5 snowflakes,
                           // 6 hearts, 7 stars, 8 bubbles, 9 honeycomb, 10 harlequin, 11 the user's own image, 12 smoke, 13 energy
uniform float u_oalpha;    // overlay opacity 0..1
uniform float u_odens;     // overlay cells per screen height (bigger = finer)
uniform float u_otime;     // overlay animation time, loops every 2*pi
uniform float u_orot;      // overlay rotation, radians
uniform float u_oblur;     // overlay blur / bokeh 0..1
uniform float u_ripple;    // how strongly the pattern is rippled like it is seen through water, 0..1
uniform float u_amt;       // the chosen overlay's own amount, 0..1 (0.5 = the usual look): smoke thickness,
                           // water waves or energy sparking
uniform vec2 u_tilt;       // the phone's tilt as a shift in screen heights; the overlay moves by this, the colours by less
uniform float u_caus;      // strength of the water light (caustics) added over any overlay, 0..1
uniform sampler2D u_tex;   // the user's own tile: the alpha channel is "ink" (1 = pattern)
uniform float u_cinvert;   // 1 = swap ink and see-through for the user's image
uniform float u_cwhite;    // 1 = draw the user's image in white instead of black

// Where the middle of the colour blend sits on screen (x right, y down, each 0..1; 0.5 = centre).
uniform vec2 u_cross;

// Vignette: the edges fade toward a colour.
uniform vec3 u_vigC;
uniform float u_vigA;      // opacity at the very edge; 0 = off
uniform float u_vigS;      // how far in the fade reaches, 0..1

// Fade line: the overlay is at full strength on one side of a line and fades out across it. The line
// can be bent toward a pull point. All of these are worked out by FadeLine.java for the screen's shape.
uniform float u_fadeOn;    // 0 = no fade, overlay everywhere
uniform vec2 u_fA;         // a point on the line (x scaled by the aspect ratio, y up)
uniform vec2 u_fT;         // unit vector along the line
uniform vec2 u_fN;         // unit vector across the line, pointing to the side that keeps the overlay
uniform float u_fW;        // half-width of the fade
uniform float u_fShift;    // how far the line is pulled at its most bent point (along u_fN)
uniform float u_fTP;       // where along the line that most bent point is
uniform float u_fSig;      // how wide the bend is along the line

const float PI = 3.14159265;
const float TAU = 6.28318530718;

// ---------------------------------------------------------------------------------------------
// Colour blend
// ---------------------------------------------------------------------------------------------

// Smooth 0..1..0 wave with period 2: the blend runs corner to corner and reflects back.
float pingpong(float a) {
  return 0.5 + 0.5 * asin(0.95 * sin(PI * (a - 0.5))) / 1.25324;
}

vec3 row3(vec3 a, vec3 b, vec3 c, float fx) {
  vec3 l = mix(a, b, smoothstep(0.0, 0.5, fx));
  vec3 r = mix(b, c, smoothstep(0.5, 1.0, fx));
  return mix(l, r, step(0.5, fx));
}

// Smoothly moves the blend's midpoint (0.5) to position c, leaving the ends where they are.
float bias(float f, float c) {
  float p = (2.0 * c - 1.0) / (1.0 - c);
  return f / (p * (1.0 - f) + 1.0);
}

// a.x runs left to right, a.y top to bottom.
vec3 tile(vec2 a) {
  float fx = bias(pingpong(a.x), u_cross.x);
  float fy = bias(pingpong(a.y), u_cross.y);
  vec3 top = row3(u_c0, u_c1, u_c2, fx);
  vec3 bot = row3(u_c5, u_c4, u_c3, fx);
  return mix(top, bot, fy);
}

// Smooth hat weight of colour k at ring position t; the six weights sum to 1.
float weight(float t, float k) {
  float d = abs(fract(t - k / 6.0 + 0.5) - 0.5) * 6.0;
  float w = clamp(1.0 - d, 0.0, 1.0);
  return w * w * (3.0 - 2.0 * w);
}

vec3 ringColour(float t) {
  return u_c0 * weight(t, 0.0) + u_c1 * weight(t, 1.0) + u_c2 * weight(t, 2.0)
       + u_c3 * weight(t, 3.0) + u_c4 * weight(t, 4.0) + u_c5 * weight(t, 5.0);
}

vec3 washColour(vec2 uv, float aspect) {
  // Gentle organic bend of the coordinates; loops every 2*pi of u_wtime.
  vec2 bend = vec2(sin(uv.y * 5.0 + u_wtime) + 0.5 * sin(uv.y * 11.0 - 2.0 * u_wtime),
                   cos(uv.x * 4.0 - u_wtime) + 0.5 * cos(uv.x * 9.0 + 2.0 * u_wtime));
  uv += u_warp * 0.07 * bend;
  vec2 q = uv - 0.5;
  vec3 col;
  if (u_kind < 0.5) {
    // Slide. Two tile widths per phase cycle, so the loop is seamless.
    float shift = 2.0 * u_phase;
    vec2 a = vec2(0.5 + q.x * u_scale - u_dir.x * shift,
                  0.5 - q.y * u_scale + u_dir.y * shift);
    col = tile(a);
  } else if (u_kind < 1.5) {
    // Rotate. One full turn per phase cycle.
    float ang = u_sign * TAU * u_phase;
    float cs = cos(ang);
    float sn = sin(ang);
    vec2 r = vec2(cs * q.x + sn * q.y, -sn * q.x + cs * q.y);
    col = tile(vec2(0.5 + r.x * u_scale, 0.5 - r.y * u_scale));
  } else {
    // Rings: the colours in a loop along the distance from the centre, over the blend.
    vec2 p = vec2(q.x * aspect, q.y);
    float r = length(p) / length(vec2(0.5 * aspect, 0.5));
    float t = r * u_scale - u_sign * u_phase;
    vec3 base = tile(vec2(0.5 + q.x, 0.5 - q.y));
    col = mix(base, ringColour(t), 0.6);
  }
  return col;
}

// ---------------------------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------------------------

float hash21(vec2 p) {
  // Small intermediate numbers on purpose: a hash that blows numbers up can give a cell's corner
  // different values in different places on some phone GPUs, which shows up as hard-edged blocks.
  vec3 p3 = fract(vec3(p.xyx) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

float vnoise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  float a = hash21(i);
  float b = hash21(i + vec2(1.0, 0.0));
  float c = hash21(i + vec2(0.0, 1.0));
  float d = hash21(i + vec2(1.0, 1.0));
  return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

// Overlay layers are premultiplied: rgb already multiplied by alpha.
vec4 layer(vec3 c, float a) {
  return vec4(c * a, a);
}

vec4 over(vec4 below, vec4 above) {
  return above + below * (1.0 - above.a);
}

float cov(float d, float aa) {
  return 1.0 - smoothstep(-aa, aa, d);
}

float dot2(vec2 v) {
  return dot(v, v);
}

float sdBox(vec2 p, vec2 b) {
  vec2 d = abs(p) - b;
  return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0);
}

float sdSeg(vec2 p, vec2 a, vec2 b) {
  vec2 pa = p - a;
  vec2 ba = b - a;
  float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
  return length(pa - ba * h);
}

float sdEllipse(vec2 p, vec2 r) {
  return (length(p / r) - 1.0) * min(r.x, r.y);
}

// Isosceles triangle, apex pointing up at y = apex (x = 0), flat base at y = base, half-width w.
float sdTri(vec2 p, float apex, float base, float w) {
  vec2 q = vec2(abs(p.x), p.y);
  float h = apex - base;
  float dSlope = (q.x * h - w * (apex - q.y)) / sqrt(h * h + w * w);
  float dBase = base - q.y;
  return max(dSlope, dBase);
}

float sdHeart(vec2 p) {
  p.x = abs(p.x);
  if (p.y + p.x > 1.0) {
    return sqrt(dot2(p - vec2(0.25, 0.75))) - 0.35355339;
  }
  return sqrt(min(dot2(p - vec2(0.0, 1.0)), dot2(p - 0.5 * max(p.x + p.y, 0.0))))
         * sign(p.x - p.y);
}

vec2 rot(vec2 p, float a) {
  float c = cos(a);
  float s = sin(a);
  return vec2(c * p.x + s * p.y, -s * p.x + c * p.y);
}

// ---------------------------------------------------------------------------------------------
// Shapes. p is the position inside a cell, -0.5..0.5, y up. aa is one pixel's width in cell units.
// ---------------------------------------------------------------------------------------------

vec4 shapeTree(vec2 p, float aa) {
  float dT = min(min(sdTri(p, 0.44, 0.12, 0.27), sdTri(p, 0.27, -0.09, 0.35)),
                 sdTri(p, 0.07, -0.30, 0.43));
  float dK = sdBox(p - vec2(0.0, -0.37), vec2(0.07, 0.07));
  float dS = length(p - vec2(0.0, 0.44)) - 0.05;
  vec3 green = vec3(0.05, 0.42, 0.16) + vec3(0.04, 0.22, 0.06) * (p.y + 0.3);
  vec4 res = layer(vec3(0.42, 0.26, 0.10), cov(dK, aa));
  res = over(res, layer(green, cov(dT, aa)));
  res = over(res, layer(vec3(1.0, 0.85, 0.25), cov(dS, aa)));
  return res;
}

vec4 shapePumpkin(vec2 p, float aa) {
  vec2 q = p - vec2(0.0, -0.06);
  float dB = min(min(sdEllipse(q - vec2(-0.16, 0.0), vec2(0.21, 0.29)),
                     sdEllipse(q - vec2(0.16, 0.0), vec2(0.21, 0.29))),
                 sdEllipse(q, vec2(0.18, 0.32)));
  float dSt = sdBox(p - vec2(0.02, 0.29), vec2(0.035, 0.075));
  float dEyeL = sdTri(p - vec2(-0.12, 0.0), 0.07, -0.04, 0.06);
  float dEyeR = sdTri(p - vec2(0.12, 0.0), 0.07, -0.04, 0.06);
  float dMouth = sdBox(p - vec2(0.0, -0.15), vec2(0.17, 0.035));
  float dFace = min(min(dEyeL, dEyeR), dMouth);
  vec3 orange = vec3(0.98, 0.48, 0.04) * (0.82 + 0.18 * cos(q.x * 22.0));
  vec4 res = layer(orange, cov(dB, aa));
  res = over(res, layer(vec3(0.20, 0.45, 0.10), cov(dSt, aa)));
  res = over(res, layer(vec3(1.0, 0.88, 0.25), cov(dFace, aa)));
  return res;
}

vec4 shapeSnow(vec2 p, float aa) {
  float r = length(p);
  float a = atan(p.y, p.x + 0.00001);
  a = abs(mod(a + PI / 6.0, PI / 3.0) - PI / 6.0);
  vec2 q = r * vec2(cos(a), sin(a));
  float d = sdSeg(q, vec2(0.0), vec2(0.42, 0.0)) - 0.028;
  d = min(d, sdSeg(q, vec2(0.17, 0.0), vec2(0.30, 0.12)) - 0.022);
  d = min(d, sdSeg(q, vec2(0.28, 0.0), vec2(0.38, 0.085)) - 0.018);
  return layer(vec3(0.93, 0.97, 1.0), cov(d, aa));
}

vec4 shapeHeart(vec2 p, float aa) {
  vec2 hp = p * 1.45 + vec2(0.0, 0.55);
  float d = sdHeart(hp) / 1.45;
  vec3 c = vec3(0.92, 0.10, 0.25) + vec3(0.06, 0.2, 0.2) * clamp(p.y * 1.5, 0.0, 1.0);
  vec4 res = layer(c, cov(d, aa));
  float dH = length(p - vec2(-0.17, 0.17)) - 0.05;
  res = over(res, layer(vec3(1.0, 0.8, 0.85), 0.8 * cov(dH, aa)));
  return res;
}

vec4 shapeStar(vec2 p, float aa) {
  float R = 0.46;
  float ri = 0.19;
  float a = atan(p.x, p.y + 0.00001);
  a = abs(mod(a, TAU / 5.0) - PI / 5.0);
  // After the fold the outer tip is at angle PI/5 and the inner corner at 0, so mirror it.
  a = PI / 5.0 - a;
  vec2 q = length(p) * vec2(sin(a), cos(a));
  vec2 A = vec2(0.0, R);
  vec2 B = ri * vec2(sin(PI / 5.0), cos(PI / 5.0));
  vec2 dir = B - A;
  vec2 n = normalize(vec2(-dir.y, dir.x));
  float d = dot(q - A, n);
  return layer(vec3(1.0, 0.82, 0.15), cov(d, aa));
}

vec4 shapeBubble(vec2 p, float aa) {
  float r = length(p);
  float ring = abs(r - 0.37) - 0.022;
  float fill = r - 0.37;
  float dH = length(p - vec2(-0.14, 0.14)) - 0.06;
  vec4 res = layer(vec3(0.75, 0.92, 1.0), 0.22 * cov(fill, aa));
  res = over(res, layer(vec3(0.9, 0.97, 1.0), cov(ring, aa)));
  res = over(res, layer(vec3(1.0), 0.85 * cov(dH, aa)));
  return res;
}

vec4 mosaic(vec2 uv, float aspect, float kind) {
  vec2 g = vec2(uv.x * aspect, uv.y) * u_odens;
  float row = floor(g.y);
  g.x += 0.5 * mod(row, 2.0);
  vec2 cell = floor(g);
  vec2 p = fract(g) - 0.5;
  float h1 = hash21(cell + 1.7);
  float h2 = hash21(cell + 9.1);
  float h3 = hash21(cell + 23.3);
  float s = 0.84 + 0.16 * h1;
  float aa = 1.5 / (u_res.y / u_odens) + 0.35 * u_oblur;
  p /= s;
  aa /= s;
  vec4 res;
  if (kind < 3.5) {
    res = shapeTree(p, aa);
  } else if (kind < 4.5) {
    res = shapePumpkin(p, aa);
  } else if (kind < 5.5) {
    res = shapeSnow(rot(p, h2 * TAU), aa);
  } else if (kind < 6.5) {
    res = shapeHeart(rot(p, (h2 - 0.5) * 0.5), aa);
  } else if (kind < 7.5) {
    res = shapeStar(rot(p, (h2 - 0.5) * 0.6), aa);
  } else {
    res = shapeBubble(p, aa);
  }
  return res * (0.75 + 0.25 * h3);
}

vec4 honeycomb(vec2 uv, float aspect) {
  float dens = u_odens * 0.9;
  vec2 g = vec2(uv.x * aspect, uv.y) * dens;
  vec2 r = vec2(1.0, 1.7320508);
  vec2 h = r * 0.5;
  vec2 a = mod(g, r) - h;
  vec2 b = mod(g - h, r) - h;
  vec2 gv = dot(a, a) < dot(b, b) ? a : b;
  vec2 id = g - gv;
  float hd = max(dot(abs(gv), vec2(0.5, 0.8660254)), abs(gv.x));
  float aa = 1.5 / (u_res.y / dens) + 0.35 * u_oblur;
  float line = smoothstep(0.43 - aa, 0.43 + aa, hd);
  float fillA = 0.10 + 0.30 * hash21(id + 3.3);
  float a2 = max(line * 0.95, fillA);
  return layer(vec3(1.0), a2);
}

vec4 harlequin(vec2 uv, float aspect) {
  float dens = u_odens * 0.7;
  vec2 g = vec2(uv.x * aspect, uv.y) * dens;
  vec2 q = vec2(g.x + g.y, g.x - g.y) * 0.70710678;
  vec2 c = floor(q);
  vec2 f = fract(q);
  float par = mod(c.x + c.y, 2.0);
  vec2 e = min(f, 1.0 - f);
  float aa = 1.5 / (u_res.y / dens) + 0.3 * u_oblur;
  float edge = 1.0 - smoothstep(0.015, 0.015 + 2.0 * aa, min(e.x, e.y));
  vec4 res = par < 0.5 ? layer(vec3(1.0), 0.70) : layer(vec3(0.0), 0.40);
  res = over(res, layer(vec3(1.0, 0.9, 0.6), edge));
  return res;
}

// ---------------------------------------------------------------------------------------------
// Glass and water
// ---------------------------------------------------------------------------------------------

vec4 frostLayer(vec2 uv, float aspect) {
  vec2 g = vec2(uv.x * aspect, uv.y) * u_odens * 12.0;
  float grain = vnoise(g) * 0.6 + vnoise(g * 2.3 + 11.0) * 0.4;
  grain = mix(grain, 0.5, 0.85 * u_oblur);
  float streak = vnoise(vec2(g.x * 0.08, g.y * 0.9));
  vec2 q = (uv - 0.5) * vec2(aspect, 1.0);
  float edge = smoothstep(0.15, 0.7, length(q));
  float a = clamp((0.50 + 0.40 * edge) * (0.30 + 0.90 * grain) * (0.8 + 0.4 * streak), 0.0, 1.0);
  return layer(vec3(0.95, 0.98, 1.0), a);
}

vec2 frostShift(vec2 uv, float aspect) {
  vec2 g = vec2(uv.x * aspect, uv.y) * u_odens * 12.0;
  vec2 n = vec2(vnoise(g), vnoise(g + 31.7)) - 0.5;
  return n * 0.03 * u_oalpha;
}

vec2 waterShift(vec2 uv, float aspect, float amount) {
  vec2 g = vec2(uv.x * aspect, uv.y) * u_odens * 0.9;
  float t = u_otime;
  vec2 off = vec2(sin(g.x * 1.3 + g.y * 2.1 + t) + 0.5 * sin(g.x * 3.1 - g.y * 1.7 - 2.0 * t),
                  cos(g.x * 2.3 - g.y * 1.1 - t) + 0.5 * cos(g.y * 3.7 + g.x * 1.9 + 2.0 * t));
  return off * 0.02 * u_oalpha * amount;
}

// Slow rolling distortion of the overlay's own coordinates, so the pattern wobbles as if seen through
// moving water. About a quarter of a cell at full strength per unit; loops with u_otime.
vec2 rippleOffset(vec2 uv, float aspect) {
  vec2 g = vec2(uv.x * aspect, uv.y) * u_odens * 0.45;
  float t = u_otime;
  vec2 off = vec2(sin(g.x * 1.3 + g.y * 2.1 + t) + 0.5 * sin(g.x * 3.1 - g.y * 1.7 - 2.0 * t),
                  cos(g.x * 2.3 - g.y * 1.1 - t) + 0.5 * cos(g.y * 3.7 + g.x * 1.9 + 2.0 * t));
  return off * 0.3 / u_odens;
}

float caustic(vec2 uv, float aspect, float scale) {
  // The large offset keeps the line widths of this classic caustic formula sensible.
  vec2 p = vec2(uv.x * aspect, uv.y) * u_odens * 1.4 * scale - 250.0;
  vec2 i = p;
  float c = 1.0;
  float inten = 0.005;
  for (int n = 0; n < 5; n++) {
    float sgn = mod(float(n), 2.0) < 0.5 ? 1.0 : -1.0;
    // Different phase offsets stop all the terms lining up (which makes a faint grid) at any moment.
    float t = u_otime * sgn * (1.0 + floor(float(n) * 0.5)) + 0.5 + 1.3 * float(n);
    i = p + vec2(cos(t - i.x) + sin(t + i.y), sin(t - i.y) + cos(t + i.x));
    c += 1.0 / length(vec2(p.x / (sin(i.x + t) / inten), p.y / (cos(i.y + t) / inten)));
  }
  c /= 5.0;
  c = 1.17 - pow(c, 1.4);
  return pow(abs(c), mix(8.0, 2.0, u_oblur));
}

vec4 waterLayer(vec2 uv, float aspect) {
  // The waves setting makes the light pattern finer and busier (or broader and calmer).
  float c = clamp(caustic(uv, aspect, 0.6 + 0.8 * u_amt), 0.0, 1.0);
  vec4 res = layer(vec3(0.45, 0.78, 1.0), 0.55);
  res = over(res, layer(vec3(0.9, 1.0, 1.0), c));
  return res;
}

// Smoke: soft grey billows that roll and swirl like moving water. The domain warping makes the
// wisps fold into each other; every motion is a circle in u_otime, so it loops seamlessly.
// The noise coordinates are kept small (the octave offsets are wrapped) so that every phone's
// graphics chip computes identical values at a cell's corners; otherwise hard-edged blocks appear.
float fbm(vec2 p) {
  float v = 0.0;
  float a = 0.5;
  for (int i = 0; i < 4; i++) {
    v += a * vnoise(p);
    p = mat2(0.8, -0.6, 0.6, 0.8) * p * 2.03 + vec2(7.0, 3.0);   // turned each octave so no grid lines up
    a *= 0.5;
  }
  return v / 0.9375;
}

vec4 smokeLayer(vec2 uv, float aspect) {
  vec2 g = vec2(uv.x * aspect, uv.y) * u_odens * 0.2;
  float t = u_otime;
  vec2 q = vec2(fbm(g + 1.4 * vec2(cos(t), sin(t))),
                fbm(g + 5.2 + 1.4 * vec2(sin(t + 1.0), cos(t + 2.0))));
  float r = fbm(g + 2.6 * q + 0.9 * vec2(cos(t + 3.0), sin(t + 3.0)));
  // Thickness moves the cut-off: low = thin wisps, high = dense banks of smoke.
  float thick = (0.5 - u_amt) * 0.5;
  float dens = smoothstep(0.18 + thick, 0.68 + thick + 0.3 * u_oblur, r + 0.25 * (q.x - 0.5));
  vec3 shade = mix(vec3(0.30, 0.32, 0.37), vec3(0.97, 0.97, 1.0), smoothstep(0.2, 0.9, r));
  return layer(shade, dens * 0.95);
}

// The user's own picture, one copy per cell. y is flipped so the picture is upright.
vec4 customLayer(vec2 uv, float aspect) {
  vec2 g = vec2(uv.x * aspect, uv.y) * u_odens;
  float ink = texture2D(u_tex, vec2(g.x, -g.y), u_oblur * 6.0).a;
  ink = mix(ink, 1.0 - ink, u_cinvert);
  return layer(vec3(u_cwhite), ink);
}

// Electric sparkle: thin crackling filaments that wander and flicker, with twinkling points.
// Everything moves in loops of u_otime (period 2*pi), so the animation repeats without a jump.
float electric(vec2 uv, float aspect) {
  vec2 g = vec2(uv.x * aspect, uv.y) * u_odens * 0.8;
  float t = u_otime;
  float sharp = mix(26.0, 7.0, u_oblur);
  float bolts = 0.0;
  for (int n = 0; n < 3; n++) {
    float fn = float(n);
    vec2 path = vec2(cos(t * (1.0 + fn) + fn * 2.1), sin(t * (1.0 + fn) + fn * 2.1)) * (1.1 + 0.4 * fn);
    vec2 q = g * (1.0 + 0.7 * fn) + path + fn * 17.3;
    // Bend the coordinates with a second noise so the filaments are jagged, not smooth curves.
    q += 0.9 * (vec2(vnoise(q * 2.1 + 5.0), vnoise(q * 2.1 - 9.0)) - 0.5);
    float r = 1.0 - abs(2.0 * vnoise(q) - 1.0);
    float flick = 0.55 + 0.45 * sin(t * (2.0 + 3.0 * fn) + fn * 1.7 + 6.0 * vnoise(q * 0.5));
    bolts += (pow(r, sharp) + 0.18 * pow(r, sharp * 0.3)) * flick / (1.0 + 0.5 * fn);
  }
  // Twinkling points.
  vec2 cg = g * 2.2;
  vec2 cell = floor(cg);
  vec2 f = fract(cg) - 0.5;
  float h = hash21(cell + 7.7);
  vec2 offs = (vec2(hash21(cell + 1.3), hash21(cell + 4.9)) - 0.5) * 0.6;
  float d = length(f - offs);
  float tw = pow(max(0.0, sin(t * (1.0 + floor(h * 3.0)) + TAU * h)), 6.0);
  float spark = step(1.0 - 0.9 * u_amt, h) * tw * (1.0 - smoothstep(0.0, 0.14 + 0.2 * u_oblur, d));
  return clamp(bolts * mix(0.15, 1.85, u_amt) + spark, 0.0, 1.0);
}

// ---------------------------------------------------------------------------------------------
// Fade line: 1 where the overlay is shown, 0 where only the colours show.
// ---------------------------------------------------------------------------------------------

float fadeMask(vec2 uv, float aspect) {
  if (u_fadeOn < 0.5) {
    return 1.0;
  }
  vec2 r = vec2(uv.x * aspect, uv.y) - u_fA;
  float d = dot(r, u_fN);
  float k = (dot(r, u_fT) - u_fTP) / u_fSig;
  float shift = u_fShift * exp(-k * k);
  return smoothstep(-u_fW, u_fW, d - shift);
}

// ---------------------------------------------------------------------------------------------

void main() {
  vec2 uv = gl_FragCoord.xy / u_res;
  float aspect = u_res.x / u_res.y;
  float o = u_overlay;
  float fm = o > 0.5 ? fadeMask(uv, aspect) : 1.0;

  vec2 duv = vec2(0.0);
  float rippleK = o > 0.5 ? u_ripple * fm : 0.0;
  if (o > 0.5 && o < 1.5) {
    duv = frostShift(uv, aspect) * fm;
  } else if (o > 1.5 && o < 2.5) {
    duv = waterShift(uv, aspect, 0.15 + 1.7 * u_amt) * fm;
  } else if (o > 11.5) {
    duv = waterShift(uv, aspect, 1.0) * fm * 0.6;   // the colours beneath the smoke swim a little
  }

  vec3 col = washColour(uv + duv - 0.35 * u_tilt, aspect);

  // The overlay's own coordinates: turned about the screen's centre by the rotation setting.
  vec2 ouv = uv + u_tilt;
  vec2 ruv = ouv;
  if (abs(u_orot) > 0.0001) {
    vec2 rp = rot((ouv - 0.5) * vec2(aspect, 1.0), u_orot);
    ruv = rp / vec2(aspect, 1.0) + 0.5;
  }
  if (rippleK > 0.001) {
    ruv += rippleOffset(ruv, aspect) * rippleK * 2.0;
  }

  if (o > 0.5) {
    vec4 L;
    if (o < 1.5) {
      L = frostLayer(ruv, aspect);
    } else if (o < 2.5) {
      L = waterLayer(ruv, aspect);
    } else if (o < 8.5) {
      L = mosaic(ruv, aspect, o);
    } else if (o < 9.5) {
      L = honeycomb(ruv, aspect);
    } else if (o < 10.5) {
      L = harlequin(ruv, aspect);
    } else if (o < 11.5) {
      L = customLayer(ruv, aspect);
    } else if (o < 12.5) {
      L = smokeLayer(ruv, aspect);
    } else {
      L = vec4(0.0);
    }
    if (o > 12.5) {
      // Electric sparkle glows: it is added to the colours (blue-white, with a hot white core)
      // instead of being laid over them. Opacity sets how bright it is.
      float el = electric(ruv, aspect);
      float k = clamp(u_oalpha * 2.0, 0.0, 1.0) * fm;
      col += (vec3(0.62, 0.82, 1.0) * el + vec3(1.0) * pow(el, 3.0) * 0.5) * k;
    } else {
      float k = u_oalpha * fm;
      col = col * (1.0 - L.a * k) + L.rgb * k;
    }
  }

  if (u_caus > 0.001 && o < 1.5 || u_caus > 0.001 && o > 2.5) {
    // Water light over whatever overlay is chosen (the Water overlay already has its own).
    float cm = o > 0.5 ? fadeMask(uv, aspect) : 1.0;
    float cl = clamp(caustic(ruv, aspect, 1.0), 0.0, 1.0);
    col += vec3(0.85, 1.0, 1.0) * cl * u_caus * cm;
  }

  if (u_vigA > 0.001) {
    vec2 q = abs(uv - 0.5) * 2.0;
    float r = pow(q.x * q.x * q.x + q.y * q.y * q.y, 0.3333333);
    float w = smoothstep(1.0 - u_vigS, 1.0, r);
    col = mix(col, u_vigC, w * u_vigA);
  }

  // Tiny noise to hide banding in slow gradients.
  float n = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
  col += (n - 0.5) / 255.0;
  gl_FragColor = vec4(col, 1.0);
}
