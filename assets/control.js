/* ECOBOT protocol 2. No Internet dependencies; also used by the OTA page. */
(function (root) {
  'use strict';
  function parse(text) {
    var parts = text.split(';'), out = {state: parts[0]};
    parts.slice(1).forEach(function (p) { var i = p.indexOf('='); if (i > 0) out[p.slice(0, i)] = p.slice(i + 1); });
    return out;
  }
  function RobotControl(onState) {
    var random = new Uint32Array(1);
    if (root.crypto && root.crypto.getRandomValues) root.crypto.getRandomValues(random);
    this.cid = (random[0] || Math.floor(Math.random() * 0xfffffffe) + 1).toString(16);
    this.sid = ''; this.seq = 0; this.epoch = 0;
    this.busy = false; this.claiming = false; this.pending = null; this.stopping = false;
    this.onState = onState || function () {};
  }
  RobotControl.prototype.url = function (path) {
    return path + (path.indexOf('?') < 0 ? '?' : '&') + 'cid=' + this.cid + '&sid=' + this.sid;
  };
  RobotControl.prototype.request = function (path, done) {
    var xhr = new XMLHttpRequest(), start = Date.now();
    xhr.open('GET', this.url(path)); xhr.timeout = 1000;
    xhr.onload = function () { done(xhr.status, xhr.responseText, Date.now() - start); };
    xhr.onerror = xhr.ontimeout = function () { done(0, 'OFFLINE', Date.now() - start); };
    xhr.send();
  };
  RobotControl.prototype.claim = function (done) {
    var self = this, epoch = this.epoch;
    if (this.claiming || this.busy) return;
    this.claiming = true;
    this.request('/lock', function (status, text, rtt) {
      if (epoch !== self.epoch) return;
      self.claiming = false;
      var ack = parse(text);
      if (status === 200 && ack.protocol === '2' && /^[0-9a-f]{8}$/i.test(ack.sid)) {
        self.sid = ack.sid; self.seq = Number(ack.seq) || 0;
        self.onState('READY', rtt); if (done) done();
      } else { self.sid = ''; self.onState(status === 423 ? 'LOCKED' : 'OFFLINE', rtt); }
    });
  };
  RobotControl.prototype.move = function (x, y) {
    if (!this.sid) return;
    x = Math.max(-100, Math.min(100, Math.round(x)));
    y = Math.max(-100, Math.min(100, Math.round(y)));
    var stop = x === 0 && y === 0;
    if (stop) { this.pending = [0, 0]; this.stopping = true; }
    else if (!this.stopping) this.pending = [x, y];
    this.drain();
  };
  RobotControl.prototype.drain = function () {
    if (this.busy || this.claiming || !this.pending || !this.sid) return;
    var self = this, point = this.pending, epoch = this.epoch;
    this.pending = null; this.busy = true;
    this.seq = this.seq % 65535 + 1;
    var seq = this.seq, stop = point[0] === 0 && point[1] === 0;
    this.request('/jsData.html?x=' + point[0] + '&y=' + point[1] + '&seq=' + seq, function (status, text, rtt) {
      if (epoch !== self.epoch) return;
      self.busy = false;
      var ack = parse(text);
      if (status !== 200 || Number(ack.seq) !== seq || ack.state !== (stop ? 'STOP' : 'ACK') || rtt > 900) {
        self.halt(); self.onState(status === 423 ? ack.state : 'OFFLINE', rtt); return;
      }
      if (stop) self.stopping = false;
      self.onState(ack.state, rtt);
      self.drain();
    });
  };
  RobotControl.prototype.halt = function () {
    var owned = !!this.sid;
    this.epoch++; this.pending = null; this.busy = false; this.claiming = false; this.stopping = false;
    this.sid = '';
    if (owned) {
      // /S invalidates the firmware session, including commands already in transit.
      this.request('/S', function () {});
    }
  };
  RobotControl.parse = parse;
  root.RobotControl = RobotControl;
  if (typeof module !== 'undefined') module.exports = RobotControl;
})(typeof window !== 'undefined' ? window : globalThis);
