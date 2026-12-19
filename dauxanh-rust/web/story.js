// Lyric Story Studio: 9:16 1080p Canvas Renderer + 4 Card Presets + 6 Running Lyric Effects (up to 60s) + PNG & Video Export
(function () {
  let open = false;
  let preset = 'liquid';
  let effect = 'karaoke';
  let startSec = 0;
  let durationSec = 20;
  let previewStartTs = 0;
  let coverImg = null;
  let coverUrl = '';

  function getTrackAndLyrics() {
    return window.DauXanhState ? window.DauXanhState.getStoryContext() : { track: null, lyrics: [] };
  }

  function ensureCover(url) {
    if (!url || url === coverUrl) return;
    coverUrl = url;
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.src = (window.DauXanhState && window.DauXanhState.proxyAssetUrl)
      ? window.DauXanhState.proxyAssetUrl(url)
      : url;
    coverImg = img;
  }

  function wrapText(ctx, text, maxW) {
    const words = (text || '').split(/\s+/);
    const lines = [];
    let cur = '';
    for (const w of words) {
      const next = cur ? cur + ' ' + w : w;
      if (ctx.measureText(next).width > maxW && cur) {
        lines.push(cur);
        cur = w;
      } else cur = next;
    }
    if (cur) lines.push(cur);
    return lines;
  }

  function drawStoryFrame(ctx, W, H, elapsedMs) {
    const { track, lyrics } = getTrackAndLyrics();
    const title = track ? track.title : 'Đậu xanh Music';
    const artist = track ? track.artist : 'Rust Edition v2.7.1';
    if (track && track.thumbnail) ensureCover(track.thumbnail);

    const nowMs = startSec * 1000 + (elapsedMs % Math.max(1000, durationSec * 1000));
    const tSec = elapsedMs / 1000;

    // 1. Animated liquid backdrop
    const bgGrad = ctx.createLinearGradient(0, 0, W, H);
    bgGrad.addColorStop(0, '#091410');
    bgGrad.addColorStop(0.5, '#11291f');
    bgGrad.addColorStop(1, '#080e14');
    ctx.fillStyle = bgGrad;
    ctx.fillRect(0, 0, W, H);

    if (coverImg && coverImg.complete && coverImg.naturalWidth > 0) {
      ctx.save();
      ctx.filter = 'blur(42px) saturate(165%) brightness(0.55)';
      const scale = Math.max(W / coverImg.naturalWidth, H / coverImg.naturalHeight) * 1.18;
      const dw = coverImg.naturalWidth * scale;
      const dh = coverImg.naturalHeight * scale;
      ctx.drawImage(coverImg, (W - dw) * 0.5 + Math.sin(tSec * 0.5) * 16, (H - dh) * 0.5 + Math.cos(tSec * 0.4) * 14, dw, dh);
      ctx.restore();
    }

    // Floating prism aura clouds
    const orb1 = ctx.createRadialGradient(W * (0.25 + 0.12 * Math.sin(tSec * 0.7)), H * 0.25, 10, W * 0.25, H * 0.25, W * 0.65);
    orb1.addColorStop(0, 'rgba(29,185,84,0.32)');
    orb1.addColorStop(1, 'transparent');
    ctx.fillStyle = orb1; ctx.fillRect(0, 0, W, H);

    const orb2 = ctx.createRadialGradient(W * (0.78 + 0.1 * Math.cos(tSec * 0.6)), H * 0.75, 10, W * 0.78, H * 0.75, W * 0.65);
    orb2.addColorStop(0, 'rgba(125,249,255,0.22)');
    orb2.addColorStop(1, 'transparent');
    ctx.fillStyle = orb2; ctx.fillRect(0, 0, W, H);

    // 2. Story Card Container
    const cardW = W * 0.84;
    const cardH = H * 0.62;
    const cardX = (W - cardW) * 0.5;
    const cardY = (H - cardH) * 0.5;
    const isLightCard = preset === 'polaroid';
    const ink = isLightCard ? '#0e1411' : '#ffffff';
    const muted = isLightCard ? 'rgba(14,20,17,0.62)' : 'rgba(255,255,255,0.65)';

    ctx.save();
    ctx.beginPath();
    ctx.roundRect(cardX, cardY, cardW, cardH, preset === 'polaroid' ? 14 : 34);
    ctx.fillStyle = isLightCard
      ? '#fafbf9'
      : preset === 'vinyl'
      ? 'rgba(14,17,20,0.88)'
      : 'rgba(16,24,20,0.66)';
    ctx.fill();

    // Card Border (Liquid Prism / Editorial / Vinyl)
    if (preset === 'liquid') {
      const rim = ctx.createLinearGradient(cardX, cardY, cardX + cardW, cardY + cardH);
      rim.addColorStop(0, 'rgba(255,255,255,0.85)');
      rim.addColorStop(0.3, 'rgba(125,249,255,0.75)');
      rim.addColorStop(0.65, 'rgba(232,121,249,0.72)');
      rim.addColorStop(1, 'rgba(255,229,127,0.82)');
      ctx.strokeStyle = rim;
      ctx.lineWidth = 3;
      ctx.stroke();
    } else if (preset === 'editorial') {
      ctx.strokeStyle = 'rgba(255,255,255,0.34)';
      ctx.lineWidth = 2.5;
      ctx.stroke();
    } else if (preset === 'vinyl') {
      ctx.strokeStyle = 'rgba(255,255,255,0.18)';
      ctx.lineWidth = 2;
      ctx.stroke();
    }
    ctx.restore();

    // 3. Header (Cover + Title + Artist + Mini live bars)
    const pad = cardW * 0.075;
    const hx = cardX + pad;
    const hy = cardY + pad;
    const covSize = cardW * 0.17;

    if (preset === 'vinyl') {
      ctx.save();
      ctx.translate(hx + covSize * 0.5, hy + covSize * 0.5);
      ctx.rotate((nowMs % 12000) / 12000 * Math.PI * 2);
      ctx.beginPath(); ctx.arc(0, 0, covSize * 0.54, 0, Math.PI * 2); ctx.fillStyle = '#0c0e10'; ctx.fill();
      ctx.beginPath(); ctx.arc(0, 0, covSize * 0.44, 0, Math.PI * 2); ctx.clip();
      if (coverImg && coverImg.complete && coverImg.naturalWidth > 0) {
        ctx.drawImage(coverImg, -covSize * 0.44, -covSize * 0.44, covSize * 0.88, covSize * 0.88);
      }
      ctx.restore();
    } else {
      ctx.save();
      ctx.beginPath(); ctx.roundRect(hx, hy, covSize, covSize, preset === 'polaroid' ? 8 : 16); ctx.clip();
      ctx.fillStyle = 'rgba(29,185,84,0.25)';
      ctx.fillRect(hx, hy, covSize, covSize);
      if (coverImg && coverImg.complete && coverImg.naturalWidth > 0) {
        ctx.drawImage(coverImg, hx, hy, covSize, covSize);
      }
      ctx.restore();
    }

    ctx.fillStyle = ink;
    ctx.font = `800 ${Math.round(W * 0.04)}px Inter, sans-serif`;
    ctx.textBaseline = 'top';
    ctx.fillText(title.slice(0, 26), hx + covSize + 14, hy + 4);
    ctx.fillStyle = muted;
    ctx.font = `600 ${Math.round(W * 0.031)}px Inter, sans-serif`;
    ctx.fillText(artist.slice(0, 32), hx + covSize + 14, hy + W * 0.056);

    // Mini animated 5-bar waveform
    for (let i = 0; i < 5; i++) {
      const bw = 4, gap = 4;
      const bh = 8 + 18 * Math.abs(Math.sin(tSec * 6.2 + i * 0.9));
      ctx.fillStyle = isLightCard ? '#15803d' : '#1db954';
      ctx.beginPath();
      ctx.roundRect(cardX + cardW - pad - (5 - i) * (bw + gap), hy + covSize * 0.5 - bh * 0.5, bw, bh, 2);
      ctx.fill();
    }

    // 4. Dynamic Multi-Line Running Lyrics (sliding 4-line window across full chosen duration!)
    const windowEndMs = (startSec + durationSec) * 1000;
    const windowLines = (lyrics || []).filter((l) => l.time_ms >= startSec * 1000 - 2500 && l.time_ms <= windowEndMs);
    const activeLines = windowLines.length > 0 ? windowLines : (lyrics && lyrics.length ? lyrics.slice(0, 6) : [
      { time_ms: startSec * 1000, text: title, vi: artist },
      { time_ms: startSec * 1000 + 3500, text: 'Đang phát trên Đậu xanh Music', vi: 'Rust Edition v2.7.0' },
    ]);

    let activeIdx = 0;
    for (let i = 0; i < activeLines.length; i++) {
      if (activeLines[i].time_ms <= nowMs) activeIdx = i; else break;
    }
    const maxVis = 4;
    const sliceStart = activeLines.length > maxVis ? Math.max(0, Math.min(activeIdx - 1, activeLines.length - maxVis)) : 0;
    const visible = activeLines.slice(sliceStart, sliceStart + maxVis);

    let ly = hy + covSize + 36;
    const maxTextW = cardW - pad * 2;
    const fontPx = Math.round(W * 0.048);

    visible.forEach((line, idx) => {
      const gIdx = sliceStart + idx;
      const isAct = gIdx === activeIdx;
      const isPast = gIdx < activeIdx;
      const nextMs = activeLines[gIdx + 1] ? activeLines[gIdx + 1].time_ms : line.time_ms + 3500;
      const prog = Math.max(0, Math.min(1, (nowMs - line.time_ms) / Math.max(500, nextMs - line.time_ms)));

      ctx.save();
      let drawText = line.text || '';
      let scale = 1;
      let dx = 0, dy = 0;
      let alpha = isAct ? 1 : isPast ? 0.45 : 0.32;

      if (effect === 'apple') {
        const enter = Math.min(1, prog * 4.5);
        scale = isAct ? 1 + 0.06 * enter : 0.96;
        dy = isAct ? -4 * enter : 0;
      } else if (effect === 'beat') {
        const bounce = isAct ? Math.exp(-7 * prog) * Math.sin(18 * prog) : 0;
        scale = isAct ? 1.05 + 0.12 * bounce : 0.94;
      } else if (effect === 'neon') {
        const pulse = 0.65 + 0.35 * Math.abs(Math.sin(tSec * 4.5 + gIdx));
        scale = isAct ? 1.03 + 0.025 * pulse : 0.96;
        if (isAct) {
          ctx.shadowColor = '#1db954';
          ctx.shadowBlur = 24 * pulse;
        }
      } else if (effect === 'typewriter') {
        if (isAct) {
          const chars = Math.max(1, Math.min(drawText.length, Math.floor(drawText.length * Math.min(1, prog * 1.15))));
          const cursor = Math.floor(nowMs / 280) % 2 === 0 && chars < drawText.length ? '▌' : '';
          drawText = drawText.slice(0, chars) + cursor;
        } else if (!isPast) {
          alpha = 0.18;
        }
      } else if (effect === 'wave') {
        dy = Math.sin(tSec * 3.2 + gIdx * 1.15) * (isAct ? 6 : 2);
        dx = isAct ? (1 - Math.min(1, prog * 4)) * 16 : 0;
        if (isAct) { ctx.shadowColor = 'rgba(255,229,127,0.5)'; ctx.shadowBlur = 16; }
      } else if (effect === 'karaoke' && isAct) {
        ctx.shadowColor = 'rgba(29,185,84,0.45)';
        ctx.shadowBlur = 14;
      }

      ctx.globalAlpha = alpha;
      ctx.font = `800 ${Math.round(fontPx * scale)}px Inter, sans-serif`;
      const wrapped = wrapText(ctx, drawText, maxTextW);
      wrapped.forEach((wl) => {
        if (effect === 'karaoke' && isAct) {
          ctx.fillStyle = muted;
          ctx.fillText(wl, hx + dx, ly + dy);
          const litW = ctx.measureText(wl).width * prog;
          ctx.save();
          ctx.beginPath(); ctx.rect(hx + dx, ly + dy - 4, litW, fontPx * 1.5); ctx.clip();
          ctx.fillStyle = ink;
          ctx.fillText(wl, hx + dx, ly + dy);
          ctx.restore();
        } else {
          ctx.fillStyle = isAct ? ink : muted;
          ctx.fillText(wl, hx + dx, ly + dy);
        }
        ly += fontPx * 1.32;
      });

      if (line.vi) {
        ctx.globalAlpha = isAct ? 0.9 : 0.4;
        ctx.fillStyle = isLightCard ? '#15803d' : '#7df9ff';
        ctx.font = `600 ${Math.round(fontPx * 0.62)}px Inter, sans-serif`;
        ctx.fillText(line.vi.slice(0, 44), hx + dx, ly - 4);
        ly += fontPx * 0.85;
      }
      ly += 10;
      ctx.restore();
    });

    // 5. Footer progress + Đậu xanh watermark
    const fy = cardY + cardH - pad - 18;
    const clipProg = Math.max(0, Math.min(1, (elapsedMs % Math.max(1000, durationSec * 1000)) / Math.max(1000, durationSec * 1000)));
    ctx.fillStyle = isLightCard ? 'rgba(0,0,0,0.12)' : 'rgba(255,255,255,0.18)';
    ctx.beginPath(); ctx.roundRect(hx, fy - 14, maxTextW, 5, 3); ctx.fill();
    ctx.fillStyle = isLightCard ? '#15803d' : '#1db954';
    ctx.beginPath(); ctx.roundRect(hx, fy - 14, maxTextW * clipProg, 5, 3); ctx.fill();

    ctx.fillStyle = muted;
    ctx.font = `800 ${Math.round(W * 0.03)}px Inter, sans-serif`;
    ctx.fillText('● Đậu xanh Music', hx, fy);
    if (preset === 'editorial') {
      ctx.textAlign = 'right';
      ctx.fillText('LYRIC EDITION', cardX + cardW - pad, fy);
      ctx.textAlign = 'left';
    }
  }

  function loop(ts) {
    if (open) {
      const canvas = document.getElementById('story-canvas');
      if (canvas) {
        const ctx = canvas.getContext('2d');
        drawStoryFrame(ctx, canvas.width, canvas.height, ts - previewStartTs);
      }
    }
    requestAnimationFrame(loop);
  }
  requestAnimationFrame(loop);

  function fmt(sec) {
    const m = Math.floor(sec / 60), s = Math.floor(sec % 60);
    return `${m}:${String(s).padStart(2, '0')}`;
  }

  function downloadBlob(blob, filename) {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = filename;
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 4000);
  }

  window.addEventListener('DOMContentLoaded', () => {
    const modal = document.getElementById('story-modal');
    const startSlider = document.getElementById('story-start-slider');
    const durSlider = document.getElementById('story-dur-slider');
    const statusEl = document.getElementById('story-status');

    function openStory() {
      const { track } = getTrackAndLyrics();
      const audioEl = document.getElementById('audio-el');
      const total = Math.max(30, Math.floor((audioEl && audioEl.duration) || (track && track.duration_sec) || 180));
      startSlider.max = String(Math.max(10, total - 10));
      startSec = Math.floor((audioEl && audioEl.currentTime) || 0);
      startSlider.value = String(startSec);
      document.getElementById('story-start-label').textContent = fmt(startSec);
      previewStartTs = performance.now();
      statusEl.textContent = '';
      open = true;
      modal.classList.remove('hidden');
    }

    document.getElementById('btn-open-story')?.addEventListener('click', openStory);
    document.getElementById('mini-story')?.addEventListener('click', openStory);
    document.getElementById('story-close')?.addEventListener('click', () => { open = false; modal.classList.add('hidden'); });

    document.querySelectorAll('#story-card-presets .mini-chip').forEach((btn) => {
      btn.addEventListener('click', () => {
        document.querySelectorAll('#story-card-presets .mini-chip').forEach((b) => b.classList.remove('active'));
        btn.classList.add('active');
        preset = btn.dataset.preset;
      });
    });

    document.querySelectorAll('#story-lyric-effects .mini-chip').forEach((btn) => {
      btn.addEventListener('click', () => {
        document.querySelectorAll('#story-lyric-effects .mini-chip').forEach((b) => b.classList.remove('active'));
        btn.classList.add('active');
        effect = btn.dataset.effect;
        previewStartTs = performance.now();
      });
    });

    startSlider?.addEventListener('input', () => {
      startSec = Number(startSlider.value);
      document.getElementById('story-start-label').textContent = fmt(startSec);
      previewStartTs = performance.now();
    });

    durSlider?.addEventListener('input', () => {
      durationSec = Number(durSlider.value);
      document.getElementById('story-dur-label').textContent = `${durationSec} giây`;
      previewStartTs = performance.now();
    });

    document.getElementById('btn-story-png')?.addEventListener('click', () => {
      const off = document.createElement('canvas');
      off.width = 1080; off.height = 1920;
      drawStoryFrame(off.getContext('2d'), 1080, 1920, performance.now() - previewStartTs);
      off.toBlob((blob) => {
        if (blob) {
          downloadBlob(blob, `dauxanh-story-${Date.now()}.png`);
          statusEl.textContent = 'Đã xuất ảnh PNG 1080×1920 thành công!';
        }
      }, 'image/png');
    });

    document.getElementById('btn-story-video')?.addEventListener('click', async () => {
      if (typeof MediaRecorder === 'undefined') {
        statusEl.textContent = 'Trình duyệt không hỗ trợ ghi video; hãy dùng nút Tải ảnh PNG HD.';
        return;
      }
      const canvas = document.getElementById('story-canvas');
      const stream = canvas.captureStream(30);
      const mime = MediaRecorder.isTypeSupported('video/webm;codecs=vp9') ? 'video/webm;codecs=vp9' : 'video/webm';
      const chunks = [];
      const rec = new MediaRecorder(stream, { mimeType: mime, videoBitsPerSecond: 6_000_000 });
      rec.ondataavailable = (e) => { if (e.data && e.data.size) chunks.push(e.data); };
      rec.onstop = () => {
        const blob = new Blob(chunks, { type: 'video/webm' });
        downloadBlob(blob, `dauxanh-lyric-story-${durationSec}s-${Date.now()}.webm`);
        statusEl.textContent = `Đã xuất Video Story ${durationSec}s thành công!`;
      };
      previewStartTs = performance.now();
      rec.start();
      statusEl.textContent = `Đang ghi video lyric chạy (${durationSec} giây)...`;
      setTimeout(() => { if (rec.state !== 'inactive') rec.stop(); }, durationSec * 1000);
    });
  });
})();
