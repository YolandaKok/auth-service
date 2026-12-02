/// <reference types="vitest/config" />
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

// The dev server proxies /api to authz-service, like the nginx of the Compose image, so the browser uses one origin.
const authzServiceUrl = process.env.AUTHZ_SERVICE_URL ?? 'http://127.0.0.1:18081';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: { '/api': authzServiceUrl },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    include: ['tests/**/*.test.{ts,tsx}'],
    setupFiles: ['./tests/setup.ts'],
    coverage: {
      provider: 'v8',
      // lcov feeds SonarQube; the entry point only starts the app
      reporter: ['text', 'lcov'],
      include: ['src/**'],
      exclude: ['src/main.tsx', 'src/**/*.d.ts'],
      reportsDirectory: 'coverage',
    },
  },
});
