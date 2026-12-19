// Live 24-Band WebAudio FFT Visualizer + Bezier Silk Ribbon + Beat-Reactive Bass Energy + TikTok Punch DSP
(function () {
  const BANDS = 24;
  let audioCtx = null;
  let sourceNode = null;
  let gainNode = null;
  let analyser = null;
  let bassFilter = null;
  let presenceFilter = null;
  let airFilter = null;
  let compressor = null;
  let tiktokEnabled = true;

  const bars = new Float32Array(BANDS).fill(0.08);
  const peaks = new Float32Array(BANDS).fill(0.08);
  let freqData = null;
  let smoothBass = 0;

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

      gainNode = audioCtx.createGain();
      gainNode.gain.value = 1.0;

      analyser = audioCtx.createAnalyser();
      analyser.fftSize = 512;
      analyser.smoothingTimeConstant = 0.72;
      freqData = new Uint8Array(analyser.frequencyBinCount);

      sourceNode.connect(bassFilter);
      bassFilter.connect(presenceFilter);
      presenceFilter.connect(airFilter);
      airFilter.connect(compressor);
      compressor.connect(gainNode);
      gainNode.connect(analyser);
      analyser.connect(audioCtx.destination);
      applyTikTokPunch(tiktokEnabled);
    } catch (e) {
      console.warn('WebAudio init skipped:', e);
    }
  }

  function applyTikTokPunch(on) {
    tiktokEnabled = !!on;
    if (!bassFilter) return;
    const now = audioCtx ? audioCtx.currentTime : 0;
    bassFilter.gain.setTargetAtTime(on ? 4.4 : 0, now, 0.05);
    presenceFilter.gain.setTargetAtTime(on ? 2.7 : 0, now, 0.05);
    airFilter.gain.setTargetAtTime(on ? 2.3 : 0, now, 0.05);
    compressor.ratio.setTargetAtTime(on ? 3.5 : 1.0, now, 0.05);
  }

  function fadeIn(durationSec = 1.4) {
    if (!audioCtx || !gainNode) return;
    const now = audioCtx.currentTime;
    gainNode.gain.cancelScheduledValues(now);
    gainNode.gain.setValueAtTime(0.06, now);
    gainNode.gain.exponentialRampToValueAtTime(1.0, now + Math.max(0.15, durationSec));
  }

  function drawWave(canvas, tSec, isPlaying, accent) {
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    const w = canvas.width, h = canvas.height, midY = h * 0.5;
    ctx.clearRect(0, 0, w, h);

    // Layer 1: Dual silk Bezier ribbons
    for (let layer = 0; layer < 2; layer++) {
      ctx.beginPath();
      const mult = layer === 0 ? 0.36 : -0.24;
      const spd = layer === 0 ? 4.6 : 3.2;
      for (let i = 0; i < BANDS; i++) {
        const x = (i / (BANDS - 1)) * w;
        const y = midY + Math.sin(tSec * spd + i * 0.58 + layer * 1.4) * bars[i] * h * mult;
        if (i === 0) ctx.moveTo(x, y);
        else {
          const px = ((i - 1) / (BANDS - 1)) * w;
          const py = midY + Math.sin(tSec * spd + (i - 1) * 0.58 + layer * 1.4) * bars[i - 1] * h * mult;
          const cx = (px + x) * 0.5;
          ctx.bezierCurveTo(cx, py, cx, y, x, y);
        }
      }
      const rGrad = ctx.createLinearGradient(0, 0, w, 0);
      rGrad.addColorStop(0, 'transparent');
      rGrad.addColorStop(0.22, layer === 0 ? accent + '70' : 'rgba(125,249,255,0.45)');
      rGrad.addColorStop(0.5, 'rgba(255,255,255,0.68)');
      rGrad.addColorStop(0.78, layer === 0 ? accent + '70' : 'rgba(232,121,249,0.40)');
      rGrad.addColorStop(1, 'transparent');
      ctx.strokeStyle = rGrad;
      ctx.lineWidth = Math.max(1.8, h * (layer === 0 ? 0.068 : 0.045));
      ctx.lineCap = 'round';
      ctx.stroke();
    }

    // Layer 2: 24 symmetric pill bars + glowing floating peak dots
    const gap = Math.max(2, w * 0.013);
    const barW = Math.max(2, (w - gap * (BANDS - 1)) / BANDS);
    const bGrad = ctx.createLinearGradient(0, 0, 0, h);
    bGrad.addColorStop(0, '#ffffff');
    bGrad.addColorStop(0.45, accent);
    bGrad.addColorStop(0.75, '#7df9ff');
    bGrad.addColorStop(1, '#ffffffcc');

    for (let i = 0; i < BANDS; i++) {
      const energy = bars[i];
      const bh = Math.max(3, h * 0.84 * energy);
      const x = i * (barW + gap);
      const y = midY - bh * 0.5;
      ctx.globalAlpha = 0.42 + 0.58 * energy;
      ctx.fillStyle = bGrad;
      ctx.beginPath();
      if (ctx.roundRect) ctx.roundRect(x, y, barW, bh, barW * 0.5);
      else ctx.rect(x, y, barW, bh);
      ctx.fill();

      if (isPlaying && peaks[i] > 0.24) {
        const py = Math.max(2, midY - (h * 0.88 * peaks[i]) * 0.5 - 2);
        ctx.globalAlpha = 0.88;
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

    let bassSum = 0;
    for (let i = 0; i < BANDS; i++) {
      let target = 0.06;
      if (isPlaying) {
        if (hasLiveFft) {
          const bin = Math.min(freqData.length - 1, Math.floor(Math.pow(i / (BANDS - 1), 1.45) * (freqData.length * 0.62)) + 1);
          const norm = freqData[bin] / 255;
          const bell = 0.82 + 0.24 * Math.sin((Math.PI * (i + 0.5)) / BANDS);
          target = Math.min(1, 0.10 + Math.pow(norm, 0.82) * 0.9 * bell);
        } else {
          const u = i / (BANDS - 1);
          const bell = 0.35 + 0.65 * Math.sin(u * Math.PI);
          const beat = Math.pow(0.5 + 0.5 * Math.sin(tSec * 7.8), 2.2);
          const wA = Math.abs(Math.sin(tSec * 5.2 + i * 0.52));
          const wB = Math.abs(Math.sin(tSec * 9.4 - i * 0.37));
          target = Math.min(0.95, 0.14 + bell * (0.42 * wA + 0.32 * wB + 0.26 * beat));
        }
      }
      const rate = target > bars[i] ? 24 : 9.5;
      bars[i] += (target - bars[i]) * (1 - Math.exp(-rate * dt));
      peaks[i] = bars[i] >= peaks[i] ? bars[i] : Math.max(bars[i], peaks[i] - dt * 0.65);
      if (i < 6) bassSum += bars[i];
    }

    const bassTarget = isPlaying ? Math.min(1, Math.max(0, (bassSum / 6 - 0.16) * 1.45)) : 0;
    smoothBass += (bassTarget - smoothBass) * (1 - Math.exp(-14 * dt));
    window.DAUXANH_BASS = smoothBass;
    const overlay = document.getElementById('player-overlay');
    if (overlay && !overlay.classList.contains('is-closed')) {
      overlay.style.setProperty('--bass-energy', smoothBass.toFixed(3));
    }

    const accent = window.DAUXANH_ACCENT || '#1ed760';
    drawWave(document.getElementById('live-wave-canvas'), tSec, isPlaying, accent);
    drawWave(document.getElementById('mini-wave-canvas'), tSec, isPlaying, accent);
    requestAnimationFrame(loop);
  }
  requestAnimationFrame(loop);

  window.DauXanhAudioDsp = {
    attach: ensureGraph,
    setTikTokPunch: applyTikTokPunch,
    fadeIn,
    getAudioContext: () => audioCtx,
    getAnalyser: () => analyser,
  };
})();
