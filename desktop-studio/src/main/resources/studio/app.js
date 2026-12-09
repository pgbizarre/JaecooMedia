let currentCarIp = localStorage.getItem('jaecoo_studio_ip') || '';
let svcApps = [];
let svcKnown = new Set();
let svcSelected = new Set();
let svcUploading = false;
let svcUploadXhr = null;
let svcPollTimer = null;

if (currentCarIp) {
  document.getElementById('carIpInput').value = currentCarIp;
}

function showToast(msg) {
  const el = document.getElementById('toast');
  el.textContent = msg;
  el.style.display = 'block';
  clearTimeout(window.__toastTimer);
  window.__toastTimer = setTimeout(() => { el.style.display = 'none'; }, 3200);
}

function toggleTheme() {
  document.body.classList.toggle('light');
  localStorage.setItem('jaecoo_studio_theme', document.body.classList.contains('light') ? 'light' : 'dark');
}

if (localStorage.getItem('jaecoo_studio_theme') === 'light') {
  document.body.classList.add('light');
}

function switchPane(name, btn) {
  document.querySelectorAll('.pane').forEach(p => p.classList.remove('active'));
  document.getElementById('pane-' + name).classList.add('active');
  document.querySelectorAll('.nav-item').forEach(n => n.classList.remove('active'));
  if (btn) btn.classList.add('active');
  if (name === 'service') loadServiceStatus();
  if (name === 'media') refreshMediaState();
}

function getCarIp() {
  const ip = document.getElementById('carIpInput').value.trim();
  if (ip) {
    currentCarIp = ip;
    localStorage.setItem('jaecoo_studio_ip', ip);
  }
  return ip;
}

function setPipelineStep(step, done, label) {
  const card = document.getElementById('pipe-' + step);
  const st = document.getElementById('pipe-' + step + '-state');
  if (card) card.classList.toggle('done', !!done);
  if (st && label) st.textContent = label;
}

async function loadStudioInfo() {
  try {
    const res = await fetch('/api/studio/info');
    const info = await res.json();
    document.getElementById('hostEnvText').textContent = `${info.os} • Wireless Studio`;
    document.getElementById('adbPathText').textContent = info.adbAvailable
      ? `✓ Ready: ${info.adbPath}`
      : '⚠ ไม่พบ adb (วาง adb/adb.exe ใน ~/.jaecoo-studio หรือ platform-tools)';
    if (info.studioUrl) {
      document.getElementById('studioUrlCopy').textContent = info.studioUrl;
    }
    const bundledLabel = document.getElementById('bundledMediaLabel');
    if (info.bundledMediaName && bundledLabel) {
      bundledLabel.textContent = info.bundledMediaName;
    }
  } catch (_) {}
}

async function refreshLogs(clear = false) {
  try {
    const res = await fetch('/api/studio/logs' + (clear ? '?clear=1' : ''));
    const data = await res.json();
    if (data && data.logs) {
      const box = document.getElementById('consoleBox');
      const atBottom = box.scrollHeight - box.scrollTop - box.clientHeight < 40;
      box.textContent = data.logs.join('\n') || 'Waiting for commands...';
      if (atBottom) box.scrollTop = box.scrollHeight;
    }
  } catch (_) {}
}

async function scanDevices() {
  showToast('กำลังสแกนหารถในวง Wi-Fi / Hotspot...');
  setPipelineStep(1, false, 'กำลังสแกน...');
  try {
    const res = await fetch('/api/studio/scan');
    const data = await res.json();
    const bar = document.getElementById('discoveredDevicesBar');
    const devs = data.devices || [];
    if (devs.length === 0) {
      bar.style.display = 'none';
      showToast('ไม่พบอุปกรณ์เปิดพอร์ต 5555/8088 — ลองกรอก IP ของจอรถโดยตรง');
      setPipelineStep(1, false, 'ไม่พบอัตโนมัติ');
      return;
    }
    bar.style.display = 'flex';
    bar.innerHTML = devs.map(d => {
      const tags = [d.adbOpen ? 'ADB' : null, d.httpOpen ? 'JaecooMedia' : null].filter(Boolean).join('+');
      return `<button class="device-chip" onclick="pickScannedDevice('${d.ip}')">🚘 ${d.ip} (${tags})</button>`;
    }).join('');
    pickScannedDevice(devs[0].ip);
  } catch (e) {
    showToast('สแกนไม่สำเร็จ');
  }
}

