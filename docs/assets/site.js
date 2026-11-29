// Torann site: hero waves + scroll reveal. No tracking, no external requests.
(function () {
  document.documentElement.classList.add("js");
  var reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  // ---- scroll reveal
  var items = document.querySelectorAll(".reveal");
  if (reduce || !("IntersectionObserver" in window)) {
    items.forEach(function (el) { el.classList.add("in"); });
  } else {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (e) {
        if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); }
      });
    }, { rootMargin: "0px 0px -10% 0px" });
    items.forEach(function (el) { io.observe(el); });
  }

  // ---- hero waves (same lens-shaped waves as the app icon)
  var canvas = document.getElementById("waves");
  if (!canvas) return;
  var ctx = canvas.getContext("2d");
  var waves = [
    { c: "51,208,183", cycles: 1.0, speed: 0.05, amp: 1.0, phase: 0.0 },
    { c: "176,178,179", cycles: 1.5, speed: -0.07, amp: 0.7, phase: 1.3 },
    { c: "252,143,0", cycles: 1.0, speed: 0.04, amp: -0.95, phase: 2.1 },
    { c: "227,234,237", cycles: 1.6, speed: 0.08, amp: 0.55, phase: 0.6 }
  ];
  var w = 0, h = 0, dpr = 1, t = 0, last = 0, running = false, visible = true;

  function resize() {
    dpr = Math.min(window.devicePixelRatio || 1, 2);
    var r = canvas.getBoundingClientRect();
    w = r.width; h = r.height;
    canvas.width = Math.round(w * dpr); canvas.height = Math.round(h * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    draw();
  }

  function draw() {
    ctx.clearRect(0, 0, w, h);
    // narrow screens stack text above the phones: keep the waves behind the phones
    var narrow = w < 900;
    var cy = narrow ? h * 0.8 : h * 0.55, amp = narrow ? Math.min(h * 0.1, 90) : Math.min(h * 0.22, 150);
    // soft glow
    var g = ctx.createRadialGradient(w * 0.7, cy, 0, w * 0.7, cy, Math.max(w, h) * 0.45);
    g.addColorStop(0, "rgba(59,130,196,0.22)"); g.addColorStop(1, "rgba(59,130,196,0)");
    ctx.fillStyle = g; ctx.fillRect(0, 0, w, h);
    ctx.lineWidth = 3; ctx.lineCap = "round";
    waves.forEach(function (wv) {
      ctx.beginPath();
      for (var i = 0; i <= 140; i++) {
        var x = i / 140;
        var env = Math.sin(Math.PI * x);
        var y = cy + wv.amp * amp * env * Math.sin(2 * Math.PI * wv.cycles * x + wv.phase + t * wv.speed * 2 * Math.PI);
        if (i === 0) ctx.moveTo(x * w, y); else ctx.lineTo(x * w, y);
      }
      ctx.strokeStyle = "rgba(" + wv.c + ",0.42)";
      ctx.stroke();
    });
  }

  function frame(now) {
    if (!running) return;
    if (last) t += Math.min((now - last) / 1000, 0.05);
    last = now;
    draw();
    requestAnimationFrame(frame);
  }
  function start() { if (reduce || running || !visible || document.hidden) return; running = true; last = 0; requestAnimationFrame(frame); }
  function stop() { running = false; }

  window.addEventListener("resize", resize);
  document.addEventListener("visibilitychange", function () { document.hidden ? stop() : start(); });
  if ("IntersectionObserver" in window) {
    new IntersectionObserver(function (e) { visible = e[0].isIntersecting; visible ? start() : stop(); }).observe(canvas);
  }
  resize();
  start();
})();
