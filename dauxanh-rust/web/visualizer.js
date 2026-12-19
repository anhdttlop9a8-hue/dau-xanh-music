// Live 24-Band WebAudio FFT Visualizer + Bezier Glow Ribbon + TikTok Punch Mastering DSP
(function () {
  const BANDS = 24;
  let audioCtx = null;
  let sourceNode = null;
  let analyser = null;
  let bassFilter = null;
  let presenceFilter = null;
  let airFilter = null;
  let compressor = null;
  let tiktokEnabled = true;

  const bars = new Float32Array(BANDS).fill(0.08);
  const peaks = new Float32Array(BANDS).fill(0.08);
  let freqData = null;

  function ensureGraph(audioEl) {
    if (audioCtx) {
      if (audioCtx.state === 'suspended') audioCtx.resume().catch(() => {});
      return;
    }
    try {
      const AC = window.AudioContext || window.webkitAudioContext;
      audioCtx = new AC();
      sourceNode = audioCtx.createMediaElementSource(audioEl);

      // TikTok Punch 3-band mastering + punchy glue compressor
      bassFilter = audioCtx.createBiquadFilter();
      bassFilter.type = 'lowshelf';
      bassFilter.frequency.value = 95;

      presenceFilter = audioCtx.createBiquadFilter();
      presenceFilter.type = 'peaking';
      presenceFilter.frequency.value = 3200;
      presenceFilter.Q.value = 1.1;

      airFilter = audioCtx.createBiquadFilter();
      airFilter.type = 'highshelf';
      airFilter.frequency.value = 10500;

      compressor = audioCtx.createDynamicsCompressor();
      compressor.threshold.value = -16;
      compressor.knee.value = 18;
      compressor.ratio.value = 3.5;
      compressor.attack.value = 0.008;
      compressor.release.value = 0.16;

      analyser = audioCtx.createAnalyser();
      analyser.fftSize = 512;
      analyser.smoothingTimeConstant = 0.72;
      freqData = new Uint8Array(analyser.frequencyBinCount);

      sourceNode.connect(bassFilter);
      bassFilter.connect(presenceFilter);
      presenceFilter.connect(airFilter);
      airFilter.connect(compressor);
      compressor.connect(analyser);
      analyser.connect(audioCtx.destination);
      applyTikTokPunch(tiktokEnabled);
    } catch (e) {
      console.warn('WebAudio init skipped:', e);
    }
  }

  function applyTikTokPunch(on) {
    tiktokEnabled = !!on;
    if (!bassFilter) return;
    bassFilter.gain.value = on ? 4.2 : 0;
    presenceFilter.gain.value = on ? 2.6 : 0;
    airFilter.gain.value = on ? 2.2 : 0;
    compressor.ratio.value = on ? 3.5 : 1.0;
  }

  function drawWave(canvas, tSec, isPlaying, accent) {
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    const w = canvas.width, h = canvas.height, midY = h * 0.5;
    ctx.clearRect(0, 0, w, h);

    // Layer 1: Bezier silk ribbon
    ctx.beginPath();
    for (let i = 0; i < BANDS; i++) {
      const x = (i / (BANDS - 1)) * w;
      const y = midY + Math.sin(tSec * 4.5 + i * 0.6) * bars[i] * h * 0.34;
      if (i === 0) ctx.moveTo(x, y);
      else {
        const px = ((i - 1) / (BANDS - 1)) * w;
        const py = midY + Math.sin(tSec * 4.5 + (i - 1) * 0.6) * bars[i - 1] * h * 0.34;
        const cx = (px + x) * 0.5;
        ctx.bezierCurveTo(cx, py, cx, y, x, y);
      }
    }
    const rGrad = ctx.createLinearGradient(0, 0, w, 0);
    rGrad.addColorStop(0, 'transparent');
    rGrad.addColorStop(0.25, accent + '66');
    rGrad.addColorStop(0.5, 'rgba(255,255,255,0.6)');
    rGrad.addColorStop(0.75, accent + '66');
    rGrad.addColorStop(1, 'transparent');
    ctx.strokeStyle = rGrad;
    ctx.lineWidth = Math.max(2, h * 0.07);
    ctx.lineCap = 'round';
    ctx.stroke();

    // Layer 2: 24 symmetric bars + peak caps
    const gap = Math.max(2, w * 0.012);
    const barW = Math.max(2, (w - gap * (BANDS - 1)) / BANDS);
    const bGrad = ctx.createLinearGradient(0, 0, 0, h);
    bGrad.addColorStop(0, '#ffffff');
    bGrad.addColorStop(0.5, accent);
    bGrad.addColorStop(1, '#ffffffcc');

    for (let i = 0; i < BANDS; i++) {
      const energy = bars[i];
      const bh = Math.max(3, h * 0.84 * energy);
      const x = i * (barW + gap);
      const y = midY - bh * 0.5;
      ctx.globalAlpha = 0.4 + 0.6 * energy;
      ctx.fillStyle = bGrad;
      ctx.beginPath();
      if (ctx.roundRect) ctx.roundRect(x, y, barW, bh, barW * 0.5);
      else ctx.rect(x, y, barW, bh);
      ctx.fill();

      if (isPlaying && peaks[i] > 0.25) {
        const py = Math.max(2, midY - (h * 0.88 * peaks[i]) * 0.5 - 2);
        ctx.globalAlpha = 0.85;
        ctx.fillStyle = '#ffffff';
        ctx.beginPath();
        ctx.arc(x + barW * 0.5, py, Math.max(1.5, barW * 0.34), 0, Math.PI * 2);
        ctx.fill();
      }
    }
    ctx.globalAlpha = 1;
  }

  let lastTs = 0;
  function loop(ts) {
    const dt = lastTs ? Math.min(0.05, (ts - lastTs) / 1000) : 0.016;
    lastTs = ts;
    const tSec = ts / 1000;
    const audioEl = document.getElementById('audio-el');
    const isPlaying = !!(audioEl && !audioEl.paused && !audioEl.ended);
    let hasLiveFft = false;

    if (isPlaying && analyser && freqData) {
      analyser.getByteFrequencyData(freqData);
      for (let i = 0; i < 32; i++) {
        if (freqData[i] > 2) { hasLiveFft = true; break; }
      }
    }

    for (let i = 0; i < BANDS; i++) {
      let target = 0.07;
      if (isPlaying) {
        if (hasLiveFft) {
          const bin = Math.min(freqData.length - 1, Math.floor(Math.pow(i / (BANDS - 1), 1.45) * (freqData.length * 0.62)) + 1);
          const norm = freqData[bin] / 255;
          const bell = 0.8 + 0.25 * Math.sin((Math.PI * (i + 0.5)) / BANDS);
          target = Math.min(1, 0.10 + Math.pow(norm, 0.85) * 0.9 * bell);
        } else {
          const u = i / (BANDS - 1);
          const bell = 0.35 + 0.65 * Math.sin(u * Math.PI);
          const beat = Math.pow(0.5 + 0.5 * Math.sin(tSec * 7.8), 2.2);
          const wA = Math.abs(Math.sin(tSec * 5.2 + i * 0.52));
          const wB = Math.abs(Math.sin(tSec * 9.4 - i * 0.37));
          target = Math.min(0.95, 0.14 + bell * (0.42 * wA + 0.32 * wB + 0.26 * beat));
        }
      }
      const rate = target > bars[i] ? 22 : 9;
      bars[i] += (target - bars[i]) * (1 - Math.exp(-rate * dt));
      peaks[i] = bars[i] >= peaks[i] ? bars[i] : Math.max(bars[i], peaks[i] - dt * 0.65);
    }

    const accent = window.DAUXANH_ACCENT || '#1db954';
    drawWave(document.getElementById('live-wave-canvas'), tSec, isPlaying, accent);
    drawWave(document.getElementById('mini-wave-canvas'), tSec, isPlaying, accent);
    requestAnimationFrame(loop);
  }
  requestAnimationFrame(loop);

  window.DauXanhAudioDsp = {
    attach: ensureGraph,
    setTikTokPunch: applyTikTokPunch,
    getAudioContext: () => audioCtx,
    getAnalyser: () => analyser,
  };
})();
