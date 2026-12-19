// Exact 1:1 port of Android AvatarFrames.kt (NONE + 10 animated frames: Basic -> VIP Supreme)
window.DAUXANH_FRAMES = [
  { id: 'none', title: 'Mặc định', badge: 'CƠ BẢN', level: 0, accent: '#94A3B8', cycleMs: 4000 },
  { id: 'emerald_pulse', title: 'Lục Bảo Nhịp Thở', badge: 'CẤP 1', level: 1, accent: '#10B981', cycleMs: 3800 },
  { id: 'mint_orbit', title: 'Quỹ Đạo Bạc Hà', badge: 'CẤP 2', level: 2, accent: '#2DD4BF', cycleMs: 3400 },
  { id: 'cyber_neon', title: 'Neon Tương Lai', badge: 'HIẾM · 3', level: 3, accent: '#00F0FF', cycleMs: 2600 },
  { id: 'solar_flare', title: 'Thái Dương Rực Cháy', badge: 'HIẾM · 4', level: 4, accent: '#FF8A00', cycleMs: 3000 },
  { id: 'aurora_prism', title: 'Cực Quang 7 Sắc', badge: 'SỬ THI · 5', level: 5, accent: '#7CF7D4', cycleMs: 3200 },
  { id: 'sakura_bloom', title: 'Anh Đào Bay', badge: 'SỬ THI · 6', level: 6, accent: '#FF7EB6', cycleMs: 4400 },
  { id: 'plasma_vortex', title: 'Xoáy Plasma Điện', badge: 'HUYỀN THOẠI · 7', level: 7, accent: '#A855F7', cycleMs: 2200 },
  { id: 'celestial_gold', title: 'Hoàng Kim Thần Thoại', badge: 'HUYỀN THOẠI · 8', level: 8, accent: '#FACC15', cycleMs: 3600 },
  { id: 'void_dragon', title: 'Hắc Long Tinh Vân', badge: 'THẦN THOẠI · 9', level: 9, accent: '#FF3366', cycleMs: 2800 },
  { id: 'vip_supreme', title: 'Vương Miện VIP Tối Thượng', badge: 'VIP · 10', level: 10, accent: '#FFD700', cycleMs: 3000 },
];