function pickScannedDevice(ip) {
  document.getElementById('carIpInput').value = ip;
  currentCarIp = ip;
  localStorage.setItem('jaecoo_studio_ip', ip);
  connectBothChannels();
}

async function connectBothChannels() {
  const ip = getCarIp();
  if (!ip) {
    showToast('กรุณากรอก IP ของจอรถก่อน');
    return;
  }
  showToast(`กำลังเชื่อมต่อไปยัง ${ip}...`);
  setPipelineStep(1, true, ip);

  try {
    const res = await fetch('/api/studio/adb/telemetry?ip=' + encodeURIComponent(ip));
    const tel = await res.json();
    const adbOk = tel.adbReachable === 'true';
    const httpOk = tel.httpReachable === 'true';

    const adbPill = document.getElementById('adbStatusPill');
    const httpPill = document.getElementById('httpStatusPill');
    adbPill.classList.toggle('online', adbOk);
    httpPill.classList.toggle('online', httpOk);

    document.getElementById('huConnTag').textContent = (adbOk || httpOk) ? 'CONNECTED' : 'OFFLINE';
    document.getElementById('huModelText').textContent = tel.model || (httpOk ? 'Jaecoo Head Unit' : ip);
    document.getElementById('huSdkText').textContent = tel.sdk ? `Android SDK ${tel.sdk} • ${ip}` : ip;
    document.getElementById('huAppVerTag').textContent = `JaecooMedia: ${tel.jaecooVersion || '-'}`;
    document.getElementById('huOwnerTag').textContent = tel.deviceOwner && tel.deviceOwner.includes('jaecoo')
      ? 'Owner: Direct ✓'
      : (tel.deviceOwner ? 'Owner: Other' : 'Owner: None');

    setPipelineStep(2, adbOk, adbOk ? 'Connected' : 'ปิดอยู่');
    setPipelineStep(3, !!tel.jaecooVersion, tel.jaecooVersion ? `v${tel.jaecooVersion}` : 'ยังไม่ลง');
    setPipelineStep(4, !!(tel.deviceOwner && tel.deviceOwner.includes('jaecoo')),
      (tel.deviceOwner && tel.deviceOwner.includes('jaecoo')) ? 'Direct Owner' : 'ยังไม่ตั้ง');
    setPipelineStep(5, httpOk, httpOk ? 'Online :8088' : 'ยังไม่เปิด');

    if (httpOk) {
      loadServiceStatus();
      refreshMediaState();
    }
    refreshLogs();
  } catch (e) {
    showToast('เชื่อมต่อไม่สำเร็จ');
  }
}

async function connectAdbOnly() {
  const ip = getCarIp();
  if (!ip) return showToast('กรุณากรอก IP รถก่อน');
  const res = await fetch('/api/studio/adb/connect', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ ip })
  });
  const data = await res.json();
  showToast(data.ok ? 'เชื่อมต่อ ADB สำเร็จ!' : (data.output || 'เชื่อมต่อ ADB ไม่สำเร็จ'));
  connectBothChannels();
}

async function installBundled(which) {
  const ip = getCarIp();
  if (!ip) return showToast('กรุณากรอก IP รถก่อน');
  showToast(`กำลังส่งไฟล์ติดตั้งไปยัง ${ip}... (อาจใช้เวลา 10-30 วินาที)`);
  const res = await fetch('/api/studio/adb/install-bundled', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ ip, which })
  });
  const data = await res.json();
  showToast(data.ok ? 'ติดตั้ง APK สำเร็จ!' : (data.output || data.error || 'ติดตั้งไม่สำเร็จ'));
  connectBothChannels();
}

async function handleApkPicked(file) {
  const ip = getCarIp();
  if (!file) return;
  if (!ip) return showToast('กรุณากรอก IP รถก่อน');
  showToast(`กำลังส่งและติดตั้ง ${file.name} ไปยัง ${ip}...`);
  try {
    const res = await fetch('/api/studio/adb/install-upload?ip=' + encodeURIComponent(ip), {
      method: 'POST',
      headers: { 'Content-Type': 'application/octet-stream' },
      body: file
    });
    const data = await res.json();
    showToast(data.ok ? `ติดตั้ง ${file.name} สำเร็จ!` : (data.output || data.error || 'ติดตั้งไม่สำเร็จ'));
    connectBothChannels();
  } catch (_) {
    showToast('อัปโหลด APK ไม่สำเร็จ');
  }
}

