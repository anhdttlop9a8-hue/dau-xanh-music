// Đậu xanh Music — Unified Rust Desktop (.exe) & Web Engine v2.7.1 (Liquid Glass Studio)
// Shares the EXACT same Supabase server, 10 VIP Avatar Frames, Admin Center, Lyrics & Multi-Source Playback as Android!
(function () {
  const SUPABASE_URL = 'https://kqpfhbyieqrkgdppndyt.supabase.co';
  const SUPABASE_KEY = 'sb_publishable_36C5eSk-ho_9HNffu9Kl9g_EL0vXfX3';
  const ADMIN_EMAIL = 'anhdtt.lop9a8@gmail.com';
  const PIPED_MIRRORS = [
    'https://api.piped.private.coffee',
    'https://pipedapi.kavin.rocks',
    'https://pipedapi.adminforge.de',
    'https://pipedapi.drgns.space',
  ];

  const IS_DESKTOP = new URLSearchParams(location.search).get('desktop') === '1' ||
    location.hostname === '127.0.0.1' || location.hostname === 'localhost';

  const LS = {
    get(k, fallback) {
      try { const v = localStorage.getItem('dx_' + k); return v ? JSON.parse(v) : fallback; } catch { return fallback; }
    },
    set(k, v) {
      try { localStorage.setItem('dx_' + k, JSON.stringify(v)); } catch {}
    },
  };

  const state = {
    queue: [],
    index: -1,
    lyrics: [],
    lyricsSynced: false,
    shuffle: false,
    repeat: false,
    crossfade: LS.get('crossfade', true),
    autoTranslate: LS.get('autoTranslate', true),
    tiktokPunch: LS.get('tiktokPunch', true),
    theme: LS.get('theme', 'auto'),
    glass: LS.get('glass', 'on'),
    volume: LS.get('volume', 0.9),
    favorites: LS.get('favorites', []),
    playlists: LS.get('playlists', []),
    profile: LS.get('profile', { name: '', photo: '', frame: 'vip_supreme' }),
    session: LS.get('session', null),
    users: [],
    topSongs: [],
    announcements: [],
    searchSource: 'all',
    sleepEndMs: 0,
    hls: null,
    lastTickMs: 0,
    countedId: '',
    seeking: false,
  };

  function proxyAssetUrl(url) {
    if (!url) return '';
    if (IS_DESKTOP && url.startsWith('http')) {
      return `/api/proxy?url=${encodeURIComponent(url)}`;
    }
    return url;
  }

  window.DauXanhState = {
    isDesktop: IS_DESKTOP,
    proxyAssetUrl,
    getStoryContext: () => ({
      track: state.queue[state.index] || null,
      lyrics: state.lyrics || [],
    }),
  };

  const audio = document.getElementById('audio-el');
  audio.volume = state.volume;

  function toast(msg) {
    const el = document.getElementById('toast');
    if (!el) return;
    el.textContent = msg;
    el.classList.remove('is-hidden');
    clearTimeout(toast._t);
    toast._t = setTimeout(() => el.classList.add('is-hidden'), 3000);
  }

  function fmtTime(sec) {
    if (!sec || !isFinite(sec)) return '0:00';
    const m = Math.floor(sec / 60), s = Math.floor(sec % 60);
    return `${m}:${String(s).padStart(2, '0')}`;
  }

  function fmtHours(ms) {
    const mins = Math.floor((ms || 0) / 60000);
    if (mins < 60) return `${mins} phút`;
    return `${Math.floor(mins / 60)}g ${mins % 60}p`;
  }

  function escapeHtml(s) {
    return String(s || '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  }

  function sourceMeta(src, id) {
    if (src === 'zing' || (id && id.startsWith('zmp3:'))) return { label: 'Zing MP3', cls: 'src-zing' };
    if (src === 'soundcloud' || (id && id.startsWith('sc:'))) return { label: 'SoundCloud', cls: 'src-soundcloud' };
    return { label: 'YouTube Music', cls: 'src-youtube' };
  }

  function sendWinIpc(cmd) {
    try {
      if (window.ipc && typeof window.ipc.postMessage === 'function') {
        window.ipc.postMessage(cmd);
      }
    } catch {}
  }

  // ---- Dynamic Album Cover Color Extraction (tints living ambient mesh + visualizer) ----
  function extractDynamicAccent(coverUrl) {
    if (!coverUrl) return;
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = () => {
      try {
        const c = document.createElement('canvas');
        c.width = 16; c.height = 16;
        const ctx = c.getContext('2d');
        ctx.drawImage(img, 0, 0, 16, 16);
        const data = ctx.getImageData(0, 0, 16, 16).data;
        let bestR = 30, bestG = 215, bestB = 96, bestScore = -1;
        let avgR = 0, avgG = 0, avgB = 0, cnt = 0;
        for (let i = 0; i < data.length; i += 4) {
          const r = data[i], g = data[i + 1], b = data[i + 2];
          avgR += r; avgG += g; avgB += b; cnt++;
          const max = Math.max(r, g, b), min = Math.min(r, g, b);
          const sat = max === 0 ? 0 : (max - min) / max;
          const lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255;
          const score = sat * 2.2 - Math.abs(lum - 0.58);
          if (score > bestScore && max > 85) {
            bestScore = score;
            bestR = r; bestG = g; bestB = b;
          }
        }
        if (cnt > 0) {
          avgR = Math.round(avgR / cnt);
          avgG = Math.round(avgG / cnt);
          avgB = Math.round(avgB / cnt);
        }
        // Boost vibrancy slightly so dark glass surfaces stay luminous
        const boost = (v) => Math.min(245, Math.max(48, Math.round(v * 1.12)));
        const r1 = boost(bestR), g1 = boost(bestG), b1 = boost(bestB);
        const root = document.documentElement.style;
        root.setProperty('--art-c1', `rgba(${r1}, ${g1}, ${b1}, 0.30)`);
        root.setProperty('--art-c2', `rgba(${boost(avgB)}, ${boost(avgR)}, ${boost(avgG)}, 0.22)`);
        root.setProperty('--art-c3', `rgba(${boost(avgG)}, ${boost(avgB)}, ${boost(avgR)}, 0.16)`);
        const hex = '#' + [r1, g1, b1].map((v) => v.toString(16).padStart(2, '0')).join('');
        window.DAUXANH_ACCENT = hex;
      } catch {}
    };
    img.src = proxyAssetUrl(coverUrl);
  }

  // ---- Cursor-Tracking iOS 27 Liquid Glass Caustic Sheen (rAF-throttled) ----
  function initLiquidGlassCursor() {
    let lastEl = null;
    let pending = null;
    window.addEventListener('pointermove', (e) => {
      if (document.documentElement.getAttribute('data-glass') === 'off') return;
      pending = e;
      if (initLiquidGlassCursor._raf) return;
      initLiquidGlassCursor._raf = requestAnimationFrame(() => {
        initLiquidGlassCursor._raf = 0;
        const ev = pending;
        if (!ev) return;
        const el = ev.target && ev.target.closest ? ev.target.closest('.glass-surface') : null;
        if (lastEl && lastEl !== el) {
          lastEl.style.setProperty('--glint', '0');
        }
        if (el) {
          const r = el.getBoundingClientRect();
          el.style.setProperty('--mx', `${(ev.clientX - r.left).toFixed(1)}px`);
          el.style.setProperty('--my', `${(ev.clientY - r.top).toFixed(1)}px`);
          el.style.setProperty('--glint', '1');
        }
        lastEl = el;
      });
    }, { passive: true });
  }

  // ---- Theme / Glass / DSP Toggles ----
  function applyAppearance() {
    document.documentElement.setAttribute('data-theme', state.theme);
    document.documentElement.setAttribute('data-glass', state.glass);
    const tLabel = document.getElementById('theme-label');
    if (tLabel) tLabel.textContent = state.theme === 'dark' ? 'Nền Tối' : state.theme === 'light' ? 'Nền Sáng' : 'Tự động';
    document.getElementById('btn-glass-toggle')?.classList.toggle('active', state.glass === 'on');
    document.getElementById('btn-tiktok-toggle')?.classList.toggle('active', state.tiktokPunch);
    if (window.DauXanhAudioDsp) window.DauXanhAudioDsp.setTikTokPunch(state.tiktokPunch);
  }

  // ---- Custom Prism Slider Helper ----
  function bindPrismSlider(el, { onInput, onHover }) {
    if (!el) return;
    const fill = el.querySelector('.prism-fill');
    const thumb = el.querySelector('.prism-thumb');
    let dragging = false;

    const fracFromEvent = (e) => {
      const r = el.getBoundingClientRect();
      return Math.min(1, Math.max(0, (e.clientX - r.left) / Math.max(1, r.width)));
    };
    const paint = (f) => {
      const pct = `${(f * 100).toFixed(2)}%`;
      if (fill) fill.style.width = pct;
      if (thumb) thumb.style.left = pct;
    };

    el.addEventListener('pointerdown', (e) => {
      dragging = true;
      el.classList.add('dragging');
      el.setPointerCapture(e.pointerId);
      const f = fracFromEvent(e);
      paint(f);
      if (onInput) onInput(f, true);
    });
    el.addEventListener('pointermove', (e) => {
      const f = fracFromEvent(e);
      if (onHover) onHover(f);
      if (dragging) {
        paint(f);
        if (onInput) onInput(f, true);
      }
    });
    const end = (e) => {
      if (!dragging) return;
      dragging = false;
      el.classList.remove('dragging');
      const f = fracFromEvent(e);
      paint(f);
      if (onInput) onInput(f, false);
    };
    el.addEventListener('pointerup', end);
    el.addEventListener('pointercancel', end);
    return { setFraction: paint, isDragging: () => dragging };
  }

  // ---- Backend API ----
  async function fetchJsonSafe(url, opts) {
    const res = await fetch(url, opts);
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.json();
  }

  async function apiHome() {
    if (IS_DESKTOP) return await fetchJsonSafe('/api/home');
    const [chart, fresh] = await Promise.all([
      webSearchPiped('V-Pop Top Hit 2026', 14),
      webSearchPiped('Nhạc trẻ mới phát hành 2026', 14),
    ]);
    return { chart, newReleases: fresh };
  }

  async function webSearchPiped(q, limit) {
    for (const base of PIPED_MIRRORS) {
      try {
        const data = await fetchJsonSafe(`${base}/search?q=${encodeURIComponent(q)}&filter=music_songs`);
        const items = (data.items || []).slice(0, limit).map((it) => {
          const vid = (it.url || '').split('v=')[1]?.split('&')[0] || '';
          return {
            id: vid,
            title: it.title || '',
            artist: it.uploaderName || 'YouTube Music',
            thumbnail: it.thumbnail || '',
            duration_sec: it.duration || 0,
            source: 'youtube',
          };
        }).filter((t) => t.id);
        if (items.length) return items;
      } catch {}
    }
    return [];
  }

  async function apiSearch(q, source) {
    if (IS_DESKTOP) {
      const data = await fetchJsonSafe(`/api/search?q=${encodeURIComponent(q)}&source=${encodeURIComponent(source)}`);
      return data.tracks || [];
    }
    const query = source === 'soundcloud' ? `${q} remix soundcloud` : source === 'zing' ? `${q} official audio` : q;
    return await webSearchPiped(query, 24);
  }

  async function apiResolveStream(track) {
    if (IS_DESKTOP) {
      return await fetchJsonSafe(
        `/api/stream?id=${encodeURIComponent(track.id)}&title=${encodeURIComponent(track.title)}&artist=${encodeURIComponent(track.artist)}`
      );
    }
    let vid = track.id;
    if (vid.startsWith('zmp3:') || vid.startsWith('sc:')) {
      const found = await webSearchPiped(`${track.title} ${track.artist}`, 2);
      if (found[0]) vid = found[0].id;
    }
    for (const base of PIPED_MIRRORS) {
      try {
        const data = await fetchJsonSafe(`${base}/streams/${encodeURIComponent(vid)}`);
        const streams = (data.audioStreams || []).filter((s) => s.url && s.url.startsWith('http'));
        streams.sort((a, b) => (b.bitrate || 0) - (a.bitrate || 0));
        if (streams[0]) return { ok: true, url: streams[0].url, isHls: false, source: 'youtube' };
        if (data.hls) return { ok: true, url: data.hls, isHls: true, source: 'youtube' };
      } catch {}
    }
    return { ok: false, error: 'Không lấy được luồng phát trên trình duyệt (dùng bản Windows .exe Rust để phát 100% không giới hạn).' };
  }

  async function apiRelated(track) {
    if (IS_DESKTOP) {
      const data = await fetchJsonSafe(
        `/api/related?id=${encodeURIComponent(track.id)}&title=${encodeURIComponent(track.title)}&artist=${encodeURIComponent(track.artist)}`
      );
      return data.tracks || [];
    }
    return await webSearchPiped(`${track.artist} ${track.title}`, 12);
  }

  async function apiLyrics(track) {
    if (IS_DESKTOP) {
      return await fetchJsonSafe(
        `/api/lyrics?title=${encodeURIComponent(track.title)}&artist=${encodeURIComponent(track.artist)}&duration=${track.duration_sec || 0}&translate=${state.autoTranslate ? 1 : 0}`
      );
    }
    try {
      const res = await fetch(`https://lrclib.net/api/search?q=${encodeURIComponent(track.title + ' ' + track.artist)}`);
      const arr = await res.json();
      const pick = (arr || []).find((x) => x.syncedLyrics) || (arr || [])[0];
      if (!pick) return { synced: false, lines: [] };
      const lines = [];
      if (pick.syncedLyrics) {
        pick.syncedLyrics.split('\n').forEach((row) => {
          const m = row.trim().match(/^\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\]\s*(.*)$/);
          if (m && m[4].trim()) {
            const frac = m[3] || '0';
            const ms = frac.length === 1 ? +frac * 100 : frac.length === 2 ? +frac * 10 : +frac.slice(0, 3);
            lines.push({ time_ms: +m[1] * 60000 + +m[2] * 1000 + ms, text: m[4].trim(), vi: null });
          }
        });
        return { synced: true, lines };
      }
      if (pick.plainLyrics) {
        pick.plainLyrics.split('\n').filter((x) => x.trim()).forEach((t, i) => {
          lines.push({ time_ms: i * 3500, text: t.trim(), vi: null });
        });
        return { synced: false, lines };
      }
    } catch {}
    return { synced: false, lines: [] };
  }

  // ---- Track Cards & Rows with Floating Play FAB & Live EQ Indicator ----
  function renderSkeletonGrid(container, count = 8) {
    container.innerHTML = '';
    for (let i = 0; i < count; i++) {
      const s = document.createElement('div');
      s.className = 'skel-card';
      s.innerHTML = `<div class="skel-box"></div><div class="skel-line"></div><div class="skel-line short"></div>`;
      container.appendChild(s);
    }
  }

  function currentTrackId() {
    return state.queue[state.index]?.id || '';
  }

  function refreshActiveTrackBadges() {
    const curId = currentTrackId();
    document.querySelectorAll('[data-track-id]').forEach((el) => {
      const isCur = el.dataset.trackId === curId;
      el.classList.toggle('is-playing', isCur);
      const fab = el.querySelector('.card-play-fab');
      if (fab) {
        fab.innerHTML = isCur
          ? `<div class="eq-bars"><span></span><span></span><span></span></div>`
          : `<svg viewBox="0 0 24 24" width="18" height="18" fill="currentColor"><path d="M8 5.2v13.6L19.5 12 8 5.2z"/></svg>`;
      }
    });
  }

  function renderCard(track, onClick, staggerIdx = 0) {
    const sm = sourceMeta(track.source, track.id);
    const isCur = track.id === currentTrackId();
    const div = document.createElement('div');
    div.className = 'track-card glass-surface' + (isCur ? ' is-playing' : '');
    div.dataset.trackId = track.id;
    div.style.setProperty('--stagger', String(Math.min(staggerIdx, 14)));
    div.innerHTML = `
      <div class="track-cover-wrap">
        <img class="track-cover" src="${escapeHtml(track.thumbnail)}" loading="lazy" alt="" />
        <span class="src-badge ${sm.cls}">${sm.label}</span>
        <div class="card-play-fab">${isCur
          ? `<div class="eq-bars"><span></span><span></span><span></span></div>`
          : `<svg viewBox="0 0 24 24" width="18" height="18" fill="currentColor"><path d="M8 5.2v13.6L19.5 12 8 5.2z"/></svg>`
        }</div>
      </div>
      <div class="track-title">${escapeHtml(track.title)}</div>
      <div class="track-artist">${escapeHtml(track.artist)}</div>
    `;
    div.addEventListener('click', onClick);
    return div;
  }

  function renderRow(track, onClick, staggerIdx = 0) {
    const sm = sourceMeta(track.source, track.id);
    const isCur = track.id === currentTrackId();
    const div = document.createElement('div');
    div.className = 'track-row glass-surface' + (isCur ? ' is-playing' : '');
    div.dataset.trackId = track.id;
    div.style.setProperty('--stagger', String(Math.min(staggerIdx, 18)));
    div.innerHTML = `
      <img src="${escapeHtml(track.thumbnail)}" loading="lazy" alt="" />
      <div class="track-row-meta">
        <div class="t">${escapeHtml(track.title)}</div>
        <div class="a">${escapeHtml(track.artist)}${track.duration_sec ? ` · ${fmtTime(track.duration_sec)}` : ''}</div>
      </div>
      <span class="inline-badge ${sm.cls}">${sm.label}</span>
    `;
    div.addEventListener('click', onClick);
    return div;
  }

  // ---- Playback Engine ----
  async function playQueue(tracks, startIdx = 0) {
    if (!tracks || !tracks.length) return;
    state.queue = tracks.slice();
    state.index = Math.max(0, Math.min(startIdx, state.queue.length - 1));
    await loadAndPlayCurrent();
  }

  async function loadAndPlayCurrent() {
    const track = state.queue[state.index];
    if (!track) return;

    updateNowPlayingUi(track);
    refreshActiveTrackBadges();
    renderQueuePane();
    state.lyrics = [];
    lastActiveLyric = -1;
    renderLyricsPane();

    const [streamRes, lyrRes] = await Promise.all([
      apiResolveStream(track),
      apiLyrics(track),
    ]);

    // Bail if user skipped to another song while awaiting
    if (state.queue[state.index]?.id !== track.id) return;

    state.lyrics = lyrRes.lines || [];
    state.lyricsSynced = !!lyrRes.synced;
    renderLyricsPane();

    if (!streamRes || !streamRes.ok || !streamRes.url) {
      toast(streamRes?.error || 'Không phát được bài này.');
      return;
    }

    if (state.hls) { state.hls.destroy(); state.hls = null; }
    if (window.DauXanhAudioDsp) window.DauXanhAudioDsp.attach(audio);

    const startPlayback = () => {
      if (state.crossfade && window.DauXanhAudioDsp) {
        window.DauXanhAudioDsp.fadeIn(1.2);
      }
      audio.play().catch(() => {});
    };

    if (streamRes.isHls && window.Hls && window.Hls.isSupported()) {
      state.hls = new window.Hls();
      state.hls.loadSource(streamRes.url);
      state.hls.attachMedia(audio);
      state.hls.on(window.Hls.Events.MANIFEST_PARSED, startPlayback);
    } else {
      audio.src = streamRes.url;
      startPlayback();
    }

    recordListeningTick(track, true, 0, track.id !== state.countedId);
    state.countedId = track.id;
    state.lastTickMs = Date.now();

    if (state.queue.length - state.index <= 2) {
      apiRelated(track).then((more) => {
        if (!more || !more.length) return;
        const existing = new Set(state.queue.map((t) => t.id));
        const fresh = more.filter((t) => !existing.has(t.id));
        if (fresh.length) {
          state.queue.push(...fresh);
          renderQueuePane();
        }
      });
    }
  }

  function setPlayPauseIcons(playing) {
    document.querySelectorAll('#mini-play .ico-play, #btn-play .ico-play').forEach((el) => el.classList.toggle('hidden', playing));
    document.querySelectorAll('#mini-play .ico-pause, #btn-play .ico-pause').forEach((el) => el.classList.toggle('hidden', !playing));
    document.getElementById('cover-stage')?.classList.toggle('is-playing', playing);
  }

  function updateNowPlayingUi(track) {
    document.getElementById('mini-player').classList.remove('is-hidden');
    document.getElementById('mini-cover').src = track.thumbnail || '';
    document.getElementById('mini-title').textContent = track.title;
    document.getElementById('mini-artist').textContent = track.artist;

    document.getElementById('player-cover').src = track.thumbnail || '';
    const bgCss = track.thumbnail ? `url("${track.thumbnail}")` : '';
    const bgA = document.getElementById('player-backdrop-a');
    const bgB = document.getElementById('player-backdrop-b');
    if (bgA) bgA.style.backgroundImage = bgCss;
    if (bgB) bgB.style.backgroundImage = bgCss;
    document.getElementById('player-title').textContent = track.title;
    document.getElementById('player-artist').textContent = track.artist;
    document.getElementById('player-source-badge').textContent = sourceMeta(track.source, track.id).label.toUpperCase();

    const liked = state.favorites.some((f) => f.id === track.id);
    document.getElementById('mini-like')?.classList.toggle('liked', liked);
    document.getElementById('player-like')?.classList.toggle('liked', liked);

    extractDynamicAccent(track.thumbnail);
  }

  // ---- Apple Music Depth-Blurred Kinetic Lyrics ----
  function renderLyricsPane() {
    const pane = document.getElementById('lyrics-pane');
    if (!pane) return;
    if (!state.lyrics.length) {
      pane.innerHTML = `<div class="muted-note" style="padding:24px;text-align:center">Đang tìm hoặc chưa có lời đồng bộ cho bài hát này.</div>`;
      return;
    }
    pane.innerHTML = '';
    state.lyrics.forEach((line, idx) => {
      const div = document.createElement('div');
      div.className = 'lyric-line';
      div.dataset.idx = String(idx);
      div.dataset.dist = idx === 0 ? '0' : idx === 1 ? '1' : 'far';
      div.innerHTML = `<div class="lyric-main">${escapeHtml(line.text)}</div>` +
        (line.vi ? `<div class="lyric-vi">${escapeHtml(line.vi)}</div>` : '');
      div.addEventListener('click', () => {
        if (state.lyricsSynced) audio.currentTime = line.time_ms / 1000;
      });
      pane.appendChild(div);
    });
  }

  let lastActiveLyric = -1;
  function syncLyricHighlight() {
    if (!state.lyrics.length || !state.lyricsSynced) return;
    const ms = audio.currentTime * 1000;
    let active = 0;
    for (let i = 0; i < state.lyrics.length; i++) {
      if (state.lyrics[i].time_ms <= ms) active = i; else break;
    }
    if (active === lastActiveLyric) return;
    lastActiveLyric = active;
    const pane = document.getElementById('lyrics-pane');
    pane.querySelectorAll('.lyric-line').forEach((el, i) => {
      const dist = Math.abs(i - active);
      el.classList.toggle('active', dist === 0);
      el.dataset.dist = dist === 0 ? '0' : dist === 1 ? '1' : dist === 2 ? '2' : 'far';
      if (dist === 0) el.scrollIntoView({ behavior: 'smooth', block: 'center' });
    });
  }

  function renderQueuePane() {
    const pane = document.getElementById('queue-pane');
    document.getElementById('queue-count').textContent = String(state.queue.length);
    pane.innerHTML = '';
    state.queue.forEach((t, idx) => {
      const row = renderRow(t, () => { state.index = idx; loadAndPlayCurrent(); }, idx);
      pane.appendChild(row);
    });
  }

  function toggleFavorite() {
    const t = state.queue[state.index];
    if (!t) return;
    const i = state.favorites.findIndex((f) => f.id === t.id);
    if (i >= 0) { state.favorites.splice(i, 1); toast('Đã bỏ thích'); }
    else { state.favorites.unshift(t); toast('Đã thêm vào Yêu thích'); }
    LS.set('favorites', state.favorites);
    updateNowPlayingUi(t);
    renderLibrary();
  }

  function nextTrack() {
    if (!state.queue.length) return;
    if (state.shuffle && state.queue.length > 1) {
      state.index = Math.floor(Math.random() * state.queue.length);
    } else if (state.index + 1 < state.queue.length) {
      state.index++;
    } else if (state.repeat) {
      state.index = 0;
    } else {
      return;
    }
    loadAndPlayCurrent();
  }

  function prevTrack() {
    if (audio.currentTime > 4) { audio.currentTime = 0; return; }
    if (state.index > 0) { state.index--; loadAndPlayCurrent(); }
  }

  // ---- Supabase Community, Auth, 10 VIP Frames & Admin ----
  function sbHeaders(token) {
    return {
      apikey: SUPABASE_KEY,
      Authorization: `Bearer ${token || SUPABASE_KEY}`,
      'Content-Type': 'application/json',
    };
  }

  function toAuthEmail(raw) {
    const clean = (raw || '').trim().toLowerCase();
    return clean.includes('@') ? clean : `${clean.replace(/[^a-z0-9._-]/g, '_')}@dauxanh.music`;
  }

  async function sbSignIn(user, pass) {
    const email = toAuthEmail(user);
    const res = await fetch(`${SUPABASE_URL}/auth/v1/token?grant_type=password`, {
      method: 'POST',
      headers: sbHeaders(),
      body: JSON.stringify({ email, password: pass }),
    });
    const data = await res.json();
    if (!res.ok || !data.access_token) throw new Error(data.error_description || data.msg || 'Sai tài khoản hoặc mật khẩu');
    const uid = data.user.id;
    const prof = await sbFetchProfile(uid);
    saveSession({
      userId: uid,
      email,
      username: prof?.username || user.split('@')[0],
      displayName: prof?.display_name || prof?.username || user.split('@')[0],
      role: prof?.role || (email === ADMIN_EMAIL ? 'admin' : 'user'),
      avatarUrl: prof?.avatar_url || '',
      avatarFrame: prof?.avatar_frame || state.profile.frame || 'none',
      accessToken: data.access_token,
      refreshToken: data.refresh_token || '',
    });
  }

  async function sbSignUp(user, displayName, pass) {
    const email = toAuthEmail(user);
    const uname = user.trim().split('@')[0].toLowerCase();
    const res = await fetch(`${SUPABASE_URL}/auth/v1/signup`, {
      method: 'POST',
      headers: sbHeaders(),
      body: JSON.stringify({ email, password: pass, data: { username: uname, display_name: displayName || uname } }),
    });
    const data = await res.json();
    if (!res.ok || !data.access_token) throw new Error(data.msg || data.error_description || 'Đăng ký thất bại');
    const uid = data.user.id;
    await fetch(`${SUPABASE_URL}/rest/v1/profiles`, {
      method: 'POST',
      headers: { ...sbHeaders(data.access_token), Prefer: 'resolution=merge-duplicates' },
      body: JSON.stringify({ id: uid, username: uname, display_name: displayName || uname, role: 'user', avatar_frame: state.profile.frame || 'none' }),
    }).catch(() => {});
    saveSession({
      userId: uid,
      email,
      username: uname,
      displayName: displayName || uname,
      role: email === ADMIN_EMAIL ? 'admin' : 'user',
      avatarUrl: '',
      avatarFrame: state.profile.frame || 'none',
      accessToken: data.access_token,
      refreshToken: data.refresh_token || '',
    });
  }

  async function sbFetchProfile(uid) {
    try {
      const arr = await fetchJsonSafe(`${SUPABASE_URL}/rest/v1/profiles?id=eq.${uid}&select=*`, { headers: sbHeaders() });
      return arr[0] || null;
    } catch { return null; }
  }

  function saveSession(sess) {
    state.session = sess;
    LS.set('session', sess);
    if (sess) {
      if (sess.displayName && !state.profile.name) state.profile.name = sess.displayName;
      if (sess.avatarUrl && !state.profile.photo) state.profile.photo = sess.avatarUrl;
      if (sess.avatarFrame) state.profile.frame = sess.avatarFrame;
      LS.set('profile', state.profile);
    }
    syncProfileUi();
    refreshCommunity();
  }

  async function recordListeningTick(track, playing, deltaMs, countPlay) {
    try {
      await fetch(`${SUPABASE_URL}/rest/v1/rpc/record_listening_tick`, {
        method: 'POST',
        headers: sbHeaders(state.session?.accessToken),
        body: JSON.stringify({
          p_song_id: track.id,
          p_title: track.title,
          p_artist: track.artist,
          p_cover: track.thumbnail || '',
          p_is_playing: playing,
          p_delta_ms: Math.min(120000, Math.max(0, Math.floor(deltaMs))),
          p_count_play: !!countPlay,
        }),
      });
    } catch {}
  }

  async function refreshCommunity() {
    try {
      const [users, top, anns] = await Promise.all([
        fetchJsonSafe(`${SUPABASE_URL}/rest/v1/profiles?select=*&order=last_active_at.desc&limit=200`, { headers: sbHeaders() }).catch(() => []),
        fetchJsonSafe(`${SUPABASE_URL}/rest/v1/song_stats?select=*&order=play_count.desc,total_listen_ms.desc&limit=50`, { headers: sbHeaders() }).catch(() => []),
        fetchJsonSafe(`${SUPABASE_URL}/rest/v1/announcements?select=*&order=pinned.desc,created_at.desc&limit=20`, { headers: sbHeaders() }).catch(() => []),
      ]);
      state.users = users;
      state.topSongs = top;
      state.announcements = anns;
      renderCommunity();
      if (anns && anns[0]) {
        const latest = anns.find((a) => a.pinned) || anns[0];
        if (LS.get('dismissed_ann', 0) !== latest.id || latest.pinned) {
          document.getElementById('ann-title').textContent = latest.title;
          document.getElementById('ann-msg').textContent = latest.message;
          document.getElementById('announcement-banner').classList.remove('hidden');
          document.getElementById('ann-close').onclick = () => {
            LS.set('dismissed_ann', latest.id);
            document.getElementById('announcement-banner').classList.add('hidden');
          };
        }
      }
    } catch {}
  }

  function renderCommunity() {
    const now = Date.now();
    const online = state.users.filter((u) => u.is_playing || (u.last_active_at && now - new Date(u.last_active_at).getTime() <= 300000)).length;
    document.getElementById('comm-stats-line').textContent = `${online} đang online (5p) · ${state.users.length} thành viên · Chung máy chủ Supabase Android`;

    const isAdmin = state.session && (state.session.role === 'admin' || state.session.email === ADMIN_EMAIL);
    document.getElementById('comm-tab-admin').textContent = isAdmin ? 'Quản trị Admin' : 'Thông báo';
    document.getElementById('btn-comm-login').textContent = state.session ? 'Đăng xuất' : 'Đăng nhập';
    const topAuthLabel = document.getElementById('auth-top-label');
    if (topAuthLabel) topAuthLabel.textContent = state.session ? (state.profile.name || state.session.username) : 'Đăng nhập';

    const banner = document.getElementById('comm-account-banner');
    if (state.session) {
      banner.classList.remove('hidden');
      banner.innerHTML = `
        <canvas id="comm-my-avatar" width="116" height="116" style="width:58px;height:58px"></canvas>
        <div style="flex:1;min-width:160px">
          <div style="font-weight:800;font-size:15px">${isAdmin ? 'Admin · ' : ''}${escapeHtml(state.profile.name || state.session.username)}</div>
          <div class="muted-note" style="margin:2px 0 0">Đang đồng bộ công khai với Cộng đồng Android &amp; Windows</div>
        </div>
        <button class="pill-btn accent" id="btn-comm-edit-prof">Sửa hồ sơ &amp; Khung VIP</button>
      `;
      window.bindFramedAvatar(document.getElementById('comm-my-avatar'), state.profile.photo || state.session.avatarUrl, state.profile.frame || state.session.avatarFrame, state.profile.name || state.session.username);
      document.getElementById('btn-comm-edit-prof').onclick = () => switchView('profile');
    } else {
      banner.classList.add('hidden');
    }

    const uPane = document.getElementById('comm-pane-users');
    uPane.innerHTML = '';
    state.users.forEach((u, idx) => {
      const card = document.createElement('div');
      card.className = 'user-card glass-surface';
      card.style.setProperty('--stagger', String(Math.min(idx, 16)));
      const tier = window.DAUXANH_FRAMES.find((f) => f.id === (u.avatar_frame || 'none')) || window.DAUXANH_FRAMES[0];
      const songText = u.current_song_title
        ? `${u.is_playing ? 'Đang phát: ' : 'Vừa nghe: '}${u.current_song_title} — ${u.current_song_artist || ''}`
        : 'Chưa phát bài nào';
      card.innerHTML = `
        <canvas width="120" height="120"></canvas>
        <div style="flex:1;min-width:0">
          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap">
            <strong style="font-size:14px">${escapeHtml(u.display_name || u.username)}</strong>
            ${u.role === 'admin' ? `<span class="inline-badge" style="background:var(--accent);color:var(--on-accent)">ADMIN</span>` : ''}
            ${tier.level >= 7 ? `<span class="inline-badge" style="background:${tier.accent};color:#000">${tier.badge}</span>` : ''}
          </div>
          <div style="font-size:12.5px;color:${u.is_playing ? 'var(--accent)' : 'var(--muted)'};white-space:nowrap;overflow:hidden;text-overflow:ellipsis;margin-top:2px">${escapeHtml(songText)}</div>
          <div class="muted-note" style="margin:2px 0 0">Tổng thời gian nghe: ${fmtHours(u.total_listen_ms)}</div>
        </div>
      `;
      window.bindFramedAvatar(card.querySelector('canvas'), u.avatar_url || u.current_song_cover, u.avatar_frame || 'none', u.display_name || u.username);
      if (u.current_song_id) {
        card.addEventListener('click', () => {
          playQueue([{ id: u.current_song_id, title: u.current_song_title, artist: u.current_song_artist || '', thumbnail: u.current_song_cover || '', duration_sec: 0, source: sourceMeta('', u.current_song_id).label === 'Zing MP3' ? 'zing' : sourceMeta('', u.current_song_id).label === 'SoundCloud' ? 'soundcloud' : 'youtube' }], 0);
        });
      }
      uPane.appendChild(card);
    });

    const tPane = document.getElementById('comm-pane-top');
    tPane.innerHTML = '';
    state.topSongs.forEach((s, idx) => {
      const tr = {
        id: s.song_id,
        title: s.title,
        artist: `${s.artist} · ${s.play_count} lượt · ${fmtHours(s.total_listen_ms)}`,
        thumbnail: s.cover || '',
        duration_sec: 0,
        source: s.song_id?.startsWith('zmp3:') ? 'zing' : s.song_id?.startsWith('sc:') ? 'soundcloud' : 'youtube',
      };
      tPane.appendChild(renderRow(tr, () => playQueue([tr], 0), idx));
    });

    const aPane = document.getElementById('comm-pane-announce');
    aPane.innerHTML = '';
    if (isAdmin) {
      const box = document.createElement('div');
      box.className = 'admin-box glass-surface';
      box.innerHTML = `
        <strong style="color:var(--accent);font-size:15px">Trung tâm Quản trị Admin — Gửi thông báo toàn app (Android · Windows · Web)</strong>
        <input id="adm-title" class="text-input" placeholder="Tiêu đề thông báo..." />
        <textarea id="adm-body" placeholder="Nội dung gửi tới tất cả người dùng..."></textarea>
        <div style="display:flex;gap:10px;align-items:center">
          <button class="pill-btn accent" id="btn-adm-send">Gửi thông báo ngay</button>
          <span id="adm-status" class="muted-note"></span>
        </div>
      `;
      box.querySelector('#btn-adm-send').onclick = async () => {
        const title = box.querySelector('#adm-title').value.trim();
        const message = box.querySelector('#adm-body').value.trim();
        if (!title || !message) { box.querySelector('#adm-status').textContent = 'Nhập đủ tiêu đề và nội dung.'; return; }
        const res = await fetch(`${SUPABASE_URL}/rest/v1/announcements`, {
          method: 'POST',
          headers: sbHeaders(state.session.accessToken),
          body: JSON.stringify({ title, message, created_by: state.session.username || 'Admin', pinned: true }),
        });
        if (res.ok) {
          box.querySelector('#adm-title').value = '';
          box.querySelector('#adm-body').value = '';
          toast('Đã gửi thông báo toàn hệ thống!');
          refreshCommunity();
        } else {
          box.querySelector('#adm-status').textContent = `Lỗi gửi (${res.status})`;
        }
      };
      aPane.appendChild(box);
    }
    state.announcements.forEach((ann) => {
      const c = document.createElement('div');
      c.className = 'admin-box glass-surface';
      c.innerHTML = `
        <div style="display:flex;justify-content:space-between;align-items:center">
          <strong style="color:var(--accent)">${ann.pinned ? '[Ghim] ' : ''}${escapeHtml(ann.title)}</strong>
          <span class="muted-note">${escapeHtml(ann.created_by || 'Admin')}</span>
        </div>
        <div style="font-size:13.5px;line-height:1.55">${escapeHtml(ann.message)}</div>
      `;
      aPane.appendChild(c);
    });
  }

  // ---- Profile & 10 Animated VIP Frames Picker ----
  function syncProfileUi() {
    const nameIn = document.getElementById('prof-name-input');
    const avaIn = document.getElementById('prof-avatar-input');
    if (nameIn) nameIn.value = state.profile.name || state.session?.displayName || '';
    if (avaIn) avaIn.value = state.profile.photo || state.session?.avatarUrl || '';
    const tier = window.DAUXANH_FRAMES.find((f) => f.id === (state.profile.frame || 'none')) || window.DAUXANH_FRAMES[0];
    const badge = document.getElementById('profile-active-badge');
    if (badge) {
      badge.textContent = `${tier.badge} · ${tier.title}`;
      badge.style.color = tier.accent;
      badge.style.background = tier.accent + '24';
    }
    window.bindFramedAvatar(
      document.getElementById('profile-hero-avatar'),
      state.profile.photo || state.session?.avatarUrl || '',
      tier.id,
      state.profile.name || state.session?.username || 'Đ'
    );

    const grid = document.getElementById('frame-picker-grid');
    if (!grid) return;
    grid.innerHTML = '';
    window.DAUXANH_FRAMES.forEach((f) => {
      const card = document.createElement('div');
      card.className = 'frame-item glass-surface' + (f.id === tier.id ? ' picked' : '');
      if (f.id === tier.id) card.style.borderColor = f.accent;
      card.innerHTML = `
        <canvas width="152" height="152"></canvas>
        <div class="frame-tier-tag" style="color:${f.accent}">${f.badge}</div>
        <div class="frame-tier-name">${f.title}</div>
      `;
      window.bindFramedAvatar(card.querySelector('canvas'), state.profile.photo || state.session?.avatarUrl || '', f.id, state.profile.name || 'Đ');
      card.addEventListener('click', () => {
        state.profile.frame = f.id;
        syncProfileUi();
      });
      grid.appendChild(card);
    });
  }

  async function saveProfileAndSync() {
    const name = document.getElementById('prof-name-input').value.trim();
    const photo = document.getElementById('prof-avatar-input').value.trim();
    state.profile = { name: name || state.profile.name, photo, frame: state.profile.frame || 'none' };
    LS.set('profile', state.profile);
    syncProfileUi();

    const st = document.getElementById('prof-save-status');
    if (state.session) {
      st.textContent = 'Đang đồng bộ lên Supabase...';
      const body = { display_name: state.profile.name || state.session.username, avatar_frame: state.profile.frame };
      if (photo.startsWith('http')) body.avatar_url = photo;
      const res = await fetch(`${SUPABASE_URL}/rest/v1/profiles?id=eq.${state.session.userId}`, {
        method: 'PATCH',
        headers: { ...sbHeaders(state.session.accessToken), Prefer: 'return=minimal' },
        body: JSON.stringify(body),
      });
      if (res.ok) {
        state.session.displayName = body.display_name;
        state.session.avatarFrame = body.avatar_frame;
        if (body.avatar_url) state.session.avatarUrl = body.avatar_url;
        LS.set('session', state.session);
        st.textContent = 'Đã lưu & đồng bộ Cloud (Android · Windows · Web đều thấy khung mới)!';
        refreshCommunity();
      } else {
        st.textContent = 'Đã lưu trên máy (đăng nhập lại để đồng bộ Cloud).';
      }
    } else {
      st.textContent = 'Đã lưu hồ sơ & khung động trên máy!';
    }
    toast('Đã áp dụng hồ sơ & khung động!');
  }

  // ---- Library & Import ----
  function renderLibrary() {
    document.getElementById('fav-count').textContent = String(state.favorites.length);
    document.getElementById('pl-count').textContent = String(state.playlists.length);

    const pGrid = document.getElementById('library-playlists');
    pGrid.innerHTML = '';
    state.playlists.forEach((pl) => {
      const div = document.createElement('div');
      div.className = 'playlist-card glass-surface';
      div.innerHTML = `
        <img src="${escapeHtml(pl.cover || pl.tracks?.[0]?.thumbnail || '')}" alt="" />
        <div style="min-width:0">
          <div style="font-weight:700;font-size:14px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${escapeHtml(pl.name)}</div>
          <div class="muted-note" style="margin:2px 0 0">${pl.tracks.length} bài · ${escapeHtml(pl.source || '')}</div>
        </div>
      `;
      div.addEventListener('click', () => playQueue(pl.tracks, 0));
      pGrid.appendChild(div);
    });

    const fList = document.getElementById('library-favorites');
    fList.innerHTML = '';
    state.favorites.forEach((t, idx) => {
      fList.appendChild(renderRow(t, () => playQueue(state.favorites, idx), idx));
    });
  }

  // ---- Navigation & Home ----
  function switchView(name) {
    document.querySelectorAll('.view').forEach((v) => v.classList.toggle('active', v.id === `view-${name}`));
    document.querySelectorAll('.nav-btn').forEach((b) => b.classList.toggle('active', b.dataset.view === name));
    if (name === 'community') refreshCommunity();
    if (name === 'profile') syncProfileUi();
    if (name === 'library') renderLibrary();
  }

  async function loadHome() {
    const hour = new Date().getHours();
    const greet = hour < 12 ? 'Chào buổi sáng' : hour < 18 ? 'Chào buổi chiều' : 'Chào buổi tối';
    document.getElementById('home-greeting').textContent = state.profile.name ? `${greet}, ${state.profile.name}` : greet;

    const cGrid = document.getElementById('home-chart-grid');
    const nGrid = document.getElementById('home-new-grid');
    renderSkeletonGrid(cGrid, 6);
    renderSkeletonGrid(nGrid, 6);
    try {
      const data = await apiHome();
      const chart = data.chart || [];
      const fresh = data.newReleases || [];
      cGrid.innerHTML = '';
      nGrid.innerHTML = '';
      chart.slice(0, 12).forEach((t, i) => cGrid.appendChild(renderCard(t, () => playQueue(chart, i), i)));
      fresh.slice(0, 12).forEach((t, i) => nGrid.appendChild(renderCard(t, () => playQueue(fresh, i), i)));
      document.getElementById('btn-play-all-chart').onclick = () => playQueue(chart, 0);
    } catch {
      cGrid.innerHTML = '<div class="muted-note">Không tải được bảng xếp hạng lúc này.</div>';
      nGrid.innerHTML = '';
    }
  }

  // ---- Boot & Event Wiring ----
  window.addEventListener('DOMContentLoaded', () => {
    if (IS_DESKTOP) document.body.classList.add('is-desktop');
    document.getElementById('engine-badge').textContent = IS_DESKTOP ? 'Rust Native .exe v2.7.1' : 'Web Live v2.7.1';

    // Frameless Desktop Titlebar + Edge Resize IPC
    if (IS_DESKTOP) {
      const dragEl = document.getElementById('titlebar-drag');
      dragEl?.addEventListener('mousedown', (e) => {
        if (e.button !== 0 || e.target.closest('button')) return;
        sendWinIpc('drag');
      });
      dragEl?.addEventListener('dblclick', (e) => {
        if (e.target.closest('button')) return;
        sendWinIpc('max');
      });
      document.getElementById('win-min')?.addEventListener('click', () => sendWinIpc('min'));
      document.getElementById('win-max')?.addEventListener('click', () => sendWinIpc('max'));
      document.getElementById('win-close')?.addEventListener('click', () => sendWinIpc('close'));
      document.querySelectorAll('.win-edge[data-resize]').forEach((edge) => {
        edge.addEventListener('mousedown', (e) => {
          if (e.button === 0) sendWinIpc('resize:' + edge.dataset.resize);
        });
      });
      document.getElementById('tb-quick-search')?.addEventListener('click', () => {
        switchView('search');
        setTimeout(() => document.getElementById('search-input')?.focus(), 60);
      });
    }

    initLiquidGlassCursor();
    applyAppearance();
    syncProfileUi();
    renderLibrary();
    loadHome();
    refreshCommunity();

    document.querySelectorAll('.nav-btn').forEach((btn) => {
      btn.addEventListener('click', () => switchView(btn.dataset.view));
    });

    document.getElementById('btn-theme-toggle')?.addEventListener('click', () => {
      state.theme = state.theme === 'auto' ? 'light' : state.theme === 'light' ? 'dark' : 'auto';
      LS.set('theme', state.theme);
      applyAppearance();
    });
    document.getElementById('btn-glass-toggle')?.addEventListener('click', () => {
      state.glass = state.glass === 'on' ? 'off' : 'on';
      LS.set('glass', state.glass);
      applyAppearance();
    });
    document.getElementById('btn-tiktok-toggle')?.addEventListener('click', () => {
      state.tiktokPunch = !state.tiktokPunch;
      LS.set('tiktokPunch', state.tiktokPunch);
      applyAppearance();
      toast(state.tiktokPunch ? 'Đã bật TikTok Punch Mastering' : 'Đã tắt TikTok Punch');
    });

    document.querySelectorAll('.mood-chip').forEach((c) => {
      c.addEventListener('click', () => {
        switchView('search');
        document.getElementById('search-input').value = c.dataset.q;
        document.getElementById('search-form').dispatchEvent(new Event('submit'));
      });
    });

    document.getElementById('btn-refresh-home')?.addEventListener('click', loadHome);
    document.getElementById('btn-sync-zingchart')?.addEventListener('click', async () => {
      toast('Đang đồng bộ #zingchart Realtime...');
      const data = await apiHome();
      if (data.chart && data.chart.length) {
        state.playlists = state.playlists.filter((p) => p.name !== '#zingchart Realtime');
        state.playlists.unshift({ name: '#zingchart Realtime', cover: data.chart[0].thumbnail, source: 'Zing MP3', tracks: data.chart });
        LS.set('playlists', state.playlists);
        renderLibrary();
        playQueue(data.chart, 0);
        toast(`Đã đồng bộ ${data.chart.length} bài #zingchart Realtime!`);
      }
    });

    // Search
    document.querySelectorAll('#search-source-tabs .src-chip').forEach((btn) => {
      btn.addEventListener('click', () => {
        document.querySelectorAll('#search-source-tabs .src-chip').forEach((b) => b.classList.remove('active'));
        btn.classList.add('active');
        state.searchSource = btn.dataset.src;
        const q = document.getElementById('search-input').value.trim();
        if (q) document.getElementById('search-form').dispatchEvent(new Event('submit'));
      });
    });

    document.getElementById('search-form')?.addEventListener('submit', async (e) => {
      e.preventDefault();
      const q = document.getElementById('search-input').value.trim();
      if (!q) return;
      if (q.includes('zingmp3.vn/') || q.includes('soundcloud.com/')) {
        document.getElementById('import-url-input').value = q;
        switchView('library');
        document.getElementById('btn-import-link').click();
        return;
      }
      const st = document.getElementById('search-status');
      const box = document.getElementById('search-results');
      st.textContent = 'Đang tìm trên đa nguồn...';
      box.innerHTML = '';
      const list = await apiSearch(q, state.searchSource);
      st.textContent = list.length ? `Tìm thấy ${list.length} bài hát` : 'Không tìm thấy kết quả nào.';
      list.forEach((t, idx) => box.appendChild(renderRow(t, () => playQueue(list, idx), idx)));
    });

    // Import playlist link
    document.getElementById('btn-import-link')?.addEventListener('click', async () => {
      const url = document.getElementById('import-url-input').value.trim();
      const st = document.getElementById('import-status');
      if (!url) return;
      if (!IS_DESKTOP) {
        st.textContent = 'Nhập trực tiếp từ link Zing MP3 / SoundCloud không giới hạn CORS hoạt động đầy đủ trên bản Windows .exe (Rust) & Android APK.';
        return;
      }
      st.textContent = 'Đang đọc danh sách nhạc bằng Rust engine...';
      try {
        const res = await fetchJsonSafe(`/api/import?url=${encodeURIComponent(url)}`);
        if (!res.ok) { st.textContent = res.error || 'Nhập thất bại'; return; }
        state.playlists.unshift(res.playlist);
        LS.set('playlists', state.playlists);
        renderLibrary();
        st.textContent = `Đã nhập "${res.playlist.name}" (${res.playlist.tracks.length} bài)!`;
        toast(`Đã nhập ${res.playlist.tracks.length} bài!`);
      } catch (err) {
        st.textContent = 'Lỗi nhập link: ' + err.message;
      }
    });

    // Profile Save & File Picker
    document.getElementById('prof-avatar-file')?.addEventListener('change', (e) => {
      const file = e.target.files?.[0];
      if (!file) return;
      const reader = new FileReader();
      reader.onload = () => {
        state.profile.photo = String(reader.result || '');
        document.getElementById('prof-avatar-input').value = state.profile.photo;
        syncProfileUi();
      };
      reader.readAsDataURL(file);
    });
    document.getElementById('btn-save-profile')?.addEventListener('click', saveProfileAndSync);

    // Community tabs & Auth modal
    document.querySelectorAll('#comm-tabs .src-chip').forEach((btn) => {
      btn.addEventListener('click', () => {
        document.querySelectorAll('#comm-tabs .src-chip').forEach((b) => b.classList.remove('active'));
        btn.classList.add('active');
        document.querySelectorAll('.comm-pane').forEach((p) => p.classList.remove('active'));
        document.getElementById(`comm-pane-${btn.dataset.ctab}`)?.classList.add('active');
      });
    });
    document.getElementById('btn-comm-refresh')?.addEventListener('click', refreshCommunity);

    const authModal = document.getElementById('auth-modal');
    let authSignup = false;
    function openAuth() {
      if (state.session) { switchView('profile'); return; }
      authModal.classList.remove('hidden');
    }
    document.getElementById('btn-open-auth-top')?.addEventListener('click', openAuth);
    document.getElementById('btn-comm-login')?.addEventListener('click', () => {
      if (state.session) { saveSession(null); toast('Đã đăng xuất'); }
      else authModal.classList.remove('hidden');
    });
    document.getElementById('auth-close')?.addEventListener('click', () => authModal.classList.add('hidden'));
    document.getElementById('auth-mode-login')?.addEventListener('click', () => {
      authSignup = false;
      document.getElementById('auth-mode-login').classList.add('active');
      document.getElementById('auth-mode-signup').classList.remove('active');
      document.getElementById('auth-display').classList.add('hidden');
    });
    document.getElementById('auth-mode-signup')?.addEventListener('click', () => {
      authSignup = true;
      document.getElementById('auth-mode-signup').classList.add('active');
      document.getElementById('auth-mode-login').classList.remove('active');
      document.getElementById('auth-display').classList.remove('hidden');
    });
    document.getElementById('btn-auth-submit')?.addEventListener('click', async () => {
      const u = document.getElementById('auth-user').value.trim();
      const d = document.getElementById('auth-display').value.trim();
      const p = document.getElementById('auth-pass').value;
      const msg = document.getElementById('auth-msg');
      if (!u || !p) { msg.textContent = 'Nhập đủ tài khoản và mật khẩu.'; return; }
      msg.textContent = 'Đang xác thực Supabase...';
      try {
        if (authSignup) await sbSignUp(u, d, p); else await sbSignIn(u, p);
        authModal.classList.add('hidden');
        toast('Đăng nhập thành công!');
      } catch (err) {
        msg.textContent = err.message || 'Lỗi xác thực';
      }
    });
    document.getElementById('btn-auth-google')?.addEventListener('click', () => {
      const redirect = encodeURIComponent(location.origin + location.pathname);
      location.href = `${SUPABASE_URL}/auth/v1/authorize?provider=google&redirect_to=${redirect}`;
    });

    if (location.hash.includes('access_token=')) {
      const hp = new URLSearchParams(location.hash.slice(1));
      const at = hp.get('access_token');
      const rt = hp.get('refresh_token') || '';
      if (at) {
        fetchJsonSafe(`${SUPABASE_URL}/auth/v1/user`, { headers: sbHeaders(at) }).then(async (u) => {
          const prof = await sbFetchProfile(u.id);
          saveSession({
            userId: u.id,
            email: u.email || '',
            username: prof?.username || (u.email || '').split('@')[0],
            displayName: prof?.display_name || u.user_metadata?.full_name || (u.email || '').split('@')[0],
            role: prof?.role || (u.email === ADMIN_EMAIL ? 'admin' : 'user'),
            avatarUrl: prof?.avatar_url || u.user_metadata?.avatar_url || '',
            avatarFrame: prof?.avatar_frame || 'none',
            accessToken: at,
            refreshToken: rt,
          });
          history.replaceState(null, '', location.pathname + location.search);
          toast('Đăng nhập Google thành công!');
        }).catch(() => {});
      }
    }

    // Sleep timer & settings
    document.querySelectorAll('[data-sleep]').forEach((b) => {
      b.addEventListener('click', () => {
        document.querySelectorAll('[data-sleep]').forEach((x) => x.classList.remove('active'));
        b.classList.add('active');
        const mins = Number(b.dataset.sleep);
        state.sleepEndMs = mins > 0 ? Date.now() + mins * 60000 : 0;
        document.getElementById('sleep-timer-status').textContent = mins > 0 ? `Tự giảm âm & tắt sau ${mins} phút` : 'Đang tắt';
        toast(mins > 0 ? `Hẹn giờ tắt sau ${mins} phút (Fade-out 10s)` : 'Đã tắt hẹn giờ');
      });
    });
    const chkCf = document.getElementById('chk-crossfade');
    if (chkCf) { chkCf.checked = state.crossfade; chkCf.addEventListener('change', (e) => { state.crossfade = e.target.checked; LS.set('crossfade', state.crossfade); }); }
    const chkTr = document.getElementById('chk-autotranslate');
    if (chkTr) { chkTr.checked = state.autoTranslate; chkTr.addEventListener('change', (e) => { state.autoTranslate = e.target.checked; LS.set('autoTranslate', state.autoTranslate); }); }

    // Custom Liquid Prism Seek & Volume Sliders
    const tooltip = document.getElementById('seek-tooltip');
    const seekCtrl = bindPrismSlider(document.getElementById('seek-slider'), {
      onInput: (frac, isDragging) => {
        state.seeking = isDragging;
        if (audio.duration) {
          const target = frac * audio.duration;
          document.getElementById('time-cur').textContent = fmtTime(target);
          if (!isDragging || Math.abs(audio.currentTime - target) > 0.35) {
            audio.currentTime = target;
          }
        }
      },
      onHover: (frac) => {
        if (tooltip && audio.duration) {
          tooltip.style.left = `${(frac * 100).toFixed(2)}%`;
          tooltip.textContent = fmtTime(frac * audio.duration);
        }
      },
    });

    const volCtrl = bindPrismSlider(document.getElementById('vol-slider'), {
      onInput: (frac) => {
        state.volume = frac;
        audio.volume = frac;
        LS.set('volume', frac);
      },
    });
    volCtrl?.setFraction(state.volume);

    // Interactive Mini-Player Scrub Bar
    document.getElementById('mini-scrub-bar')?.addEventListener('click', (e) => {
      if (!audio.duration) return;
      const r = e.currentTarget.getBoundingClientRect();
      const frac = Math.min(1, Math.max(0, (e.clientX - r.left) / r.width));
      audio.currentTime = frac * audio.duration;
    });

    // Player Controls
    const togglePlay = () => { if (audio.paused) audio.play().catch(() => {}); else audio.pause(); };
    document.getElementById('mini-play')?.addEventListener('click', togglePlay);
    document.getElementById('btn-play')?.addEventListener('click', togglePlay);
    document.getElementById('mini-next')?.addEventListener('click', nextTrack);
    document.getElementById('btn-next')?.addEventListener('click', nextTrack);
    document.getElementById('mini-prev')?.addEventListener('click', prevTrack);
    document.getElementById('btn-prev')?.addEventListener('click', prevTrack);
    document.getElementById('mini-like')?.addEventListener('click', toggleFavorite);
    document.getElementById('player-like')?.addEventListener('click', toggleFavorite);
    document.getElementById('btn-shuffle')?.addEventListener('click', (e) => {
      state.shuffle = !state.shuffle;
      e.currentTarget.classList.toggle('is-on', state.shuffle);
      toast(state.shuffle ? 'Đã bật Trộn bài' : 'Tắt Trộn bài');
    });
    document.getElementById('btn-repeat')?.addEventListener('click', (e) => {
      state.repeat = !state.repeat;
      e.currentTarget.classList.toggle('is-on', state.repeat);
      toast(state.repeat ? 'Đã bật Lặp danh sách' : 'Tắt Lặp');
    });

    const overlay = document.getElementById('player-overlay');
    const openFull = () => {
      overlay.classList.remove('is-closed');
      overlay.setAttribute('aria-hidden', 'false');
    };
    const closeFull = () => {
      overlay.classList.add('is-closed');
      overlay.setAttribute('aria-hidden', 'true');
    };
    document.getElementById('mini-expand-trigger')?.addEventListener('click', openFull);
    document.getElementById('mini-open-full')?.addEventListener('click', openFull);
    document.getElementById('player-close')?.addEventListener('click', closeFull);

    document.getElementById('tab-lyrics')?.addEventListener('click', () => {
      document.getElementById('tab-lyrics').classList.add('active');
      document.getElementById('tab-queue').classList.remove('active');
      document.getElementById('lyrics-pane').classList.remove('hidden');
      document.getElementById('queue-pane').classList.add('hidden');
    });
    document.getElementById('tab-queue')?.addEventListener('click', () => {
      document.getElementById('tab-queue').classList.add('active');
      document.getElementById('tab-lyrics').classList.remove('active');
      document.getElementById('queue-pane').classList.remove('hidden');
      document.getElementById('lyrics-pane').classList.add('hidden');
    });

    document.getElementById('btn-start-radio')?.addEventListener('click', async () => {
      const cur = state.queue[state.index];
      if (!cur) return;
      toast('Đang tạo đài phát gợi ý cùng gu...');
      const more = await apiRelated(cur);
      if (more.length) {
        state.queue = [cur, ...more.filter((x) => x.id !== cur.id)];
        state.index = 0;
        renderQueuePane();
        toast(`Đã nối ${more.length} bài gợi ý!`);
      }
    });

    // Global Desktop Keyboard Shortcuts
    window.addEventListener('keydown', (e) => {
      const tag = (e.target && e.target.tagName) || '';
      const typing = tag === 'INPUT' || tag === 'TEXTAREA';
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        closeFull();
        switchView('search');
        setTimeout(() => document.getElementById('search-input')?.focus(), 50);
        return;
      }
      if (e.key === 'Escape') {
        document.getElementById('story-modal')?.classList.add('hidden');
        document.getElementById('auth-modal')?.classList.add('hidden');
        closeFull();
        return;
      }
      if (typing) return;
      if (e.code === 'Space') {
        e.preventDefault();
        togglePlay();
      } else if (e.key === 'ArrowRight' && audio.duration) {
        audio.currentTime = Math.min(audio.duration, audio.currentTime + 5);
      } else if (e.key === 'ArrowLeft' && audio.duration) {
        audio.currentTime = Math.max(0, audio.currentTime - 5);
      } else if (e.key === 'ArrowUp') {
        e.preventDefault();
        state.volume = Math.min(1, state.volume + 0.08);
        audio.volume = state.volume;
        volCtrl?.setFraction(state.volume);
        LS.set('volume', state.volume);
      } else if (e.key === 'ArrowDown') {
        e.preventDefault();
        state.volume = Math.max(0, state.volume - 0.08);
        audio.volume = state.volume;
        volCtrl?.setFraction(state.volume);
        LS.set('volume', state.volume);
      } else if (e.key.toLowerCase() === 'l' && state.queue.length) {
        if (overlay.classList.contains('is-closed')) openFull(); else closeFull();
      }
    });

    audio.addEventListener('play', () => setPlayPauseIcons(true));
    audio.addEventListener('pause', () => setPlayPauseIcons(false));
    audio.addEventListener('ended', nextTrack);
    audio.addEventListener('timeupdate', () => {
      const dur = audio.duration || 0;
      const cur = audio.currentTime || 0;
      const frac = dur > 0 ? cur / dur : 0;
      document.getElementById('mini-progress-fill').style.width = `${(frac * 100).toFixed(2)}%`;
      if (!state.seeking && seekCtrl && !seekCtrl.isDragging()) {
        seekCtrl.setFraction(frac);
      }
      document.getElementById('time-cur').textContent = fmtTime(cur);
      document.getElementById('time-dur').textContent = fmtTime(dur);
      syncLyricHighlight();

      if (state.sleepEndMs > 0) {
        const rem = state.sleepEndMs - Date.now();
        if (rem <= 0) {
          audio.pause();
          audio.volume = state.volume;
          state.sleepEndMs = 0;
          document.getElementById('sleep-timer-status').textContent = 'Đã tự tắt theo hẹn giờ';
        } else if (rem <= 10000) {
          audio.volume = Math.max(0.02, state.volume * (rem / 10000));
        }
      }
    });

    setInterval(() => {
      const cur = state.queue[state.index];
      if (!cur || audio.paused) return;
      const now = Date.now();
      const delta = state.lastTickMs ? now - state.lastTickMs : 0;
      state.lastTickMs = now;
      if (delta >= 2000) recordListeningTick(cur, true, delta, false);
    }, 30000);
  });
})();
