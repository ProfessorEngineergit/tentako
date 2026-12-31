{
const still = matchMedia('(prefers-reduced-motion: reduce)').matches
const $ = q => document.querySelector(q), all = q => [...document.querySelectorAll(q)]
const noise = (x, y) => { const n = Math.sin(x * 127.1 + y * 311.7) * 43758.5453; return n - Math.floor(n) }
const mix = (a, b, k) => [a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k]
const ease = k => 1 - (1 - Math.min(Math.max(k, 0), 1)) ** 3
const hex = h => [1, 3, 5].map(i => parseInt(h.slice(i, i + 2), 16))

/* recordings play while they are on screen */
const seen = new IntersectionObserver(list => list.forEach(e => {
  const v = e.target
  if (!still) return e.isIntersecting ? v.play().catch(() => {}) : v.pause()
  // no motion: show how it ends
  if (e.isIntersecting && !v.dataset.done) {
    v.dataset.done = 1
    v.addEventListener('loadedmetadata', () => v.currentTime = v.duration - .1, { once: true })
    v.preload = 'auto'; v.load()
  }
}), { threshold: .25 })
all('video[data-loop]').forEach(v => { v.loop = true; v.muted = true; seen.observe(v) })

/* a wall of real tiles: small blocks with rounded edges, a light and a camera. waves lift and tilt them */
const VERT = `#version 300 es
precision highp float;
layout(location=0) in vec3 pos;      // outline -.5 to .5, z: 1 face, .8 rim, 0 foot
layout(location=1) in vec3 nrm;
layout(location=2) in vec2 cell;
uniform vec2 size; uniform float S, t, rise, calm, tinted;
uniform vec4 waves[6];               // x, y, age 0 to 1, height
uniform vec2 reach[6];               // how far it runs, how wide it is
uniform vec3 mouse;                  // x, y, height
uniform vec4 held; uniform vec3 heldColor;   // x, y, amount, radius
uniform vec3 dark, light, spark; uniform vec2 sparks;   // share of lit tiles behind the text and elsewhere
uniform vec4 quiet;                  // where the text is
uniform sampler2D shape; uniform vec4 body; uniform vec3 bodyColor;  // x, y, side, height
out vec3 tone; out vec3 n; out vec3 at; out float foot;
float hash(vec2 p){ vec3 q = fract(vec3(p.xyx) * .1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float octo(vec2 p){
  if (body.z <= 0.) return 0.;
  vec2 u = (p - body.xy) / body.z;
  float low = max(0., u.y - .52);
  u.x += sin(t * 1.4 + u.y * 7. + (u.x < .5 ? 0. : 2.4)) * low * .14 * calm;
  if (u.x < 0. || u.y < 0. || u.x > 1. || u.y > 1.) return 0.;
  float late = hash(floor(p / S)) * .9 + (1. - u.y) * .5;
  return smoothstep(.3, .6, textureLod(shape, u, 0.).r) * smoothstep(0., .7, rise - late);
}
float crest;
float lift(vec2 p){
  crest = 0.;
  float h = sin(p.x * .006 + t * .5) * sin(p.y * .008 - t * .4) * 5. * calm;
  for (int i = 0; i < 6; i++) {
    if (waves[i].w == 0.) continue;
    float a = waves[i].z, d = (distance(p, waves[i].xy) - reach[i].x * (1. - pow(1. - a, 2.2))) / reach[i].y;
    // a crest with a shallow trough in front and behind
    float e = exp(-d * d) * (1. - a) * smoothstep(0., .06, a);
    h += waves[i].w * (1. - .9 * d * d) * e; crest += waves[i].w * e;
  }
  float m = distance(p, mouse.xy) / 105.;
  h += mouse.z * exp(-m * m);
  float k = distance(p, held.xy) / held.w;
  h += held.z * 62. * exp(-k * k * 1.6);
  return h;
}
void main(){
  vec2 c = (cell + .5) * S;
  float r = hash(cell), o = octo(c), h = lift(c), ride = clamp(crest / 95., 0., 1.);
  bool still_ = c.x > quiet.x && c.y > quiet.y && c.x < quiet.z && c.y < quiet.w;
  float pick = hash(cell + 40.), beat = calm > 0. ? smoothstep(0., .5, sin(t * (.25 + r * .35) + pick * 60.)) : 1.;
  float on = step(1. - (still_ ? sparks.x : sparks.y), pick) * beat * (1. - o);
  float z = h + o * body.w + on * 9. + (r - .5) * 5.;
  // the slope tilts the tile, and with it the light on it
  vec2 g = vec2(lift(c + vec2(S, 0)) - lift(c - vec2(S, 0)), lift(c + vec2(0, S)) - lift(c - vec2(0, S))) / (2. * S);
  g = clamp(g, -.9, .9);
  vec3 up = normalize(vec3(-g, 1.)), ex = normalize(vec3(1., 0., g.x)), ey = cross(up, ex);
  float w = S * .88;
  vec3 q = vec3(pos.xy * w, (pos.z - 1.) * S * 2.2);
  vec3 v = vec3(c, z) + ex * q.x + ey * q.y + up * q.z;
  n = ex * nrm.x + ey * nrm.y + up * nrm.z; at = v; foot = pos.z;
  tone = mix(dark, light, r);
  tone = mix(tone, spark * (.55 + r * .45), on * (still_ ? .28 : .75));
  tone = mix(tone, bodyColor * (.74 + r * .26), o);
  float k = distance(c, held.xy) / held.w;
  tone = mix(tone, heldColor * (.6 + r * .4), ride * tinted);
  tone = mix(tone, heldColor * (.6 + r * .4), held.z * exp(-k * k * 1.3) * .9);
  float D = 1000.;
  vec2 mid = size * .5, s = mid + (v.xy - mid) * D / (D - v.z);
  gl_Position = vec4((s / size * 2. - 1.) * vec2(1, -1), -v.z / 1000., 1.);
}`
const FRAG = `#version 300 es
precision highp float;
in vec3 tone; in vec3 n; in vec3 at; in float foot; out vec4 color; uniform float gloss;
void main(){
  vec3 N = normalize(n), L = normalize(vec3(-.5, -.75, .85));
  float d = max(dot(N, L), 0.) / L.z;
  float s = pow(max(dot(N, normalize(L + vec3(0, 0, 1))), 0.), 38.);
  float deep = mix(.25, 1., smoothstep(0., .8, foot));
  color = vec4(tone * (.34 + .66 * d) * deep + (tone * .5 + .06) * s * gloss, 1.);
}`

function wall(canvas, host, o) {
  const g = canvas.getContext('webgl2', { antialias: true, alpha: false, powerPreference: 'low-power' })
  if (!g) return null
  canvas.addEventListener('webglcontextlost', () => canvas.style.display = 'none')
  const build = (type, src) => { const s = g.createShader(type); g.shaderSource(s, src); g.compileShader(s); return s }
  const p = g.createProgram()
  g.attachShader(p, build(g.VERTEX_SHADER, VERT)); g.attachShader(p, build(g.FRAGMENT_SHADER, FRAG)); g.linkProgram(p)
  if (!g.getProgramParameter(p, g.LINK_STATUS)) { console.error(g.getShaderInfoLog(g.getAttachedShaders(p)[0]) || g.getProgramInfoLog(p)); return null }
  g.useProgram(p)
  const at = {}, u = name => at[name] ??= g.getUniformLocation(p, name)

  // one block: face, rim, sides
  const ring = (half, r) => [[1, 1, 0], [-1, 1, 1], [-1, -1, 2], [1, -1, 3]].flatMap(([sx, sy, k]) => [0, 1, 2, 3].map(i => {
    const a = (k + i / 3) * Math.PI / 2
    return [sx * (half - r) + Math.cos(a) * r, sy * (half - r) + Math.sin(a) * r, Math.cos(a), Math.sin(a)]
  }))
  const face = ring(.41, .11), rim = ring(.5, .2), v = [], N = rim.length
  for (let i = 0; i < N; i++) {
    const j = (i + 1) % N, a = face[i], b = face[j], c = rim[i], d = rim[j]
    v.push(0, 0, 1, 0, 0, 1, a[0], a[1], 1, 0, 0, 1, b[0], b[1], 1, 0, 0, 1)
    const A = [a[0], a[1], 1, a[2] * .3, a[3] * .3, .95], B = [b[0], b[1], 1, b[2] * .3, b[3] * .3, .95], C = [c[0], c[1], .94, c[2] * .85, c[3] * .85, .5], E = [d[0], d[1], .94, d[2] * .85, d[3] * .85, .5]
    v.push(...A, ...C, ...B, ...B, ...C, ...E)
    const F = [c[0], c[1], .94, c[2], c[3], 0], G = [d[0], d[1], .94, d[2], d[3], 0], H = [c[0], c[1], 0, c[2], c[3], 0], I = [d[0], d[1], 0, d[2], d[3], 0]
    v.push(...F, ...H, ...G, ...G, ...H, ...I)
  }
  g.bindBuffer(g.ARRAY_BUFFER, g.createBuffer()); g.bufferData(g.ARRAY_BUFFER, new Float32Array(v), g.STATIC_DRAW)
  g.enableVertexAttribArray(0); g.vertexAttribPointer(0, 3, g.FLOAT, false, 24, 0)
  g.enableVertexAttribArray(1); g.vertexAttribPointer(1, 3, g.FLOAT, false, 24, 12)
  const cells = g.createBuffer(); g.bindBuffer(g.ARRAY_BUFFER, cells); g.enableVertexAttribArray(2); g.vertexAttribPointer(2, 2, g.FLOAT, false, 0, 0); g.vertexAttribDivisor(2, 1)
  g.enable(g.DEPTH_TEST)
  if (o.shape) {
    g.bindTexture(g.TEXTURE_2D, g.createTexture()); g.texImage2D(g.TEXTURE_2D, 0, g.RGBA, g.RGBA, g.UNSIGNED_BYTE, o.shape)
    for (const k of [g.TEXTURE_WRAP_S, g.TEXTURE_WRAP_T]) g.texParameteri(g.TEXTURE_2D, k, g.CLAMP_TO_EDGE)
    g.texParameteri(g.TEXTURE_2D, g.TEXTURE_MIN_FILTER, g.LINEAR)
  }
  const rgb = h => hex(h).map(c => c / 255)
  for (const k of ['dark', 'light', 'spark', 'bodyColor', 'heldColor']) g.uniform3fv(u(k), rgb(o[k] || '#000000'))
  g.uniform2fv(u('sparks'), o.sparks || [0, 0]); g.uniform1f(u('calm'), still ? 0 : 1); g.uniform1f(u('gloss'), o.gloss ?? .5); g.uniform1f(u('tinted'), o.heldColor ? .85 : 0)
  g.clearColor(...rgb(o.gap), 1)

  const w = { W: 0, H: 0, S: 20, held: [0, 0, 0, 300], body: [0, 0, 0, 0], quiet: [0, 0, 0, 0], t: 0 }
  let count = 0, waves = [], shown = false, running = false, last = 0, mx = 0, my = 0, mz = 0, want = 0
  const size = () => {
    const r = host.getBoundingClientRect(), d = Math.min(devicePixelRatio || 1, 2)
    if (Math.abs(r.width - w.W) < 1 && Math.abs(r.height - w.H) < 1) return
    w.W = r.width; w.H = r.height; w.S = w.W < 820 ? 17 : 22
    canvas.width = w.W * d; canvas.height = w.H * d; g.viewport(0, 0, canvas.width, canvas.height)
    const list = [], X = Math.ceil(w.W / w.S) + 3, Y = Math.ceil(w.H / w.S) + 3
    for (let y = -3; y < Y; y++) for (let x = -3; x < X; x++) list.push(x, y)
    count = list.length / 2
    g.bindBuffer(g.ARRAY_BUFFER, cells); g.bufferData(g.ARRAY_BUFFER, new Float32Array(list), g.STATIC_DRAW)
    draw()
  }
  function draw() {
    const now = performance.now()
    o.before?.(w)
    waves = waves.filter(a => now - a.t0 < a.life)
    const a = new Float32Array(24), b = new Float32Array(12)
    waves.forEach((q, i) => { a.set([q.x, q.y, (now - q.t0) / q.life, q.high], i * 4); b.set([q.reach, q.wide], i * 2) })
    g.uniform4fv(u('waves'), a); g.uniform2fv(u('reach'), b)
    g.uniform2f(u('size'), w.W, w.H); g.uniform1f(u('S'), w.S); g.uniform1f(u('t'), w.t); g.uniform1f(u('rise'), still ? 9 : w.t - .1)
    g.uniform3f(u('mouse'), mx, my, mz); g.uniform4fv(u('held'), w.held); g.uniform4fv(u('body'), w.body); g.uniform4fv(u('quiet'), w.quiet)
    g.clear(g.COLOR_BUFFER_BIT | g.DEPTH_BUFFER_BIT)
    g.drawArraysInstanced(g.TRIANGLES, 0, v.length / 6, count)
  }
  const loop = now => {
    if (!shown || document.hidden) return running = false
    const dt = Math.min((now - last) / 1000, .05); last = now; w.t += dt
    mz += (want - mz) * Math.min(1, dt * 5)
    draw(); requestAnimationFrame(loop)
  }
  const wake = () => { if (!still && shown && !running) { running = true; last = performance.now(); requestAnimationFrame(loop) } }
  w.wave = (x, y, q) => { if (!still) { waves.push({ x, y, t0: performance.now(), life: 3000, reach: 760, wide: 85, high: 46, ...q }); if (waves.length > 6) waves.shift() } }
  const spot = e => { const r = host.getBoundingClientRect(); return [e.clientX - r.left, e.clientY - r.top] }
  host.addEventListener('pointerdown', e => { if (!e.target.closest('a,button,video')) w.wave(...spot(e)) })
  host.addEventListener('pointermove', e => { if (e.pointerType === 'mouse') { const [x, y] = spot(e); if (mz < 1) { mx = x; my = y } mx += (x - mx) * .35; my += (y - my) * .35; want = 26 } })
  host.addEventListener('pointerleave', () => want = 0)
  document.addEventListener('visibilitychange', wake)
  new ResizeObserver(size).observe(host)
  new IntersectionObserver(([e]) => { shown = e.isIntersecting; wake() }, { rootMargin: '80px' }).observe(host)
  return w
}

/* first screen: the octopus stands out of the wall and moves its arms */
{
  const octo = new Path2D('M54,30c-11,0 -19,8 -19,19c0,6 2,10 5,13c-1,5 -4,8 -8,9c4,4 11,3 14,-4c0,6 -1,10 -4,13c6,0 10,-4 11,-11h2c1,7 5,11 11,11c-3,-3 -4,-7 -4,-13c3,7 10,8 14,4c-4,-1 -7,-4 -8,-9c3,-3 5,-7 5,-13c0,-11 -8,-19 -19,-19z')
  // 48 units wide with 4 to spare around it
  const shape = document.createElement('canvas'); shape.width = shape.height = 256
  const q = shape.getContext('2d'); q.fillStyle = '#000'; q.fillRect(0, 0, 256, 256)
  q.setTransform(256 / 56, 0, 0, 256 / 56, -26 * 256 / 56, -27 * 256 / 56); q.fillStyle = '#fff'; q.fill(octo)
  const head = $('header'), film = $('.hero video')
  let last = 0
  wall($('#tiles'), head, {
    gap: '#030508', dark: '#121820', light: '#1c242e', spark: '#36c552', sparks: [.04, .2], bodyColor: '#a9b8ff', shape,
    before(w) {
      const narrow = w.W < 820, side = (narrow ? Math.min(w.W * .98, 440) : Math.min(w.H * .98, w.W * .5)) * 56 / 48
      const x = (narrow ? w.W / 2 : Math.min(w.W * .74, w.W / 2 + 330)) - side / 2, y = narrow ? w.H - 540 - side * 3 / 56 : (w.H - side) / 2 + 20
      w.body = [x, y + (still ? 0 : Math.sin(w.t * .8) * 9), side, 34]
      w.quiet = narrow ? [-99, -99, w.W + 99, w.H - 540] : [-99, -99, w.W * .5, w.H + 99]
      // the row in the recording goes, the wall feels it
      const now = film.currentTime
      if (last < 2.2 && now >= 2.2 && now < 2.6) {
        const a = head.getBoundingClientRect(), b = film.getBoundingClientRect()
        w.wave(b.right - a.left, b.top - a.top + b.width * .62, { high: 34, reach: 620 })
      }
      last = now
    },
  })
}

/* merge: the wall swells while the button is held, and lets go with the merge */
{
  const host = $('#merge'), film = host.querySelector('video'), from = 1.35, full = 2.85
  let last = 0, p = 0, t0 = 0
  wall(host.querySelector('.field'), host, {
    gap: '#050409', dark: '#15131f', light: '#201d2e', spark: '#36c552', sparks: [.05, .05], heldColor: '#a371f7',
    before(w) {
      const a = host.getBoundingClientRect(), b = film.getBoundingClientRect(), now = film.currentTime
      const x = b.left - a.left + b.width / 2, y = b.top - a.top + b.height * .86
      const want = now >= from && now < full ? (now - from) / (full - from) : 0
      const dt = Math.min(w.t - t0, .1); t0 = w.t
      p += (want - p) * Math.min(1, dt * (want > p ? 20 : 2.2))
      w.held = [x, y, p, 170 + 330 * p]
      if (last < full && now >= full && now < full + .5) w.wave(x, y, { high: 95, reach: Math.max(w.W, 900), wide: 120, life: 3600 })
      last = now
    },
  })
}

/* the last wall */
wall($('.install .field'), $('.install'), {
  gap: '#030604', dark: '#10190f', light: '#18251a', spark: '#36c552', sparks: [.14, .14],
  before(w) { w.quiet = [-99, -99, w.W + 99, w.H + 99] },
})

const spot = (el, host) => { const a = el.getBoundingClientRect(), b = host.getBoundingClientRect(); return [a.left - b.left + a.width / 2, a.top - b.top + a.height / 2] }

/* themes: background, text, accent as in the app. the new one runs over the section tile by tile */
{
  const themes = [
    ['DRACULA', 'Dracula', '#282a36', '#f8f8f2', '#bd93f9'],
    ['CATPPUCCIN', 'Catppuccin', '#1e1e2e', '#cdd6f4', '#cba6f7'],
    ['GRUVBOX', 'Gruvbox', '#282828', '#ebdbb2', '#fe8019'],
    ['ROSE_PINE', 'Rosé Pine', '#191724', '#e0def4', '#c4a7e7'],
    ['NORD', 'Nord', '#2e3440', '#eceff4', '#88c0d0'],
    ['TOKYO_NIGHT', 'Tokyo Night', '#1a1b26', '#c0caf5', '#7aa2f7'],
    ['GITHUB', 'GitHub dark', '#0d1117', '#f0f6fc', '#4493f8'],
    ['LIGHT', 'GitHub light', '#ffffff', '#1f2328', '#0969da'],
  ]
  const box = $('#themes'), shot = $('#shot'), pick = $('.pick'), c = box.querySelector('.field'), g = c.getContext('2d')
  let turn = 0
  function spread(from, bg, ac) {
    const r = box.getBoundingClientRect(), d = Math.min(devicePixelRatio || 1, 1.5), S = r.width < 820 ? 20 : 30, mine = ++turn
    const old = hex(getComputedStyle(box).getPropertyValue('--bg').trim()), next = hex(bg), hue = hex(ac)
    // only what is in the window has to move
    const top = Math.max(0, -r.top), H = Math.min(r.bottom, innerHeight) - Math.max(r.top, 0)
    c.style.top = top + 'px'; c.style.height = H + 'px'
    c.width = r.width * d; c.height = H * d; g.setTransform(d, 0, 0, d, 0, 0)
    const [x0, y0] = spot(from, box), far = Math.hypot(r.width, H), t0 = performance.now()
    box.style.setProperty('--bg', bg)
    requestAnimationFrame(function step(now) {
      if (mine !== turn) return
      const front = (now - t0) / 1300 * (far + 300)
      g.clearRect(0, 0, r.width, H)
      for (let y = 0; y * S < H; y++) for (let x = 0; x * S < r.width; x++) {
        const k = (front - Math.hypot(x * S - x0, y * S + top - y0) - noise(x, y) * 90) / 200
        if (k >= 1) continue
        if (k <= 0) { g.fillStyle = `rgb(${old})`; g.fillRect(x * S, y * S, S + .5, S + .5); continue }
        // turns over once: old side, accent on the edge, new side
        const s = Math.abs(1 - 2 * k), a = mix(k < .5 ? old : next, hue, (1 - s) * .8)
        g.fillStyle = `rgb(${a.map(Math.round)})`; g.fillRect(x * S + 1, y * S + S * (1 - s) / 2, S - 2, S * s)
      }
      if (front < far + 300) requestAnimationFrame(step); else g.clearRect(0, 0, r.width, H)
    })
  }
  themes.forEach(([file, name, bg, fg, ac], i) => {
    const b = document.createElement('button')
    b.type = 'button'; b.textContent = name; b.setAttribute('aria-pressed', i === 0)
    b.onclick = () => {
      if (b.getAttribute('aria-pressed') === 'true') return
      pick.querySelectorAll('button').forEach(o => o.setAttribute('aria-pressed', o === b))
      const img = new Image(); img.src = `i/${file}.webp`
      if (still) box.style.setProperty('--bg', bg); else spread(b, bg, ac)
      box.style.setProperty('--fg', fg); box.style.setProperty('--ac', ac)
      setTimeout(() => { if (b.getAttribute('aria-pressed') === 'true') shot.src = img.src }, still ? 0 : 450)
    }
    pick.append(b)
  })
}

/* on a phone there is room for one of the others next to Tentako */
{
  const table = $('.compare table'), pick = $('.compare .pick')
  table.querySelectorAll('thead th').forEach((th, i) => {
    if (!i) return
    const b = document.createElement('button')
    b.type = 'button'; b.textContent = th.textContent; b.setAttribute('aria-pressed', i === 1)
    b.onclick = () => { table.dataset.with = i; pick.querySelectorAll('button').forEach(o => o.setAttribute('aria-pressed', o === b)) }
    pick.append(b)
  })
}

/* between two sections the upper one falls apart while you scroll */
{
  const edges = all('main > .band').filter(s => !s.classList.contains('film')).map(s => {
    const c = document.createElement('canvas'); c.className = 'edge'; c.setAttribute('aria-hidden', 'true')
    s.querySelector('.in').before(c)
    return { s, c, g: c.getContext('2d'), prev: s.previousElementSibling }
  })
  const paint = () => edges.forEach(({ s, c, g, prev }) => {
    const y0 = s.getBoundingClientRect().top, W = s.clientWidth, S = W < 820 ? 15 : 20, rows = W < 820 ? 3 : 5, H = rows * S, d = Math.min(devicePixelRatio || 1, 2)
    if (y0 > innerHeight || y0 < -H) return
    if (c.width !== Math.round(W * d)) { c.width = Math.round(W * d); c.height = H * d; c.style.height = H + 'px'; }
    g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, W, H); g.fillStyle = getComputedStyle(prev).backgroundColor
    // 0 when it comes in at the bottom, 1 near the top
    const p = still ? .45 : 1 - y0 / innerHeight
    for (let y = 0; y < rows; y++) for (let x = 0; x * S < W; x++) {
      const k = Math.min(1, Math.max(0, (1.5 - p * 1.25 - (y + .5) / rows * .75 - noise(x + 5, y + 21) * .6) * 3.5))
      if (k <= .02) continue
      if (k > .97) { g.fillRect(x * S, y * S, S + .5, S + .5); continue }
      const z = S * k; g.beginPath(); g.roundRect(x * S + (S - z) / 2, y * S + (S - z) / 2, z, z, 3); g.fill()
    }
  })
  let due = false
  const soon = () => { if (!due) { due = true; requestAnimationFrame(() => { due = false; paint() }) } }
  addEventListener('scroll', soon, { passive: true }); addEventListener('resize', soon); paint()
}
}