async function runProvision() {
  const ip = getCarIp();
  if (!ip) return showToast('กรุณากรอก IP รถก่อน');
  showToast('กำลังตั้ง Device Owner และเปิดสิทธิ์ระบบ...');
  const res = await fetch('/api/studio/adb/provision', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ ip })
  });
  const data = await res.json();
  showToast(data.ok ? 'ตั้ง Device Owner และสิทธิ์ระบบสำเร็จ!' : 'โปรดดูผลลัพธ์ใน Console ขวา');
  connectBothChannels();
}

async function deployAllInOne() {
  const ip = getCarIp();
  if (!ip) return showToast('กรุณากรอก IP รถก่อน');
  if (!confirm(`ยืนยันติดตั้ง JaecooMedia + ตั้ง Device Owner + เปิดสิทธิ์ครบชุด ไปยัง ${ip} หรือไม่?`)) return;
  await connectAdbOnly();
  await installBundled('media');
  await runProvision();
  await launchJaecooMedia();
}

async function launchJaecooMedia() {
  await sendShellPreset('am start -n com.jaecoo.media/.MainActivity');
  setTimeout(connectBothChannels, 2500);
}

async function runCustomShell() {
  const cmd = document.getElementById('shellCmdInput').value.trim();
  if (!cmd) return;
  await sendShellPreset(cmd);
}

async function sendShellPreset(cmd) {
  const ip = getCarIp();
  if (!ip) return showToast('กรุณากรอก IP รถก่อน');
  const res = await fetch('/api/studio/adb/shell', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ ip, cmd })
  });
  const data = await res.json();
  showToast(data.ok ? 'รันคำสั่งเสร็จสิ้น' : 'คำสั่งผิดพลาด ดูรายละเอียดที่ Console');
  refreshLogs();
}

// --- Car HTTP Proxy API (:8088) ---

async function carGet(path) {
  const ip = getCarIp();
  if (!ip) throw new Error('missing ip');
  const res = await fetch('/api/car' + path, { headers: { 'X-Car-Ip': ip } });
  return await res.json();
}

async function carPost(path, bodyObj) {
  const ip = getCarIp();
  if (!ip) return showToast('กรุณากรอก IP รถก่อน');
  try {
    const res = await fetch('/api/car' + path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Car-Ip': ip },
      body: JSON.stringify(bodyObj || {})
    });
    const data = await res.json();
    if (data && data.error) showToast(data.error);
    return data;
  } catch (_) {
    showToast('ติดต่อ JaecooMedia :8088 ไม่ได้');
    return null;
  }
}

async function loadServiceStatus() {
  const ip = getCarIp();
  if (!ip) return;
  try {
    const st = await carGet('/api/service/status');
    if (!st.ok) return;

    document.getElementById('huAppsCountTag').textContent = `User Apps: ${st.userAppsCount}`;
    const latestEl = document.getElementById('svcLatestDesc');
    if (st.latestBackupName) {
      const mb = (st.latestBackupSizeBytes / (1024 * 1024)).toFixed(1);
      latestEl.textContent = `ล่าสุด: ${st.latestBackupName} (${st.latestBackupAppCount} แอป • ${mb} MB)`;
    } else {
      latestEl.textContent = 'ยังไม่มีไฟล์สำรองบนรถ';
    }

    if (!svcUploading) {
      const pCard = document.getElementById('svcProgressCard');
      pCard.style.display = (st.isBusy && st.progressText) ? 'block' : 'none';
      document.getElementById('svcProgressText').textContent = st.progressText || '';
      document.getElementById('svcProgressBar').style.display = 'none';
      document.getElementById('svcCancelBtn').style.display = 'none';
    }

    const banner = document.getElementById('svcBannerCard');
    if (!st.isBusy && (st.errorMessage || st.statusMessage)) {
      banner.style.display = 'block';
      banner.style.borderColor = st.errorMessage ? 'var(--rose)' : 'var(--mint)';
      banner.textContent = st.errorMessage || st.statusMessage;
    } else if (!svcUploading) {
      banner.style.display = 'none';
    }

    svcApps = st.userApps || [];
    const curSet = new Set(svcApps.map(a => a.packageName));
    const nextSel = new Set();
    svcSelected.forEach(p => { if (curSet.has(p)) nextSel.add(p); });
    svcApps.forEach(a => { if (!svcKnown.has(a.packageName)) nextSel.add(a.packageName); });
    svcSelected = nextSel;
    svcKnown = curSet;
    renderSvcApps();

    if (st.isBusy) {
      clearTimeout(svcPollTimer);
      svcPollTimer = setTimeout(loadServiceStatus, 1200);
    }
  } catch (_) {}
}

