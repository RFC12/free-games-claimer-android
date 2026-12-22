'use strict';
const { contextBridge, ipcRenderer } = require('electron');
contextBridge.exposeInMainWorld('api', {
  call: (name, ...args) => ipcRenderer.invoke('call', name, ...args),
  on: (ch, f) => { if (['state', 'claim', 'toast'].includes(ch)) ipcRenderer.on(ch, (_, d) => f(d)); },
});
