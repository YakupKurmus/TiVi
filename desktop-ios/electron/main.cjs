const { app, BrowserWindow, ipcMain, session, shell } = require('electron');
const { spawn } = require('child_process');
const fs = require('fs');
const os = require('os');
const path = require('path');

// Enable hardware HEVC/H.265 & GPU video decoding on Windows and macOS
app.commandLine.appendSwitch('enable-features', 'PlatformHEVCDecoderSupport,VaapiVideoDecoder');
app.commandLine.appendSwitch('ignore-gpu-blocklist');
app.commandLine.appendSwitch('autoplay-policy', 'no-user-gesture-required');

function extractStreamFromCustomScheme(rawUrl) {
  try {
    const parsed = new URL(rawUrl);
    const paramUrl = parsed.searchParams.get('url');
    if (paramUrl) return paramUrl;
  } catch {
    // ignore
  }
  return rawUrl.replace(/^vlc:\/\//i, '');
}

function launchNativeExternalPlayer(streamUrl, title) {
  if (!streamUrl) return { ok: false, error: 'Keine Stream-URL übergeben' };
  const safeTitle = title || 'TiVi Stream';

  if (process.platform === 'darwin') {
    const macCandidates = [
      { bin: '/Applications/VLC.app/Contents/MacOS/VLC', args: [streamUrl, `--meta-title=${safeTitle}`] },
      { bin: path.join(os.homedir(), 'Applications/VLC.app/Contents/MacOS/VLC'), args: [streamUrl, `--meta-title=${safeTitle}`] },
      { bin: '/Applications/IINA.app/Contents/MacOS/iina-cli', args: [streamUrl] },
      { bin: path.join(os.homedir(), 'Applications/IINA.app/Contents/MacOS/iina-cli'), args: [streamUrl] }
    ];
    for (const c of macCandidates) {
      if (fs.existsSync(c.bin)) {
        const child = spawn(c.bin, c.args, { detached: true, stdio: 'ignore' });
        child.unref();
        return { ok: true, player: path.basename(c.bin) };
      }
    }
    const openChild = spawn('open', ['-a', 'VLC', streamUrl], { detached: true, stdio: 'ignore' });
    openChild.on('error', () => {});
    openChild.unref();
    return { ok: true, player: 'VLC' };
  }

  if (process.platform === 'win32') {
    const winCandidates = [
      'C:\\Program Files\\VideoLAN\\VLC\\vlc.exe',
      'C:\\Program Files (x86)\\VideoLAN\\VLC\\vlc.exe',
      process.env.LOCALAPPDATA ? path.join(process.env.LOCALAPPDATA, 'Programs', 'VideoLAN', 'VLC', 'vlc.exe') : ''
    ].filter(Boolean);

    for (const bin of winCandidates) {
      if (fs.existsSync(bin)) {
        const child = spawn(bin, [streamUrl, `--meta-title=${safeTitle}`], { detached: true, stdio: 'ignore' });
        child.unref();
        return { ok: true, player: 'VLC' };
      }
    }
    shell.openExternal(`vlc://${streamUrl}`).catch(() => {});
    return { ok: true, player: 'VLC' };
  }

  // Linux fallback
  try {
    const child = spawn('vlc', [streamUrl, `--meta-title=${safeTitle}`], { detached: true, stdio: 'ignore' });
    child.on('error', () => {});
    child.unref();
    return { ok: true, player: 'VLC' };
  } catch {
    return { ok: false, error: 'VLC nicht gefunden' };
  }
}

ipcMain.handle('tivi:open-external-player', (_event, payload) => {
  const url = payload && typeof payload.url === 'string' ? payload.url : '';
  const title = payload && typeof payload.title === 'string' ? payload.title : 'TiVi';
  return launchNativeExternalPlayer(url, title);
});

function createWindow() {
  const isMac = process.platform === 'darwin';
  const win = new BrowserWindow({
    width: 1280,
    height: 760,
    minWidth: 960,
    minHeight: 580,
    backgroundColor: '#0A0A0D',
    titleBarStyle: isMac ? 'hiddenInset' : 'default',
    ...(isMac ? { trafficLightPosition: { x: 14, y: 12 } } : {}),
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false,
      webSecurity: false // Allows playing HTTP IPTV streams inside desktop Electron
    }
  });

  const indexPath = path.join(__dirname, '..', 'dist', 'index.html');
  const loadApp = () => {
    if (process.env.VITE_DEV_SERVER_URL) {
      win.loadURL(process.env.VITE_DEV_SERVER_URL);
    } else {
      win.loadFile(indexPath);
    }
  };

  // Intercept custom external-player schemes (vlc://, vlc-x-callback://, iina://) so window never navigates away
  const handleCustomScheme = (event, navUrl) => {
    if (/^(vlc-x-callback|vlc|iina|infuse|outplayer):/i.test(navUrl)) {
      event.preventDefault();
      launchNativeExternalPlayer(extractStreamFromCustomScheme(navUrl), 'TiVi');
      return true;
    }
    return false;
  };
  win.webContents.on('will-navigate', handleCustomScheme);
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (/^(vlc-x-callback|vlc|iina|infuse|outplayer):/i.test(url)) {
      launchNativeExternalPlayer(extractStreamFromCustomScheme(url), 'TiVi');
      return { action: 'deny' };
    }
    return { action: 'deny' };
  });

  // Allow opening DevTools via F12, Cmd+Opt+I or Ctrl+Shift+I for troubleshooting
  win.webContents.on('before-input-event', (event, input) => {
    if (input.type !== 'keyDown') return;
    const isToggle =
      input.key === 'F12' ||
      ((input.meta || input.control) && input.shift && input.key.toLowerCase() === 'i') ||
      (input.meta && input.alt && input.key.toLowerCase() === 'i');
    if (isToggle) {
      win.webContents.toggleDevTools();
      event.preventDefault();
    }
  });

  // Recover from failed loads or renderer crashes instead of staying on a black screen
  let retried = false;
  win.webContents.on('did-fail-load', (_event, errorCode) => {
    if (errorCode === -3 || retried) return; // Ignore aborted navigation
    retried = true;
    setTimeout(() => {
      if (!win.isDestroyed()) win.loadFile(indexPath);
    }, 300);
  });

  win.webContents.on('render-process-gone', () => {
    if (!win.isDestroyed()) loadApp();
  });

  loadApp();
}

app.whenReady().then(() => {
  // Use VLC-compatible User-Agent for external HTTP/HTTPS IPTV servers (same as iOS MobileVLCKit)
  session.defaultSession.webRequest.onBeforeSendHeaders(
    { urls: ['http://*/*', 'https://*/*'] },
    (details, callback) => {
      if (!details.url.startsWith('http://127.0.0.1') && !details.url.startsWith('http://localhost')) {
        details.requestHeaders['User-Agent'] = 'VLC/3.0.20 LibVLC/3.0.20';
      }
      callback({ requestHeaders: details.requestHeaders });
    }
  );

  createWindow();
  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit();
});