function renderSvcApps() {
  document.getElementById('svcAppsTitle').textContent = `เลือกแอปที่จะสำรอง / จัดการ (${svcSelected.size}/${svcApps.length})`;
  const list = document.getElementById('svcAppsList');
  if (svcApps.length === 0) {
    list.innerHTML = '<div style="font-size:12px;color:var(--muted);">ยังไม่มีรายการแอป (ต้องเชื่อมต่อ HTTP :8088 ของ JaecooMedia ก่อน)</div>';
    return;
  }
  list.innerHTML = svcApps.map(a => {
    const chk = svcSelected.has(a.packageName) ? 'checked' : '';
    return `
      <label class="app-row">
        <input type="checkbox" ${chk} onchange="toggleSvcPkg('${a.packageName}')" />
        <div style="flex:1;min-width:0;">
          <div style="font-size:13px;font-weight:700;">${a.label}${a.isHidden ? ' (ซ่อนอยู่)' : ''}</div>
          <div style="font-size:11px;color:var(--muted);">${a.packageName} • ${Number(a.sizeMb || 0).toFixed(1)} MB</div>
        </div>
      </label>
    `;
  }).join('');
}

function toggleSvcPkg(pkg) {
  if (svcSelected.has(pkg)) svcSelected.delete(pkg);
  else svcSelected.add(pkg);
  renderSvcApps();
}

function selectAllSvc(all) {
  svcSelected = all ? new Set(svcApps.map(a => a.packageName)) : new Set();
  renderSvcApps();
}

async function triggerBackup() {
  const pkgs = Array.from(svcSelected);
  if (!confirm(`ยืนยันสำรองข้อมูลแอปที่เลือก (${pkgs.length} แอป) และตั้งค่าหรือไม่?`)) return;
  const res = await carPost('/api/service/backup', { packages: pkgs });
  if (res && res.ok) {
    showToast('เริ่มสร้างไฟล์ .zip บนรถแล้ว...');
    loadServiceStatus();
  }
}

function downloadLatestBackup() {
  const ip = getCarIp();
  if (!ip) return showToast('กรุณากรอก IP รถก่อน');
  window.location.href = `http://${ip}:8088/api/service/backup/download`;
}

async function cleanCar(mode) {
  const pkgs = Array.from(svcSelected);
  if (pkgs.length === 0) return showToast('กรุณาเลือกแอปอย่างน้อย 1 แอป');
  const autoBackup = document.getElementById('svcAutoBackup').checked;
  if (!confirm(`ยืนยัน ${mode === 'uninstall' ? 'ลบ' : 'ซ่อน'} แอปที่เลือก ${pkgs.length} แอปก่อนเข้าศูนย์?`)) return;
  const res = await carPost('/api/service/clean', { mode, autoBackup, packages: pkgs });
  if (res && res.ok) {
    showToast('เริ่มเตรียมรถเข้าศูนย์...');
    loadServiceStatus();
  }
}

async function restoreHidden() {
  const res = await carPost('/api/service/restore/hidden', {});
  if (res && res.ok) { showToast('กำลังเปิดแสดงแอปที่ซ่อน...'); loadServiceStatus(); }
}

async function restoreLocal() {
  if (!confirm('คืนค่าแอปและตั้งค่าทั้งหมดจากไฟล์สำรองล่าสุดบนรถหรือไม่?')) return;
  const res = await carPost('/api/service/restore/local', {});
  if (res && res.ok) { showToast('เริ่มกู้คืนข้อมูลบนรถ...'); loadServiceStatus(); }
}

function cancelSvcUpload() {
  if (svcUploadXhr) svcUploadXhr.abort();
}

