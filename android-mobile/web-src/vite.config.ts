import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  base: './',
  plugins: [react()],
  build: {
    outDir: '../app/src/main/assets/webapp',
    emptyOutDir: true
  },
  server: {
    port: 5173
  }
});
