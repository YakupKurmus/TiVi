const { app, BrowserWindow } = require('electron');
const path = require('path');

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
  createWindow();
  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit();
});