function uploadBackupZip(file) {
  const ip = getCarIp();
  if (!file || svcUploading) return;
  if (!ip) return showToast('กรุณากรอก IP รถก่อน');
  const totalMb = (file.size / (1024 * 1024)).toFixed(1);
  if (!confirm(`อัปโหลดไฟล์ "${file.name}" (${totalMb} MB) ไปยังรถ ${ip} เพื่อคืนค่าทั้งหมดหรือไม่?`)) return;

  svcUploading = true;
  const pCard = document.getElementById('svcProgressCard');
  const pText = document.getElementById('svcProgressText');
  const pBar = document.getElementById('svcProgressBar');
  const pFill = document.getElementById('svcProgressFill');
  const cBtn = document.getElementById('svcCancelBtn');

  pCard.style.display = 'block';
  pBar.style.display = 'block';
  cBtn.style.display = 'inline-block';
  pFill.style.width = '0%';
  pText.textContent = `กำลังอัปโหลด ${file.name} • 0% (0.0 / ${totalMb} MB)`;

  const xhr = new XMLHttpRequest();
  svcUploadXhr = xhr;
  const t0 = Date.now();
  xhr.open('POST', '/api/car/api/service/restore/upload', true);
  xhr.timeout = 0;
  xhr.setRequestHeader('X-Car-Ip', ip);
  xhr.setRequestHeader('Content-Type', 'application/octet-stream');

  xhr.upload.onprogress = e => {
    if (!e.lengthComputable || e.total <= 0) return;
    const pct = Math.min(100, Math.round((e.loaded * 100) / e.total));
    const loadedMb = (e.loaded / (1024 * 1024)).toFixed(1);
    const speed = (e.loaded / (1024 * 1024) / Math.max(0.2, (Date.now() - t0) / 1000)).toFixed(1);
    pFill.style.width = pct + '%';
    pText.textContent = e.loaded >= e.total
      ? `อัปโหลดครบ 100% (${totalMb} MB) • กำลังตรวจสอบไฟล์บนรถ...`
      : `กำลังอัปโหลด ${file.name} • ${pct}% (${loadedMb} / ${totalMb} MB • ${speed} MB/s)`;
  };

  function done() {
    svcUploading = false;
    svcUploadXhr = null;
    pBar.style.display = 'none';
    cBtn.style.display = 'none';
  }

  xhr.onload = () => {
    done();
    let d = {};
    try { d = JSON.parse(xhr.responseText || '{}'); } catch (_) {}
    if (xhr.status >= 200 && xhr.status < 300 && d.ok) {
      showToast('อัปโหลดสำเร็จ! กำลังติดตั้งแอปคืนบนรถ...');
      loadServiceStatus();
    } else {
      showToast(d.error || 'อัปโหลดไม่สำเร็จ');
      loadServiceStatus();
    }
  };
  xhr.onerror = () => { done(); showToast('การเชื่อมต่อขาดระหว่างอัปโหลด'); };
  xhr.onabort = () => { done(); pCard.style.display = 'none'; showToast('ยกเลิกการอัปโหลดแล้ว'); };
  xhr.send(file);
}

async function refreshMediaState() {
  try {
    const st = await carGet('/api/state');
    document.getElementById('mediaNowTitle').textContent = st.activeMedia?.title || 'ยังไม่ได้เล่นสื่อ';
    document.getElementById('mediaNowSub').textContent = st.activeMedia?.subtitle || 'เลือกสื่อหรือส่งลิงก์ M3U';
  } catch (_) {}
}

async function pushM3uUrl() {
  const name = document.getElementById('m3uNameIn').value.trim();
  const url = document.getElementById('m3uUrlIn').value.trim();
  if (!url) return showToast('กรุณาใส่ลิงก์ .m3u');
  const res = await carPost('/api/m3u/profile/add', { name, url });
  if (res && res.ok) showToast('เพิ่มโปรไฟล์ M3U สำเร็จ!');
}

function openCarWebRemote() {
  const ip = getCarIp();
  if (!ip) return showToast('กรุณากรอก IP รถก่อน');
  window.open(`http://${ip}:8088`, '_blank');
}

function downloadCompanionApk() {
  window.location.href = '/api/studio/apk/download?which=installer';
}

// Drag & Drop APK support
const dz = document.getElementById('apkDropzone');
if (dz) {
  ['dragenter', 'dragover'].forEach(ev => dz.addEventListener(ev, e => {
    e.preventDefault();
    dz.classList.add('drag');
  }));
  ['dragleave', 'drop'].forEach(ev => dz.addEventListener(ev, e => {
    e.preventDefault();
    dz.classList.remove('drag');
  }));
  dz.addEventListener('drop', e => {
    const f = e.dataTransfer?.files?.[0];
    if (f) handleApkPicked(f);
  });
}

loadStudioInfo();
refreshLogs();
setInterval(() => refreshLogs(false), 2000);
if (currentCarIp) connectBothChannels();
