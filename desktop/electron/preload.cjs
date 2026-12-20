const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('electronAPI', {
  isElectron: true,
  platform: process.platform,
  openExternalPlayer: (url, title) => ipcRenderer.invoke('tivi:open-external-player', { url, title })
});