(function () {
  const imgCache = new Map();
  const activeCanvases = new Map(); // canvas -> { photo, frameId, fallback }

  function getImage(src) {
    if (!src) return null;
    if (imgCache.has(src)) return imgCache.get(src);
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.src = src;
    imgCache.set(src, img);
    return img;
  }

  function findTier(id) {
    return window.DAUXANH_FRAMES.find((f) => f.id === (id || 'none').toLowerCase()) || window.DAUXANH_FRAMES[0];
  }

  function drawStar(ctx, cx, cy, outer, inner, color) {
    ctx.beginPath();
    for (let i = 0; i < 8; i++) {
      const r = i % 2 === 0 ? outer : inner;
      const a = (i * Math.PI) / 4 - Math.PI / 2;
      const x = cx + Math.cos(a) * r;
      const y = cy + Math.sin(a) * r;
      if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    }
    ctx.closePath();
    ctx.fillStyle = color;
    ctx.fill();
  }

  function sweepRing(ctx, cx, cy, r, width, angleRad, stops) {
    ctx.save();
    ctx.translate(cx, cy);
    ctx.rotate(angleRad);
    let grad;
    if (typeof ctx.createConicGradient === 'function') {
      grad = ctx.createConicGradient(0, 0, 0);
      stops.forEach((c, idx) => grad.addColorStop(idx / (stops.length - 1), c));
    } else {
      grad = ctx.createLinearGradient(-r, -r, r, r);
      stops.forEach((c, idx) => grad.addColorStop(idx / (stops.length - 1), c));
    }
    ctx.beginPath();
    ctx.arc(0, 0, r, 0, Math.PI * 2);
    ctx.strokeStyle = grad;
    ctx.lineWidth = width;
    ctx.stroke();
    ctx.restore();
  }

  function renderOne(canvas, cfg, nowMs) {
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    const w = canvas.width;
    const h = canvas.height;
    const cx = w * 0.5;
    const cy = h * 0.5;
    const r = Math.min(w, h) * 0.5;
    const tier = findTier(cfg.frameId);
    const phase = ((nowMs % tier.cycleMs) / tier.cycleMs) * Math.PI * 2;
    const pulse = 0.5 + 0.5 * Math.sin(phase * 2);

    ctx.clearRect(0, 0, w, h);

    // Back Aura
    if (tier.level > 0) {
      const aura = ctx.createRadialGradient(cx, cy, r * 0.52, cx, cy, r);
      aura.addColorStop(0, tier.accent + (tier.level >= 9 ? '88' : '55'));
      aura.addColorStop(1, 'transparent');
      ctx.fillStyle = aura;
      ctx.beginPath();
      ctx.arc(cx, cy, r, 0, Math.PI * 2);
      ctx.fill();
    }

    // Inner circular avatar
    const insetFrac = tier.level === 0 ? 0.04 : tier.level >= 9 ? 0.14 : tier.level >= 5 ? 0.115 : 0.095;
    const innerR = r * (1 - insetFrac * 1.45);
    ctx.save();
    ctx.beginPath();
    ctx.arc(cx, cy, innerR, 0, Math.PI * 2);
    ctx.closePath();
    ctx.clip();

    ctx.fillStyle = '#1b2620';
    ctx.fillRect(cx - innerR, cy - innerR, innerR * 2, innerR * 2);

    const img = getImage(cfg.photo);
    if (img && img.complete && img.naturalWidth > 0) {
      const s = Math.max((innerR * 2) / img.naturalWidth, (innerR * 2) / img.naturalHeight);
      const dw = img.naturalWidth * s;
      const dh = img.naturalHeight * s;
      ctx.drawImage(img, cx - dw * 0.5, cy - dh * 0.5, dw, dh);
    } else {
      ctx.fillStyle = '#34D399';
      ctx.font = `800 ${Math.round(innerR * 0.85)}px Inter, sans-serif`;
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText((cfg.fallback || 'Đ').slice(0, 1).toUpperCase(), cx, cy + 1);
    }
    ctx.restore();

    if (tier.level === 0) return;

    const sw = Math.max(3, r * 0.105);
    const ringR = r - sw * 0.9;

    switch (tier.id) {
      case 'emerald_pulse':
        sweepRing(ctx, cx, cy, ringR, sw * (0.85 + 0.22 * pulse), phase, ['#059669', '#34D399', '#A7F3D0', '#059669']);
        break;
      case 'mint_orbit':
        sweepRing(ctx, cx, cy, ringR, sw * 0.9, phase, ['#0D9488', '#5EEAD4', '#99F6E4', '#14B8A6', '#0D9488']);
        for (let k = 0; k < 2; k++) {
          const a = phase + k * Math.PI;
          const px = cx + Math.cos(a) * ringR;
          const py = cy + Math.sin(a) * ringR;
          ctx.fillStyle = 'rgba(204,251,241,0.6)'; ctx.beginPath(); ctx.arc(px, py, sw * 1.1, 0, Math.PI * 2); ctx.fill();
          ctx.fillStyle = '#fff'; ctx.beginPath(); ctx.arc(px, py, sw * 0.5, 0, Math.PI * 2); ctx.fill();
        }
        break;
      case 'cyber_neon':
        sweepRing(ctx, cx, cy, ringR, sw, phase, ['#00F0FF', '#3B82F6', '#FF00C8', '#00F0FF']);
        ctx.save(); ctx.translate(cx, cy); ctx.rotate(-phase * 1.5);
        ctx.lineCap = 'round'; ctx.lineWidth = sw * 0.45;
        ctx.strokeStyle = '#ffffff'; ctx.beginPath(); ctx.arc(0, 0, ringR, 0, 0.95); ctx.stroke();
        ctx.strokeStyle = '#00F0FF'; ctx.beginPath(); ctx.arc(0, 0, ringR, Math.PI, Math.PI + 0.95); ctx.stroke();
        ctx.restore();
        break;
      case 'solar_flare':
        sweepRing(ctx, cx, cy, ringR, sw * 1.05, phase, ['#FF3B30', '#FF9500', '#FFEA00', '#FF5E00', '#FF3B30']);
        for (let k = 0; k < 5; k++) {
          const a = phase * 1.2 + (k * Math.PI * 2) / 5;
          const er = ringR + sw * 0.35 * Math.sin(phase * 3 + k);
          const px = cx + Math.cos(a) * er, py = cy + Math.sin(a) * er;
          ctx.fillStyle = 'rgba(255,214,10,0.85)'; ctx.beginPath(); ctx.arc(px, py, sw * 0.55, 0, Math.PI * 2); ctx.fill();
          ctx.fillStyle = '#fff'; ctx.beginPath(); ctx.arc(px, py, sw * 0.25, 0, Math.PI * 2); ctx.fill();
        }
        break;
      case 'aurora_prism':
        sweepRing(ctx, cx, cy, ringR, sw * 1.1, phase, ['#7DF9FF', '#6EF0B4', '#FDFD96', '#FF87C2', '#A78BFA', '#7DF9FF']);
        sweepRing(ctx, cx, cy, ringR - sw * 0.45, sw * 0.35, -phase * 0.75, ['#ffffffcc', 'transparent', '#ffffff99', 'transparent']);
        break;
      case 'sakura_bloom':
        sweepRing(ctx, cx, cy, ringR, sw, phase, ['#FF9EC7', '#FFE4F0', '#F472B6', '#FFC1DC', '#FF9EC7']);
        for (let k = 0; k < 4; k++) {
          const a = phase + (k * Math.PI) / 2;
          drawStar(ctx, cx + Math.cos(a) * ringR, cy + Math.sin(a) * ringR, sw * 1.35, sw * 0.5, '#FFD6EA');
        }
        break;
      case 'plasma_vortex':
        sweepRing(ctx, cx, cy, ringR, sw * 1.15, phase * 1.2, ['#7C3AED', '#38BDF8', '#E879F9', '#2563EB', '#7C3AED']);
        ctx.save(); ctx.translate(cx, cy); ctx.rotate(-phase * 2); ctx.lineCap = 'round'; ctx.lineWidth = sw * 0.52;
        for (let i = 0; i < 3; i++) {
          ctx.strokeStyle = i % 2 === 0 ? '#7DF9FF' : '#F0ABFC';
          ctx.beginPath(); ctx.arc(0, 0, ringR, (i * Math.PI * 2) / 3, (i * Math.PI * 2) / 3 + 0.8); ctx.stroke();
        }
        ctx.restore();
        break;
      case 'celestial_gold':
        sweepRing(ctx, cx, cy, ringR, sw * 1.2, phase, ['#B45309', '#FDE047', '#FFFFFF', '#F59E0B', '#FEF08A', '#B45309']);
        for (let k = 0; k < 4; k++) {
          const a = phase + (k * Math.PI) / 2;
          drawStar(ctx, cx + Math.cos(a) * ringR, cy + Math.sin(a) * ringR, sw * (1.45 + 0.3 * pulse), sw * 0.42, '#FFF59D');
        }
        break;
      case 'void_dragon':
        sweepRing(ctx, cx, cy, ringR, sw * 1.25, phase, ['#4C1D95', '#FF2E63', '#FFD700', '#9333EA', '#FF2E63', '#4C1D95']);
        sweepRing(ctx, cx, cy, ringR - sw * 0.6, sw * 0.42, -phase * 1.6, ['#FFD700', 'transparent', '#FF3366', 'transparent', '#FFD700']);
        for (let k = 0; k < 6; k++) {
          const a = phase * 1.3 + (k * Math.PI * 2) / 6;
          const px = cx + Math.cos(a) * ringR, py = cy + Math.sin(a) * ringR;
          ctx.fillStyle = k % 2 === 0 ? 'rgba(255,215,0,0.7)' : 'rgba(255,51,102,0.7)';
          ctx.beginPath(); ctx.arc(px, py, sw * 0.9, 0, Math.PI * 2); ctx.fill();
          drawStar(ctx, px, py, sw * 1.15, sw * 0.34, '#FFFFFF');
        }
        break;
      case 'vip_supreme':
        sweepRing(ctx, cx, cy, ringR, sw * 1.35, phase, ['#FFD700', '#FFFFFF', '#7DF9FF', '#E879F9', '#FF6B9D', '#FFE57F', '#FFD700']);
        sweepRing(ctx, cx, cy, ringR - sw * 0.7, sw * 0.45, -phase * 1.5, ['#FFF59D', 'transparent', '#7DF9FF', 'transparent', '#FFF59D']);
        for (let k = 0; k < 8; k++) {
          const a = phase + (k * Math.PI * 2) / 8;
          const sc = 0.85 + 0.45 * Math.sin(phase * 3 + k * 1.2);
          drawStar(ctx, cx + Math.cos(a) * ringR, cy + Math.sin(a) * ringR, sw * 1.25 * sc, sw * 0.35 * sc, k % 2 === 0 ? '#FFF59D' : '#E0F2FE');
        }
        // Royal golden crown at 12 o'clock
        const cw = r * 0.56, ch = r * 0.28, cby = Math.max(ch + 2, cy - ringR + sw * 0.45);
        ctx.beginPath();
        ctx.moveTo(cx - cw * 0.44, cby);
        ctx.lineTo(cx - cw * 0.52, cby - ch * 0.78);
        ctx.lineTo(cx - cw * 0.2, cby - ch * 0.34);
        ctx.lineTo(cx, cby - ch);
        ctx.lineTo(cx + cw * 0.2, cby - ch * 0.34);
        ctx.lineTo(cx + cw * 0.52, cby - ch * 0.78);
        ctx.lineTo(cx + cw * 0.44, cby);
        ctx.closePath();
        const cg = ctx.createLinearGradient(0, cby - ch, 0, cby);
        cg.addColorStop(0, '#FFFDE7'); cg.addColorStop(0.5, '#FFD700'); cg.addColorStop(1, '#D97706');
        ctx.fillStyle = cg; ctx.fill();
        ctx.strokeStyle = 'rgba(255,255,255,0.75)'; ctx.lineWidth = Math.max(1.2, sw * 0.2); ctx.stroke();
        ctx.fillStyle = '#7DF9FF'; ctx.beginPath(); ctx.arc(cx, cby - ch * 0.36, Math.max(2, ch * 0.16), 0, Math.PI * 2); ctx.fill();
        break;
    }
  }

  function tick(now) {
    activeCanvases.forEach((cfg, canvas) => {
      if (!document.body.contains(canvas)) {
        activeCanvases.delete(canvas);
        return;
      }
      renderOne(canvas, cfg, now);
    });
    requestAnimationFrame(tick);
  }
  requestAnimationFrame(tick);

  window.bindFramedAvatar = function (canvas, photo, frameId, fallback) {
    if (!canvas) return;
    activeCanvases.set(canvas, { photo: photo || '', frameId: frameId || 'none', fallback: fallback || 'Đ' });
    renderOne(canvas, activeCanvases.get(canvas), performance.now());
  };
})();
